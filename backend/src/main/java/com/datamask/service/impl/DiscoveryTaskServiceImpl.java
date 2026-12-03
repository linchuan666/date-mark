package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.AesEncryptor;
import com.datamask.common.util.SecurityUtil;
import com.datamask.config.QuartzTaskScheduler;
import com.datamask.domain.po.DiscRule;
import com.datamask.domain.po.DiscTask;
import com.datamask.domain.po.DsColumn;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.DsTable;
import com.datamask.domain.vo.resp.DiscoveryHitVO;
import com.datamask.domain.vo.resp.DiscoveryResultVO;
import com.datamask.domain.vo.resp.DiscoverySummaryVO;
import com.datamask.domain.vo.resp.DiscoveryTaskVO;
import com.datamask.domain.vo.resp.ExactCountResultVO;
import com.datamask.domain.vo.resp.SampleResultVO;
import com.datamask.domain.vo.resp.TableCountVO;
import com.datamask.dto.DiscoveryTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.DiscRuleMapper;
import com.datamask.mapper.DiscTaskMapper;
import com.datamask.mapper.DsColumnMapper;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.DsTableMapper;
import com.datamask.service.DiscoveryTaskService;
import com.datamask.service.JdbcConnectionFactory;
import com.datamask.service.MetadataReader;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 发现任务服务：CRUD + 敏感列发现执行引擎。
 * <p>
 * 执行流程：加载任务选中的规则 → 打开外部数据源连接 → 逐表读缓存列元数据 + 抽样内容，
 * 用每条规则的正则（大小写不敏感、find 语义）同时匹配「列名」与「抽样值」，
 * 命中即回填 ds_column.sensitive_flag / sensitive_type，并汇总成结果写入任务。
 */
