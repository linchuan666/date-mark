package com.datamask.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.datamask.common.util.AesEncryptor;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.MaskRule;
import com.datamask.domain.po.SyncTask;
import com.datamask.dto.MaskFieldRule;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.MaskRuleMapper;
import com.datamask.mapper.SyncTaskMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 把 binlog 行事件脱敏后应用到目标表。
 * <p>所有操作按主键幂等：INSERT/UPDATE 使用 upsert，DELETE 按主键删除。</p>
 */
@Slf4j
@Component
public class SyncApplier {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource
    private SyncTaskMapper syncTaskMapper;
    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
    @Resource
    private MaskRuleMapper maskRuleMapper;
    @Resource
    private MaskEngine maskEngine;
    @Resource
    private JdbcConnectionFactory connectionFactory;
    @Resource
    private AesEncryptor aesEncryptor;
    @Resource
    private JdbcTemplate jdbcTemplate;

    public void apply(List<SyncEvent> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        Map<String, List<SyncEvent>> byTask = new LinkedHashMap<>();
        for (SyncEvent e : events) {
            byTask.computeIfAbsent(e.getTaskId(), k -> new ArrayList<>()).add(e);
        }
        for (Map.Entry<String, List<SyncEvent>> entry : byTask.entrySet()) {
            applyTask(entry.getKey(), entry.getValue());
        }
    }

