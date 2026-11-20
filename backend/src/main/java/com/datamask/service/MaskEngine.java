package com.datamask.service;

import com.datamask.common.util.AesEncryptor;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.MaskRule;
import com.datamask.domain.po.MaskTask;
import com.datamask.dto.MaskFieldRule;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.MaskRuleMapper;
import com.datamask.mapper.MaskTaskMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脱敏执行引擎：源表 → 目标表的字段级脱敏。
 *
 * <p>流程：连接源库 → 建目标表（复制源表结构）→ 读源表 → 按 fieldRules 逐字段脱敏 → 批量写目标表 → 回写任务状态。</p>
 *
 * <p>算法说明：char 打码与前端 utils.js 的 maskValue 保持一致；fpe/ope/rand 目前是演示用数值变换
 * （非密码学保型/保序加密），后续可替换为真实 FPE/OPE 实现。</p>
 */
@Slf4j
@Service
public class MaskEngine {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int BATCH_SIZE = 500;

    @Resource
    private MaskTaskMapper maskTaskMapper;
    @Resource
    private MaskRuleMapper maskRuleMapper;
    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
    @Resource
    private JdbcConnectionFactory connectionFactory;
    @Resource
    private AesEncryptor aesEncryptor;

    /** 执行脱敏任务（由线程池调用）。 */
    public void execute(String taskId) {
        MaskTask task = maskTaskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        task.setStatus("running");
        task.setProgress(0);
        maskTaskMapper.updateById(task);

        DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
        if (ds == null) {
            fail(task, "数据源不存在");
            return;
        }

        try {
            List<MaskFieldRule> fieldRules = parseFieldRules(task.getFieldRules());
            Map<String, MaskRule> ruleMap = loadRules(fieldRules);
            String plainPwd = aesEncryptor.decrypt(ds.getPassword());

            try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
                // 连接默认库即源库，源表直接用表名；目标表按 targetDb 决定是否跨库
                String sourceTable = quote(task.getSourceTable());
                String targetTable = fullTableName(task.getTargetDb(), task.getTargetTable());

                ensureTargetTable(conn, targetTable, sourceTable);
                int total = countRows(conn, sourceTable);
                int masked = copyAndMask(conn, sourceTable, targetTable, fieldRules, ruleMap, task, total);
                // 成功后再抽样源表真实值，生成字段级「脱敏前后对比样本」，供详情页展示
                List<Map<String, Object>> samples = collectSamples(conn, sourceTable, fieldRules, ruleMap);

                task.setProgress(100);
                task.setStatus("success");
                task.setFinishedAt(now());
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("target", targetTable);
                result.put("totalRows", total);
                result.put("maskedColumns", fieldRules.size());
                result.put("samples", samples);
                task.setResult(writeJson(result));
                maskTaskMapper.updateById(task);
                log.info("脱敏任务 [{}] 完成：{} 行已写入 {}", taskId, masked, targetTable);
            }
        } catch (Exception e) {
            log.error("脱敏任务 [{}] 执行失败：{}", taskId, e.getMessage(), e);
            fail(task, e.getMessage());
        }
    }

    /** 建目标表：先删后建，复制源表结构（含索引、自增），保证每次运行得到干净的目标表。 */
    private void ensureTargetTable(Connection conn, String targetTable, String sourceTable) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DROP TABLE IF EXISTS " + targetTable);
            st.executeUpdate("CREATE TABLE " + targetTable + " LIKE " + sourceTable);
        }
    }

    /** 读源表、逐字段脱敏、批量写目标表，返回处理行数。 */
    private int copyAndMask(Connection conn, String sourceTable, String targetTable,
                            List<MaskFieldRule> fieldRules, Map<String, MaskRule> ruleMap,
                            MaskTask task, int total) throws SQLException {
        Map<String, MaskRule> colRule = new LinkedHashMap<>();
        for (MaskFieldRule fr : fieldRules) {
            MaskRule rule = ruleMap.get(fr.getRuleId());
            if (rule != null) {
                colRule.put(fr.getColumn(), rule);
            }
        }

        int done = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM " + sourceTable)) {
            ResultSetMetaData md = rs.getMetaData();
            int colCount = md.getColumnCount();
            List<String> cols = new ArrayList<>();
            for (int i = 1; i <= colCount; i++) {
                cols.add(md.getColumnLabel(i));
            }
            String insertSql = buildInsertSql(targetTable, cols);
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                int batch = 0;
                while (rs.next()) {
                    for (int i = 1; i <= colCount; i++) {
                        Object val = rs.getObject(i);
                        MaskRule rule = colRule.get(cols.get(i - 1));
                        if (rule != null && val != null) {
                            val = mask(rule, val);
                        }
                        ps.setObject(i, val);
                    }
                    ps.addBatch();
                    if (++batch >= BATCH_SIZE) {
                        ps.executeBatch();
                        batch = 0;
                    }
                    done++;
                    updateProgress(task, total, done);
                }
                if (batch > 0) {
                    ps.executeBatch();
                }
            }
        }
        return done;
    }

    /** 组装 INSERT 语句（显式列出所有列，保留原主键值，便于源表↔目标表行对行追溯）。 */
    private String buildInsertSql(String targetTable, List<String> cols) {
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(targetTable).append(" (");
        StringBuilder ph = new StringBuilder(") VALUES (");
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) {
                sql.append(", ");
                ph.append(", ");
            }
            sql.append(quote(cols.get(i)));
            ph.append("?");
        }
        return sql.append(ph).append(")").toString();
    }

    /** 单值脱敏：按规则算法分派。 */
    private Object mask(MaskRule rule, Object value) {
        String algo = rule.getAlgorithm();
        if (algo == null) {
            return value;
        }
        switch (algo) {
            case "char":
                return maskChar(rule.getId(), String.valueOf(value));
            case "token":
                return "P-" + String.format("%010d", (long) (Math.random() * 10000000000L));
            case "fpe":
            case "ope":
            case "rand":
                return maskNumber(algo, value);
            default:
                return value;
        }
    }

    /** 字符打码，规则 ID 与前端 utils.js maskValue 一一对应。 */
    private String maskChar(String ruleId, String v) {
        if (v == null || v.isEmpty()) {
            return v;
        }
        switch (ruleId == null ? "" : ruleId) {
            case "mr_phone_hide":
            case "mr_dyn_phone":
                return v.length() > 7 ? v.substring(0, 3) + "****" + v.substring(7) : v;
            case "mr_id_card_hide":
            case "mr_dyn_id_card":
                return v.length() > 10 ? v.substring(0, 6) + "********" + v.substring(v.length() - 4) : v;
            case "mr_name_mask":
                return v.substring(0, 1) + "*".repeat(Math.max(1, v.length() - 1));
            case "mr_email_mask": {
                int at = v.indexOf('@');
                return at < 0 ? v : v.substring(0, 1) + "*****" + v.substring(at);
            }
            case "mr_bank_card_tail":
                return v.length() > 4 ? "*".repeat(v.length() - 4) + v.substring(v.length() - 4) : v;
            default:
                return "*".repeat(v.length());
        }
    }

    /** 数值变换（演示近似，非密码学 FPE/OPE）。 */
    private Object maskNumber(String algo, Object value) {
        try {
            BigDecimal n = new BigDecimal(String.valueOf(value));
            BigDecimal out;
            if ("ope".equals(algo)) {
                out = n.multiply(new BigDecimal("1.37")).add(new BigDecimal("235.12"));
            } else if ("fpe".equals(algo)) {
                out = n.add(new BigDecimal("0.5")).multiply(new BigDecimal("1.79")).add(new BigDecimal("6.31"));
            } else {
                out = n.multiply(new BigDecimal("1.234")).add(new BigDecimal("100"));
            }
            return out.setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return value;
        }
    }

    private void updateProgress(MaskTask task, int total, int done) {
        if (total <= 0) {
            return;
        }
        int pct = (int) Math.floor(done * 100.0 / total);
        if (pct > 99) {
            pct = 99; // 100 由成功收尾时设置
        }
        Integer last = task.getProgress();
        if (last == null || pct - last >= 10) {
            task.setProgress(pct);
            maskTaskMapper.updateById(task);
        }
    }

    private int countRows(Connection conn, String sourceTable) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + sourceTable)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /**
     * 为每个脱敏字段抽取源表第一个非空真实值，生成字段级「脱敏前后对比样本」。
     * 目标库方言按 MySQL 处理（与引擎其余 SQL 一致）。
     */
    private List<Map<String, Object>> collectSamples(Connection conn, String sourceTable,
                                                     List<MaskFieldRule> fieldRules, Map<String, MaskRule> ruleMap) {
        List<Map<String, Object>> samples = new ArrayList<>();
        for (MaskFieldRule fr : fieldRules) {
            MaskRule rule = ruleMap.get(fr.getRuleId());
            if (rule == null) {
                continue;
            }
            Object before;
            try {
                before = readFirstNonNull(conn, sourceTable, fr.getColumn());
            } catch (SQLException e) {
                log.warn("抽样字段 {} 失败：{}", fr.getColumn(), e.getMessage());
                continue;
            }
            if (before == null) {
                continue;
            }
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("column", fr.getColumn());
            s.put("ruleName", rule.getName());
            s.put("before", String.valueOf(before));
            s.put("after", String.valueOf(mask(rule, before)));
            samples.add(s);
        }
        return samples;
    }

    private Object readFirstNonNull(Connection conn, String sourceTable, String column) throws SQLException {
        String sql = "SELECT " + quote(column) + " FROM " + sourceTable
                + " WHERE " + quote(column) + " IS NOT NULL LIMIT 1";
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getObject(1) : null;
        }
    }

    private Map<String, MaskRule> loadRules(List<MaskFieldRule> fieldRules) {
        Map<String, MaskRule> map = new HashMap<>();
        for (MaskFieldRule fr : fieldRules) {
            if (fr.getRuleId() != null && !map.containsKey(fr.getRuleId())) {
                MaskRule rule = maskRuleMapper.selectById(fr.getRuleId());
                if (rule != null) {
                    map.put(fr.getRuleId(), rule);
                }
            }
        }
        return map;
    }

    private List<MaskFieldRule> parseFieldRules(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<MaskFieldRule>>() {
            });
        } catch (Exception e) {
            throw new IllegalStateException("解析字段规则失败：" + e.getMessage(), e);
        }
    }

    private String writeJson(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("序列化结果失败：" + e.getMessage(), e);
        }
    }

    private void fail(MaskTask task, String msg) {
        task.setStatus("failed");
        task.setError(msg);
        task.setFinishedAt(now());
        maskTaskMapper.updateById(task);
    }

    private String fullTableName(String db, String table) {
        return (db == null || db.isEmpty()) ? quote(table) : quote(db) + "." + quote(table);
    }

    private String quote(String identifier) {
        return "`" + identifier.replace("`", "") + "`";
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }
}
