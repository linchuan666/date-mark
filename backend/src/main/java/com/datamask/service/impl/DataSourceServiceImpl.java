package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.AesEncryptor;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.DsColumn;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.DsTable;
import com.datamask.domain.vo.resp.ColumnVO;
import com.datamask.domain.vo.resp.DataSourceVO;
import com.datamask.domain.vo.resp.SampleResultVO;
import com.datamask.domain.vo.resp.TableMetadataVO;
import com.datamask.domain.vo.resp.TestResultVO;
import com.datamask.dto.DataSourceDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.DsColumnMapper;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.DsTableMapper;
import com.datamask.service.DataSourceService;
import com.datamask.service.JdbcConnectionFactory;
import com.datamask.service.MetadataReader;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class DataSourceServiceImpl implements DataSourceService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern SAFE_TABLE = Pattern.compile("^[A-Za-z0-9_]+$");
    private static final int DEFAULT_SAMPLE_LIMIT = 20;
    private static final int MAX_SAMPLE_LIMIT = 100;

    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
    @Resource
    private DsTableMapper dsTableMapper;
    @Resource
    private DsColumnMapper dsColumnMapper;
    @Resource
    private AesEncryptor aesEncryptor;
    @Resource
    private JdbcConnectionFactory connectionFactory;
    @Resource
    private MetadataReader metadataReader;
    @Resource(name = "maskExecutor")
    private ThreadPoolTaskExecutor maskExecutor;
    @Resource
    private PlatformTransactionManager transactionManager;

    @Override
    public List<DataSourceVO> list() {
        List<DsDatasource> list = dsDatasourceMapper.selectList(
                new LambdaQueryWrapper<DsDatasource>().orderByDesc(DsDatasource::getCreateDate));
        // 一次分组统计各数据源的表数量，避免 N+1
        Map<String, Long> counts = new HashMap<>();
        for (Map<String, Object> row : dsTableMapper.countByDsId()) {
            Object dsId = row.get("dsId");
            Object cnt = row.get("cnt");
            if (dsId != null && cnt != null) {
                counts.put(String.valueOf(dsId), ((Number) cnt).longValue());
            }
        }
        List<DataSourceVO> result = new ArrayList<>();
        for (DsDatasource d : list) {
            result.add(toVO(d, counts.getOrDefault(d.getId(), 0L)));
        }
        return result;
    }

    @Override
    @Transactional
    public DataSourceVO create(DataSourceDTO dto) {
        DsDatasource ds = new DsDatasource();
        ds.setTenantId(dto.getTenantId() == null || dto.getTenantId().isEmpty() ? "t1" : dto.getTenantId());
        ds.setName(dto.getName().trim());
        ds.setType(dto.getType() == null || dto.getType().isEmpty() ? "MySQL" : dto.getType());
        ds.setHost(dto.getHost());
        ds.setPort(dto.getPort() == null ? 3306 : dto.getPort());
        ds.setDbName(dto.getDatabase());
        ds.setUsername(dto.getUsername());
        ds.setPassword(encryptIfPresent(dto.getPassword()));
        ds.setDescription(dto.getDescription());
        ds.setStatus("unknown");
        ds.setCreateBy(SecurityUtil.getUsername());
        ds.setUpdateBy(SecurityUtil.getUsername());
        ds.setCreateDate(now());
        ds.setUpdateDate(now());
        dsDatasourceMapper.insert(ds);
        return toVO(ds, 0L);
    }

    @Override
    @Transactional
    public DataSourceVO update(String id, DataSourceDTO dto) {
        DsDatasource ds = getOrThrow(id);
        ds.setName(dto.getName().trim());
        if (dto.getType() != null && !dto.getType().isEmpty()) {
            ds.setType(dto.getType());
        }
        ds.setHost(dto.getHost());
        if (dto.getPort() != null) {
            ds.setPort(dto.getPort());
        }
        ds.setDbName(dto.getDatabase());
        ds.setUsername(dto.getUsername());
        // 密码为空表示保留原密码
        if (dto.getPassword() != null && !dto.getPassword().isEmpty()) {
            ds.setPassword(aesEncryptor.encrypt(dto.getPassword()));
        }
        ds.setDescription(dto.getDescription());
        ds.setUpdateBy(SecurityUtil.getUsername());
        ds.setUpdateDate(now());
        dsDatasourceMapper.updateById(ds);
        return toVO(ds, countTables(id));
    }

    @Override
    @Transactional
    public void delete(String id) {
        getOrThrow(id);
        dsColumnMapper.deleteByDsId(id);
        dsTableMapper.deleteByDsId(id);
        dsDatasourceMapper.deleteById(id);
    }

    @Override
    public TestResultVO test(String id) {
        DsDatasource ds = getOrThrow(id);
        TestResultVO result = doTest(ds, decrypt(ds.getPassword()));
        ds.setStatus(result.isSuccess() ? "connected" : "error");
        ds.setLastTestTime(now());
        dsDatasourceMapper.updateById(ds);
        return result;
    }

    @Override
    public TestResultVO testConfig(DataSourceDTO dto) {
        DsDatasource ds = new DsDatasource();
        ds.setType(dto.getType() == null ? "MySQL" : dto.getType());
        ds.setHost(dto.getHost());
        ds.setPort(dto.getPort());
        ds.setDbName(dto.getDatabase());
        ds.setUsername(dto.getUsername());
        return doTest(ds, dto.getPassword() == null ? "" : dto.getPassword());
    }

    private TestResultVO doTest(DsDatasource ds, String plainPassword) {
        TestResultVO r = new TestResultVO();
        try (Connection conn = connectionFactory.connect(ds, plainPassword)) {
            boolean valid = conn.isValid(5);
            r.setSuccess(valid);
            r.setMessage(valid ? "连接成功" : "连接校验失败");
        } catch (Exception e) {
            r.setSuccess(false);
            r.setMessage(extractError(e));
        }
        return r;
    }

    @Override
    public void syncMetadata(String id) {
        DsDatasource ds = getOrThrow(id);
        if ("syncing".equals(ds.getSyncStatus())) {
            throw new BusinessException(ResultCode.ERROR, "元数据正在读取中，请稍候");
        }
        // 先置为 syncing 再提交，前端轮询该状态直到 success/failed
        ds.setSyncStatus("syncing");
        ds.setUpdateDate(now());
        dsDatasourceMapper.updateById(ds);
        String plainPwd = decrypt(ds.getPassword());
        // 提交到线程池异步读取，不阻塞当前请求线程
        maskExecutor.submit(() -> doSync(id, plainPwd));
    }

    /** 在后台线程里执行真正的读取 + 落库 + 回写状态 */
    private void doSync(String id, String plainPwd) {
        try {
            DsDatasource ds = getOrThrow(id);
            List<TableMetadataVO> tables;
            try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
                tables = metadataReader.read(conn, ds.getDbName(), ds.getType());
            }
            writeMetadataCache(id, tables);
            markSyncDone(id, "success");
            log.info("数据源 [{}] 元数据读取完成，共 {} 张表", id, tables.size());
        } catch (Exception e) {
            log.error("数据源 [{}] 元数据读取失败：{}", id, extractError(e), e);
            markSyncDone(id, "failed");
        }
    }

    /** 清空旧缓存并写入新缓存（事务内保证原子性：先删列、再删表，再插表、再插列） */
    private void writeMetadataCache(String id, List<TableMetadataVO> tables) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            // 重建前先备份「发现任务」已回填的敏感标记，重建后回填，避免重新读元数据把敏感列清成 0
            Map<String, DsColumn> sensitiveBackup = loadSensitiveBackup(id);
            dsColumnMapper.deleteByDsId(id);
            dsTableMapper.deleteByDsId(id);
            String syncTime = now();
            for (TableMetadataVO t : tables) {
                DsTable table = new DsTable();
                table.setDsId(id);
                table.setTableName(t.getTableName());
                table.setTableComment(t.getTableComment());
                table.setEstimatedRows(t.getEstimatedRows() == null ? 0L : t.getEstimatedRows());
                table.setSyncTime(syncTime);
                dsTableMapper.insert(table);
                for (ColumnVO c : t.getColumns()) {
                    DsColumn col = new DsColumn();
                    col.setTableId(table.getId());
                    col.setColumnName(c.getColumnName());
                    col.setDataType(c.getDataType());
                    col.setColumnType(c.getColumnType());
                    col.setColumnComment(c.getColumnComment());
                    col.setPrimaryKey(c.getPrimaryKey());
                    col.setNullable(c.getNullable());
                    DsColumn old = sensitiveBackup.get(t.getTableName() + "." + c.getColumnName());
                    if (old != null && "1".equals(old.getSensitiveFlag())) {
                        col.setSensitiveFlag("1");
                        col.setSensitiveType(old.getSensitiveType());
                    } else {
                        col.setSensitiveFlag("0");
                    }
                    dsColumnMapper.insert(col);
                }
            }
        });
    }

    /** 读取重建前的敏感标记，以「表名.列名」为键，只保留已回填为敏感（sensitive_flag=1）的列 */
    private Map<String, DsColumn> loadSensitiveBackup(String dsId) {
        Map<String, DsColumn> map = new HashMap<>();
        List<DsTable> tables = dsTableMapper.selectList(
                new LambdaQueryWrapper<DsTable>().eq(DsTable::getDsId, dsId));
        for (DsTable t : tables) {
            List<DsColumn> cols = dsColumnMapper.selectList(
                    new LambdaQueryWrapper<DsColumn>().eq(DsColumn::getTableId, t.getId()));
            for (DsColumn c : cols) {
                if ("1".equals(c.getSensitiveFlag())) {
                    map.put(t.getTableName() + "." + c.getColumnName(), c);
                }
            }
        }
        return map;
    }

    /** 回写同步状态与时间 */
    private void markSyncDone(String id, String status) {
        DsDatasource ds = dsDatasourceMapper.selectById(id);
        if (ds == null) {
            return;
        }
        ds.setSyncStatus(status);
        ds.setLastSyncTime(now());
        ds.setUpdateDate(now());
        dsDatasourceMapper.updateById(ds);
    }

    @Override
    public List<TableMetadataVO> listTables(String id, String keyword, String sortBy, String sortOrder) {
        getOrThrow(id);
        boolean asc = !"desc".equalsIgnoreCase(sortOrder);
        String kw = keyword == null ? "" : keyword.trim();

        // 关键字命中列名 / 列注释的表 id（列匹配同样下推 SQL LIKE，限定在本数据源内）
        Set<Long> columnMatchedIds = new HashSet<>();
        if (!kw.isEmpty()) {
            List<Long> dsTableIds = dsTableMapper.selectList(
                            new LambdaQueryWrapper<DsTable>().select(DsTable::getId).eq(DsTable::getDsId, id))
                    .stream().map(DsTable::getId).collect(Collectors.toList());
            if (!dsTableIds.isEmpty()) {
                dsColumnMapper.selectList(new LambdaQueryWrapper<DsColumn>()
                                .select(DsColumn::getTableId)
                                .in(DsColumn::getTableId, dsTableIds)
                                .and(w -> w.like(DsColumn::getColumnName, kw).or().like(DsColumn::getColumnComment, kw)))
                        .forEach(c -> columnMatchedIds.add(c.getTableId()));
            }
        }

        LambdaQueryWrapper<DsTable> qw = new LambdaQueryWrapper<DsTable>().eq(DsTable::getDsId, id);
        // 关键字搜索：表名 / 注释 / 字段名 / 字段注释 任一命中即返回（下推 SQL LIKE）
        if (!kw.isEmpty()) {
            qw.and(w -> {
                w.like(DsTable::getTableName, kw).or().like(DsTable::getTableComment, kw);
                if (!columnMatchedIds.isEmpty()) {
                    w.or().in(DsTable::getId, columnMatchedIds);
                }
            });
        }
        // 排序：表名 / 行数 / 注释 直接下推 SQL ORDER BY；列数为派生字段，加载后在内存排序
        if ("estimatedRows".equals(sortBy)) {
            qw.orderBy(true, asc, DsTable::getEstimatedRows);
        } else if ("tableComment".equals(sortBy)) {
            qw.orderBy(true, asc, DsTable::getTableComment);
        } else {
            qw.orderBy(true, asc, DsTable::getTableName);
        }
        List<DsTable> tables = dsTableMapper.selectList(qw);
        List<TableMetadataVO> result = new ArrayList<>();
        for (DsTable t : tables) {
            TableMetadataVO vo = new TableMetadataVO();
            vo.setTableName(t.getTableName());
            vo.setTableComment(t.getTableComment());
            vo.setEstimatedRows(t.getEstimatedRows());
            List<DsColumn> cols = dsColumnMapper.selectList(
                    new LambdaQueryWrapper<DsColumn>().eq(DsColumn::getTableId, t.getId()).orderByAsc(DsColumn::getId));
            for (DsColumn c : cols) {
                ColumnVO cv = new ColumnVO();
                cv.setColumnName(c.getColumnName());
                cv.setDataType(c.getDataType());
                cv.setColumnType(c.getColumnType());
                cv.setColumnComment(c.getColumnComment());
                cv.setPrimaryKey(c.getPrimaryKey());
                cv.setNullable(c.getNullable());
                cv.setSensitive("1".equals(c.getSensitiveFlag()));
                cv.setSensitiveType(c.getSensitiveType());
                vo.getColumns().add(cv);
            }
            result.add(vo);
        }
        if ("columnCount".equals(sortBy)) {
            result.sort((a, b) -> asc
                    ? Integer.compare(a.getColumns().size(), b.getColumns().size())
                    : Integer.compare(b.getColumns().size(), a.getColumns().size()));
        }
        return result;
    }

    @Override
    public SampleResultVO sample(String id, String tableName, Integer limit) {
        DsDatasource ds = getOrThrow(id);
        // 白名单校验表名，防 SQL 注入
        if (tableName == null || !SAFE_TABLE.matcher(tableName).matches()) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "非法的表名");
        }
        int n = limit == null ? DEFAULT_SAMPLE_LIMIT : Math.min(Math.max(limit, 1), MAX_SAMPLE_LIMIT);
        try (Connection conn = connectionFactory.connect(ds, decrypt(ds.getPassword()))) {
            return metadataReader.sample(conn, tableName, n);
        } catch (SQLException e) {
            throw new BusinessException(ResultCode.ERROR, "抽样失败：" + extractError(e));
        }
    }

    private DsDatasource getOrThrow(String id) {
        DsDatasource ds = dsDatasourceMapper.selectById(id);
        if (ds == null) {
            throw new BusinessException(ResultCode.ERROR, "数据源不存在");
        }
        return ds;
    }

    private long countTables(String dsId) {
        Long c = dsTableMapper.selectCount(new LambdaQueryWrapper<DsTable>().eq(DsTable::getDsId, dsId));
        return c == null ? 0L : c;
    }

    private DataSourceVO toVO(DsDatasource d, Long tableCount) {
        DataSourceVO vo = new DataSourceVO();
        vo.setId(d.getId());
        vo.setTenantId(d.getTenantId());
        vo.setName(d.getName());
        vo.setType(d.getType());
        vo.setHost(d.getHost());
        vo.setPort(d.getPort());
        vo.setDatabase(d.getDbName());
        vo.setUsername(d.getUsername());
        vo.setStatus(d.getStatus());
        vo.setLastTestTime(d.getLastTestTime());
        vo.setSyncStatus(d.getSyncStatus());
        vo.setLastSyncTime(d.getLastSyncTime());
        vo.setDescription(d.getDescription());
        vo.setTableCount(tableCount);
        return vo;
    }

    private String encryptIfPresent(String pwd) {
        return (pwd == null || pwd.isEmpty()) ? null : aesEncryptor.encrypt(pwd);
    }

    private String decrypt(String encrypted) {
        if (encrypted == null || encrypted.isEmpty()) {
            return "";
        }
        try {
            return aesEncryptor.decrypt(encrypted);
        } catch (Exception e) {
            // 兼容历史明文或解密失败的情况：按明文尝试连接
            return encrypted;
        }
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }

    /** 从异常链里提取最里层的友好信息（连接失败通常是 SQLException 链） */
    private String extractError(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String msg = t.getMessage();
        if (msg == null || msg.isEmpty()) {
            msg = e.getMessage();
        }
        return msg == null ? "未知错误" : msg;
    }
}