@Slf4j
@Service
public class DiscoveryTaskServiceImpl implements DiscoveryTaskService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int SAMPLE_ROWS = 20;
    private static final Pattern SAFE_TABLE = Pattern.compile("^[A-Za-z0-9_]+$");
    /** 精确统计单表超时秒数 */
    private static final int EXACT_COUNT_TIMEOUT_SECONDS = 3;
    /** 精确统计数据在内存中的保留时长：30 分钟 */
    private static final long EXACT_COUNT_JOB_TTL_MS = 30 * 60 * 1000L;

    @Resource
    private DiscTaskMapper discTaskMapper;
    @Resource
    private DiscRuleMapper discRuleMapper;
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
    @Resource
    private QuartzTaskScheduler quartzTaskScheduler;
    @Resource(name = "countExecutor")
    private ThreadPoolTaskExecutor countExecutor;

    /** 精确统计任务的内存状态，key = 发现任务 ID。 */
    private final Map<String, ExactCountState> exactCountJobs = new ConcurrentHashMap<>();

    @Override
    public List<DiscoveryTaskVO> list() {
        List<DiscTask> tasks = discTaskMapper.selectList(
                new LambdaQueryWrapper<DiscTask>().orderByDesc(DiscTask::getCreateDate));
        List<DiscoveryTaskVO> result = new ArrayList<>();
        for (DiscTask t : tasks) {
            result.add(toVO(t));
        }
        return result;
    }

    @Override
    public DiscoveryTaskVO create(DiscoveryTaskDTO dto) {
        DsDatasource ds = dsDatasourceMapper.selectById(dto.getSourceId());
        if (ds == null) {
            throw new BusinessException(ResultCode.ERROR, "数据源不存在");
        }
        DiscTask t = new DiscTask();
        t.setTenantId(blankToDefault(dto.getTenantId(), "t1"));
        t.setName(dto.getName().trim());
        t.setSourceId(dto.getSourceId());
        t.setTableIds(writeJson(dto.getTableIds() == null ? new ArrayList<>() : dto.getTableIds()));
        t.setRuleIds(writeJson(dto.getRuleIds() == null ? new ArrayList<>() : dto.getRuleIds()));
        t.setSchedule(blankToDefault(dto.getSchedule(), "immediate"));
        t.setCron("cron".equals(t.getSchedule()) ? dto.getCron() : null);
        t.setStatus("pending");
        t.setProgress(0);
        t.setCreatedAt(now());
        t.setCreateBy(SecurityUtil.getUsername());
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setCreateDate(now());
        t.setUpdateDate(now());
        if ("cron".equals(t.getSchedule())) {
            // 落库前先校验 cron，非法则直接报错，避免留下永不被调度的孤儿任务
            QuartzTaskScheduler.validateCron(t.getCron());
        }
        discTaskMapper.insert(t);

        if ("cron".equals(t.getSchedule())) {
            // 定时任务：注册 Quartz 调度，初始 pending，到期后由 DiscoveryJob 触发扫描
            quartzTaskScheduler.scheduleDiscovery(t.getId(), t.getCron());
        } else {
            // 立即执行：同步跑一次，返回时已带结果
            execute(t);
        }
        return toVO(t);
    }

    @Override
    public void delete(String id) {
        getOrThrow(id);
        discTaskMapper.deleteById(id);
        quartzTaskScheduler.unscheduleDiscovery(id);
    }

    @Override
    public DiscoveryTaskVO trigger(String id) {
        DiscTask t = getOrThrow(id);
        // 扫描是同步执行的；running 防重，避免 cron 触发 / 手动触发重叠导致并发扫描
        if ("running".equals(t.getStatus())) {
            return toVO(t);
        }
        execute(t);
        return toVO(t);
    }

    @Override
    public DiscoveryTaskVO updateSchedule(String id, ScheduleUpdateDTO dto) {
        getOrThrow(id);
        String schedule = blankToDefault(dto.getSchedule(), "immediate");
        String cron = "cron".equals(schedule) ? dto.getCron() : null;
        if ("cron".equals(schedule)) {
            // 落库前先校验 cron，非法则直接报错，避免覆盖成无效计划
            QuartzTaskScheduler.validateCron(cron);
        }
        // 先注销旧调度（幂等：非 cron 任务调用也安全）
        quartzTaskScheduler.unscheduleDiscovery(id);

        // 用 UpdateWrapper 显式落库，保证能把 cron/result/error/finishedAt 置空
        LambdaUpdateWrapper<DiscTask> uw = new LambdaUpdateWrapper<DiscTask>()
                .eq(DiscTask::getId, id)
                .set(DiscTask::getSchedule, schedule)
                .set(DiscTask::getCron, cron)
                .set(DiscTask::getUpdateBy, SecurityUtil.getUsername())
                .set(DiscTask::getUpdateDate, now());
        if ("cron".equals(schedule)) {
            // 定时：重置为待执行，等待 Quartz 到期触发
            uw.set(DiscTask::getStatus, "pending")
                    .set(DiscTask::getProgress, 0)
                    .set(DiscTask::getFinishedAt, null)
                    .set(DiscTask::getResult, null)
                    .set(DiscTask::getError, null);
            discTaskMapper.update(null, uw);
            quartzTaskScheduler.scheduleDiscovery(id, cron);
        } else {
            // 改为立即执行：先落库计划，再同步跑一次
            discTaskMapper.update(null, uw);
            execute(getOrThrow(id));
        }
        return toVO(getOrThrow(id));
    }

    // ---- 执行引擎 ----

    private void execute(DiscTask task) {
        task.setStatus("running");
        task.setProgress(0);
        task.setError(null);
        discTaskMapper.updateById(task);
        try {
            DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
            if (ds == null) {
                throw new BusinessException(ResultCode.ERROR, "数据源不存在");
            }
            List<DiscRule> rules = loadRules(task);
            try (Connection conn = connectionFactory.connect(ds, decrypt(ds.getPassword()))) {
                DiscoveryResultVO result = scan(task, ds, rules, conn);
                task.setResult(writeJson(result));
                task.setStatus("success");
                task.setProgress(100);
            }
        } catch (Exception e) {
            log.warn("发现任务执行失败 taskId={}: {}", task.getId(), e.getMessage());
            task.setStatus("failed");
            task.setError(extractError(e));
        } finally {
            task.setFinishedAt(now());
            task.setUpdateBy(SecurityUtil.getUsername());
            task.setUpdateDate(now());
            discTaskMapper.updateById(task);
        }
    }

    private List<DiscRule> loadRules(DiscTask task) {
        List<String> ruleIds = readJson(task.getRuleIds(), new TypeReference<List<String>>() {
        });
        if (ruleIds == null || ruleIds.isEmpty()) {
            return new ArrayList<>();
        }
        return discRuleMapper.selectList(new LambdaQueryWrapper<DiscRule>().in(DiscRule::getId, ruleIds));
    }

    private DiscoveryResultVO scan(DiscTask task, DsDatasource ds, List<DiscRule> rules, Connection conn) throws SQLException {
        List<DiscoveryHitVO> items = new ArrayList<>();
        List<String> tableNames = readJson(task.getTableIds(), new TypeReference<List<String>>() {
        });
        if (tableNames == null) {
            tableNames = new ArrayList<>();
        }

        List<Pattern> patterns = new ArrayList<>();
        for (DiscRule r : rules) {
            patterns.add(Pattern.compile(r.getRegex(), Pattern.CASE_INSENSITIVE));
        }

        int tablesScanned = 0;
        long rowsScanned = 0;

        for (String tableName : tableNames) {
            if (tableName == null || !SAFE_TABLE.matcher(tableName).matches()) {
                continue;
            }
            DsTable table = dsTableMapper.selectOne(new LambdaQueryWrapper<DsTable>()
                    .eq(DsTable::getDsId, ds.getId())
                    .eq(DsTable::getTableName, tableName));
            if (table == null) {
                continue; // 元数据缓存里没有这张表，跳过
            }
            tablesScanned++;
            rowsScanned += (table.getEstimatedRows() == null ? 0L : table.getEstimatedRows());

            List<DsColumn> columns = dsColumnMapper.selectList(new LambdaQueryWrapper<DsColumn>()
                    .eq(DsColumn::getTableId, table.getId())
                    .orderByAsc(DsColumn::getId));

            // 重复扫描前先清空本表旧敏感标记，避免规则变更后残留过期结果
            for (DsColumn col : columns) {
                if ("1".equals(col.getSensitiveFlag()) || col.getSensitiveType() != null) {
                    col.setSensitiveFlag("0");
                    col.setSensitiveType(null);
                    dsColumnMapper.updateById(col);
                }
            }

            // 抽样内容：失败（如表被删除）时退化为仅列名匹配
            Map<String, List<String>> sampleByCol = new HashMap<>();
            try {
                sampleByCol = sampleByColumn(conn, tableName);
            } catch (SQLException e) {
                log.warn("抽样失败 table={}: {}", tableName, e.getMessage());
            }

            for (DsColumn col : columns) {
                for (int i = 0; i < rules.size(); i++) {
                    if (matches(patterns.get(i), col.getColumnName(), sampleByCol.get(col.getColumnName()))) {
                        DiscoveryHitVO hit = new DiscoveryHitVO();
                        hit.setTable(tableName);
                        hit.setTableComment(table.getTableComment());
                        hit.setColumn(col.getColumnName());
                        hit.setColumnType(col.getColumnType());
                        hit.setSensitiveType(rules.get(i).getType());
                        hit.setRuleName(rules.get(i).getName());
                        items.add(hit);

                        // 回填 ds_column 敏感标记
                        col.setSensitiveFlag("1");
                        col.setSensitiveType(rules.get(i).getType());
                        dsColumnMapper.updateById(col);
                        break; // 命中即取第一条规则
                    }
                }
            }
        }

        DiscoveryResultVO result = new DiscoveryResultVO();
        result.setItems(items);
        DiscoverySummaryVO summary = new DiscoverySummaryVO();
        summary.setTables(tablesScanned);
        summary.setRows(rowsScanned);
        summary.setHits(items.size());
        result.setSummary(summary);
        return result;
    }

    private boolean matches(Pattern p, String columnName, List<String> values) {
        if (columnName != null && p.matcher(columnName).find()) {
            return true;
        }
        if (values != null) {
            for (String v : values) {
                if (v != null && p.matcher(v).find()) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<String, List<String>> sampleByColumn(Connection conn, String tableName) throws SQLException {
        Map<String, List<String>> map = new HashMap<>();
        SampleResultVO sample = metadataReader.sample(conn, tableName, SAMPLE_ROWS);
        if (sample.getColumns() == null) {
            return map;
        }
        for (String c : sample.getColumns()) {
            map.put(c, new ArrayList<>());
        }
        if (sample.getRows() != null) {
            for (Map<String, Object> row : sample.getRows()) {
                for (String c : sample.getColumns()) {
                    Object v = row.get(c);
                    map.get(c).add(v == null ? null : String.valueOf(v));
                }
            }
        }
        return map;
    }

    // =====================================================================
    // 精确行数统计（异步 + 每表超时回退估算）
    // =====================================================================

    @Override
    public ExactCountResultVO startExactCount(String id) {
        DiscTask task = getOrThrow(id);
        purgeOldExactCountJobs();
        ExactCountState running = exactCountJobs.get(id);
        if (running != null && "running".equals(running.status)) {
            return toExactCountVO(id, running);
        }
        ExactCountState state = new ExactCountState();
        state.status = "running";
        state.startedAt = now();
        exactCountJobs.put(id, state);
        try {
            countExecutor.execute(() -> doExactCount(task, state));
        } catch (TaskRejectedException e) {
            state.status = "failed";
            state.message = "精确统计任务过多，请稍后再试";
            state.finishedAt = now();
            state.finishedMs = System.currentTimeMillis();
        }
        return toExactCountVO(id, state);
    }

    @Override
    public ExactCountResultVO getExactCount(String id) {
        getOrThrow(id);
        ExactCountState state = exactCountJobs.get(id);
        if (state == null) {
            ExactCountResultVO idle = new ExactCountResultVO();
            idle.setTaskId(id);
            idle.setStatus("idle");
            return idle;
        }
        return toExactCountVO(id, state);
    }

    private void doExactCount(DiscTask task, ExactCountState state) {
        List<TableCountVO> result = new ArrayList<>();
        long total = 0L;
        int exact = 0;
        int estimated = 0;
        try {
            DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
            if (ds == null) {
                throw new BusinessException(ResultCode.ERROR, "数据源不存在");
            }
            List<String> tableNames = readJson(task.getTableIds(), new TypeReference<List<String>>() {
            });
            if (tableNames == null) {
                tableNames = new ArrayList<>();
            }
            boolean canCount = supportsExactCount(ds.getType());
            try (Connection conn = canCount ? connectionFactory.connect(ds, decrypt(ds.getPassword())) : null) {
                for (String tableName : tableNames) {
                    if (tableName == null || !SAFE_TABLE.matcher(tableName).matches()) {
                        continue;
                    }
                    TableCountVO item = new TableCountVO();
                    item.setTableName(tableName);
                    Long fallback = estimatedRows(ds.getId(), tableName);
                    if (!canCount) {
                        item.setCount(fallback);
                        item.setExact(false);
                        item.setError("该数据源类型不支持精确统计");
                        estimated++;
                    } else {
                        try {
                            item.setCount(countRows(conn, tableName, ds.getType()));
                            item.setExact(true);
                            exact++;
                        } catch (SQLException e) {
                            item.setCount(fallback);
                            item.setExact(false);
                            item.setError(extractError(e));
                            estimated++;
                        }
                    }
                    if (item.getCount() != null) {
                        total += item.getCount();
                    }
                    result.add(item);
                }
            }
            state.tables = result;
            state.total = total;
            state.exactCount = exact;
            state.estimatedCount = estimated;
            state.status = "success";
            state.message = result.isEmpty()
                    ? "任务未选择可统计的表"
                    : String.format("共 %d 张表：%d 张精确，%d 张估算", result.size(), exact, estimated);
        } catch (Exception e) {
            state.tables = result;
            state.total = total;
            state.exactCount = exact;
            state.estimatedCount = estimated;
            state.status = "failed";
            state.message = extractError(e);
        } finally {
            state.finishedAt = now();
            state.finishedMs = System.currentTimeMillis();
        }
    }

    /** 只对支持 COUNT(*) 且可控超时的数据源做精确统计；Hive 等直接回退估算。 */
    private boolean supportsExactCount(String type) {
        return "MySQL".equalsIgnoreCase(type)
                || "StarRocks".equalsIgnoreCase(type)
                || "Oracle".equalsIgnoreCase(type);
    }

    private long countRows(Connection conn, String tableName, String type) throws SQLException {
        String hint = "MySQL".equalsIgnoreCase(type)
                ? "/*+ MAX_EXECUTION_TIME(" + EXACT_COUNT_TIMEOUT_SECONDS * 1000 + ") */ "
                : "";
        String sql = "SELECT " + hint + "COUNT(*) FROM " + quoteIdentifier(tableName, type);
        try (Statement st = conn.createStatement()) {
            st.setQueryTimeout(EXACT_COUNT_TIMEOUT_SECONDS);
            try (ResultSet rs = st.executeQuery(sql)) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private String quoteIdentifier(String tableName, String type) {
        String clean = tableName.replace("`", "").replace("\"", "");
        if ("Oracle".equalsIgnoreCase(type)) {
            return "\"" + clean + "\"";
        }
        return "`" + clean + "`";
    }

    private Long estimatedRows(String dsId, String tableName) {
        DsTable table = dsTableMapper.selectOne(new LambdaQueryWrapper<DsTable>()
                .eq(DsTable::getDsId, dsId)
                .eq(DsTable::getTableName, tableName));
        return table == null || table.getEstimatedRows() == null ? 0L : table.getEstimatedRows();
    }

    private ExactCountResultVO toExactCountVO(String taskId, ExactCountState state) {
        ExactCountResultVO vo = new ExactCountResultVO();
        vo.setTaskId(taskId);
        vo.setStatus(state.status);
        vo.setTotal(state.total);
        vo.setTableCount(state.tables.size());
        vo.setExactCount(state.exactCount);
        vo.setEstimatedCount(state.estimatedCount);
        vo.setMessage(state.message);
        vo.setStartedAt(state.startedAt);
        vo.setFinishedAt(state.finishedAt);
        vo.setTables(new ArrayList<>(state.tables));
        return vo;
    }

    private void purgeOldExactCountJobs() {
        long cutoff = System.currentTimeMillis() - EXACT_COUNT_JOB_TTL_MS;
        exactCountJobs.entrySet().removeIf(e -> {
            ExactCountState s = e.getValue();
            return s.finishedMs > 0 && s.finishedMs < cutoff;
        });
    }

    /** 异步统计任务的内存状态。 */
    private static final class ExactCountState {
        volatile String status = "running";
        volatile long total;
        volatile int exactCount;
        volatile int estimatedCount;
        volatile String message;
        volatile String startedAt;
        volatile String finishedAt;
        volatile long finishedMs;
        volatile List<TableCountVO> tables = new ArrayList<>();
    }

    // ---- 实体 / VO 转换 ----

    private DiscoveryTaskVO toVO(DiscTask t) {
        DiscoveryTaskVO vo = new DiscoveryTaskVO();
        vo.setId(t.getId());
        vo.setTenantId(t.getTenantId());
        vo.setName(t.getName());
        vo.setSourceId(t.getSourceId());
        vo.setTableIds(readJson(t.getTableIds(), new TypeReference<List<String>>() {
        }));
        vo.setRuleIds(readJson(t.getRuleIds(), new TypeReference<List<String>>() {
        }));
        vo.setSchedule(t.getSchedule());
        vo.setCron(t.getCron());
        vo.setStatus(t.getStatus());
        vo.setProgress(t.getProgress());
        vo.setCreatedAt(t.getCreatedAt());
        vo.setFinishedAt(t.getFinishedAt());
        vo.setError(t.getError());
        vo.setResult(readJson(t.getResult(), DiscoveryResultVO.class));
        return vo;
    }

    private String writeJson(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, clazz);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "反序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, TypeReference<T> tr) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, tr);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "反序列化失败：" + e.getMessage());
        }
    }

    private DiscTask getOrThrow(String id) {
        DiscTask t = discTaskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException(ResultCode.ERROR, "任务不存在");
        }
        return t;
    }

    private String blankToDefault(String v, String def) {
        return (v == null || v.isEmpty()) ? def : v;
    }

    private String decrypt(String encrypted) {
        if (encrypted == null || encrypted.isEmpty()) {
            return "";
        }
        try {
            return aesEncryptor.decrypt(encrypted);
        } catch (Exception e) {
            return encrypted; // 兼容历史明文
        }
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }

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