    private void applyTask(String taskId, List<SyncEvent> events) {
        SyncTask task = syncTaskMapper.selectById(taskId);
        if (task == null || !"running".equals(task.getStatus())) {
            return;
        }
        DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
        if (ds == null) {
            fail(task, "数据源不存在");
            throw new IllegalStateException("同步任务数据源不存在：" + taskId);
        }
        List<MaskFieldRule> fieldRules = parseRules(task.getFieldRules());
        Map<String, MaskRule> ruleMap = loadRules(fieldRules);
        String plainPwd;
        try {
            plainPwd = aesEncryptor.decrypt(ds.getPassword());
        } catch (Exception e) {
            plainPwd = ds.getPassword();
        }
        String target = targetName(task, ds);

        try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
            List<String> pkCols = primaryKeyColumns(conn, ds.getDbName(), task.getSourceTable());
            if (pkCols.isEmpty()) {
                throw new SQLException("源表没有主键，无法幂等同步：" + task.getSourceTable());
            }
            conn.setAutoCommit(false);
            try {
                for (SyncEvent event : events) {
                    applyEvent(conn, target, pkCols, fieldRules, ruleMap, event);
                }
                conn.commit();
            } catch (Exception e) {
                rollbackQuietly(conn);
                throw e;
            }
            updateCheckpoint(task, events.get(events.size() - 1));
        } catch (Exception e) {
            log.error("同步任务 [{}] 应用失败：{}", taskId, e.getMessage(), e);
            fail(task, e.getMessage());
            throw new IllegalStateException("同步失败：" + e.getMessage(), e);
        }
    }

    private void applyEvent(Connection conn, String target, List<String> pkCols,
                            List<MaskFieldRule> fieldRules, Map<String, MaskRule> ruleMap,
                            SyncEvent event) throws SQLException {
        String type = event.getEventType();
        Map<String, Object> before = event.getBefore();
        Map<String, Object> after = event.getAfter();

        if ("DELETE".equals(type)) {
            if (before != null && !before.isEmpty()) {
                delete(conn, target, pkCols, before);
            }
            return;
        }
        if (after == null || after.isEmpty()) {
            return;
        }

        // 主键变更：先删除旧行，再插入新行
        if ("UPDATE".equals(type) && before != null && !before.isEmpty() && pkChanged(pkCols, before, after)) {
            delete(conn, target, pkCols, before);
        }
        upsert(conn, target, pkCols, fieldRules, ruleMap, after);
    }

    private boolean pkChanged(List<String> pkCols, Map<String, Object> before, Map<String, Object> after) {
        for (String pk : pkCols) {
            if (!Objects.equals(String.valueOf(before.get(pk)), String.valueOf(after.get(pk)))) {
                return true;
            }
        }
        return false;
    }

    private void upsert(Connection conn, String target, List<String> pkCols,
                        List<MaskFieldRule> fieldRules, Map<String, MaskRule> ruleMap,
                        Map<String, Object> after) throws SQLException {
        Map<String, Object> values = new LinkedHashMap<>(after);
        for (MaskFieldRule fr : fieldRules) {
            if (fr.getColumn() == null || !values.containsKey(fr.getColumn())) {
                continue;
            }
            MaskRule rule = ruleMap.get(fr.getRuleId());
            if (rule == null) {
                continue;
            }
            Object v = values.get(fr.getColumn());
            if (v != null) {
                values.put(fr.getColumn(), maskEngine.maskValue(rule, v));
            }
        }

        List<String> cols = new ArrayList<>(values.keySet());
        List<String> updateCols = new ArrayList<>();
        for (String c : cols) {
            if (!containsIgnoreCase(pkCols, c)) {
                updateCols.add(c);
            }
        }
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(target).append(" (");
        StringBuilder ph = new StringBuilder(") VALUES (");
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) {
                sql.append(", ");
                ph.append(", ");
            }
            sql.append(quote(cols.get(i)));
            ph.append("?");
        }
        sql.append(ph).append(")");
        if (updateCols.isEmpty()) {
            sql = new StringBuilder("INSERT IGNORE INTO ").append(target).append(" (");
            for (int i = 0; i < cols.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(quote(cols.get(i)));
            }
            sql.append(") VALUES (");
            for (int i = 0; i < cols.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
            }
            sql.append(")");
        } else {
            sql.append(" ON DUPLICATE KEY UPDATE ");
            for (int i = 0; i < updateCols.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(quote(updateCols.get(i))).append("=VALUES(").append(quote(updateCols.get(i))).append(")");
            }
        }

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            for (String col : cols) {
                Object v = values.get(col);
                if (v == null) {
                    ps.setObject(i++, null);
                } else {
                    ps.setObject(i++, v);
                }
            }
            ps.executeUpdate();
        }
    }

    private void delete(Connection conn, String target, List<String> pkCols,
                        Map<String, Object> row) throws SQLException {
        StringBuilder sql = new StringBuilder("DELETE FROM ").append(target).append(" WHERE ");
        for (int i = 0; i < pkCols.size(); i++) {
            if (i > 0) {
                sql.append(" AND ");
            }
            sql.append(quote(pkCols.get(i))).append(" = ?");
        }
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int i = 1;
            for (String pk : pkCols) {
                ps.setObject(i++, row.get(pk));
            }
            ps.executeUpdate();
        }
    }

    private List<String> primaryKeyColumns(Connection conn, String catalog, String table) throws SQLException {
        TreeMap<Integer, String> ordered = new TreeMap<>();
        DatabaseMetaData md = conn.getMetaData();
        try (ResultSet rs = md.getPrimaryKeys(catalog, null, table)) {
            while (rs.next()) {
                ordered.put(rs.getInt("KEY_SEQ"), rs.getString("COLUMN_NAME"));
            }
        }
        return new ArrayList<>(ordered.values());
    }

    private void updateCheckpoint(SyncTask task, SyncEvent last) {
        String eventAt = formatTime(last.getExecuteTime());
        syncTaskMapper.update(null, new LambdaUpdateWrapper<SyncTask>()
                .eq(SyncTask::getId, task.getId())
                .set(SyncTask::getBinlogFile, last.getBinlogFile())
                .set(SyncTask::getBinlogPos, last.getBinlogPos())
                .set(SyncTask::getLastEventAt, eventAt)
                .set(SyncTask::getLastError, null)
                .set(SyncTask::getUpdateDate, now()));
        jdbcTemplate.update("INSERT INTO sync_checkpoint (task_id, binlog_file, binlog_pos, gtid_set, update_time) "
                        + "VALUES (?, ?, ?, NULL, NOW()) ON DUPLICATE KEY UPDATE "
                        + "binlog_file=VALUES(binlog_file), binlog_pos=VALUES(binlog_pos), update_time=NOW()",
                task.getId(), last.getBinlogFile(), last.getBinlogPos());
    }

    private void fail(SyncTask task, String error) {
        String msg = error == null ? "未知错误" : (error.length() > 500 ? error.substring(0, 500) : error);
        syncTaskMapper.update(null, new LambdaUpdateWrapper<SyncTask>()
                .eq(SyncTask::getId, task.getId())
                .set(SyncTask::getStatus, "failed")
                .set(SyncTask::getLastError, msg)
                .set(SyncTask::getUpdateDate, now()));
    }

    private Map<String, MaskRule> loadRules(List<MaskFieldRule> fieldRules) {
        List<String> ids = new ArrayList<>();
        for (MaskFieldRule fr : fieldRules) {
            if (fr.getRuleId() != null && !ids.contains(fr.getRuleId())) {
                ids.add(fr.getRuleId());
            }
        }
        Map<String, MaskRule> map = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return map;
        }
        for (MaskRule rule : maskRuleMapper.selectBatchIds(ids)) {
            map.put(rule.getId(), rule);
        }
        return map;
    }

    private List<MaskFieldRule> parseRules(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<MaskFieldRule>>() {
            });
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private String targetName(SyncTask task, DsDatasource ds) {
        String db = task.getTargetDb() == null || task.getTargetDb().isBlank()
                ? ds.getDbName() : task.getTargetDb();
        return quote(db) + "." + quote(task.getTargetTable());
    }

    private String quote(String identifier) {
        return "`" + identifier.replace("`", "") + "`";
    }

    private boolean containsIgnoreCase(List<String> list, String value) {
        for (String s : list) {
            if (s.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (Exception ignored) {
        }
    }

    private String formatTime(long millis) {
        if (millis <= 0) {
            return now();
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(DT);
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }
}