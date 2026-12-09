package com.datamask.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.datamask.common.util.AesEncryptor;
import com.datamask.config.CdcBaselineProperties;
import com.datamask.config.MaskEngineProperties;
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
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 脱敏执行引擎（千万级表按批处理）。
 *
 * <h3>执行模式</h3>
 * <ul>
 *   <li>{@code target}：源表只读，结果写入目标库/目标表。采用 MySQL 流式读取 + 批量 INSERT，
 *       读取不把整表装进 JVM 内存。</li>
 *   <li>{@code inplace}：原地脱敏回写源表。采用「主键 keyset 分页读取 → Java 计算脱敏值 →
 *       按主键批量 UPDATE」，每批一个独立事务；不 RENAME 表，不影响外键。</li>
 * </ul>
 *
 * <h3>大表关键设计</h3>
 * <ul>
 *   <li>只处理一批（默认 2000 行）的数据，内存占用与表大小无关；</li>
 *   <li>原地模式在源库维护游标表 {@code __mask_progress}，游标与数据更新在<b>同一事务</b>内提交，
 *       进程崩溃/失败后可从未提交位置继续，避免非幂等算法被重复执行；</li>
 *   <li>死锁（1213）/锁等待超时（1205）自动退避重试；批间可配置休眠限流；</li>
 *   <li>备份策略：{@code full}（整行）/ {@code light}（主键+脱敏列）/ {@code none}，可按任务覆盖全局配置。</li>
 * </ul>
 *
 * <p>算法说明：char 打码与前端 utils.js 的 maskValue 保持一致；fpe/ope/rand 目前是演示用数值变换
 * （非密码学保型/保序加密），后续可替换为真实 FPE/OPE 实现。</p>
 */
@Slf4j
@Service
public class MaskEngine {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String MODE_TARGET = "target";
    private static final String MODE_INPLACE = "inplace";
    private static final String BACKUP_FULL = "full";
    private static final String BACKUP_LIGHT = "light";
    private static final String BACKUP_NONE = "none";
    private static final String PROGRESS_TABLE = "__mask_progress";
    private static final String INDEX_KEEP = "keep";
    private static final String INDEX_DROP = "drop";
    private static final String INDEX_REBUILD = "rebuild";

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
    @Resource
    private MaskEngineProperties props;
    @Resource
    private ConfigService configService;
    @Resource
    private CdcBaselineProperties baselineProps;

    /** 单值脱敏入口，供实时同步等复用。 */
    public Object maskValue(MaskRule rule, Object value) {
        if (value == null) {
            return null;
        }
        return mask(rule, value);
    }

    /** 执行脱敏任务（由线程池调用）。 */
    public void execute(String taskId) {
        MaskTask task = maskTaskMapper.selectById(taskId);
        if (task == null) {
            return;
        }
        DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
        if (ds == null) {
            fail(task, "数据源不存在", 0L);
            return;
        }

        String mode = normalizeMode(task.getMaskMode());
        int batchSize = resolveBatchSize(task);
        String backupMode = resolveBackupMode(task);
        int configuredParallelism = MODE_TARGET.equals(mode) ? resolveParallelism() : 1;
        long startedAt = System.currentTimeMillis();
        log.info("脱敏任务 [{}] 开始执行：模式={}，批大小={}，备份策略={}，并发={}",
                taskId, mode, batchSize, backupMode, configuredParallelism);

        try {
            List<MaskFieldRule> fieldRules = parseFieldRules(task.getFieldRules());
            Map<String, MaskRule> ruleMap = loadRules(fieldRules);
            List<MaskFieldRule> rules = new ArrayList<>();
            for (MaskFieldRule fr : fieldRules) {
                if (fr.getRuleId() != null && ruleMap.containsKey(fr.getRuleId()) && fr.getColumn() != null) {
                    rules.add(fr);
                }
            }
            if (rules.isEmpty()) {
                throw new IllegalStateException("没有可执行的脱敏规则：请检查字段规则是否有效");
            }

            String plainPwd = aesEncryptor.decrypt(ds.getPassword());
            if (MODE_TARGET.equals(mode)) {
                captureBaseline(task, ds);
            }
            Map<String, Object> result = new LinkedHashMap<>();
            List<Map<String, Object>> samples;
            long processed;
            int parallelism = 1;
            int partitions = 1;

            if (MODE_INPLACE.equals(mode)) {
                InplaceOutcome out = runInplace(task, ds, plainPwd, rules, ruleMap, batchSize, backupMode);
                processed = out.processedRows;
                samples = out.samples;
                result.put("target", out.target);
                if (out.backup != null) {
                    result.put("backup", out.backup);
                }
                result.put("resumed", out.resumed);
            } else {
                TargetOutcome out = runTarget(task, ds, plainPwd, rules, ruleMap, batchSize);
                processed = out.processedRows;
                samples = out.samples;
                result.put("target", out.target);
                parallelism = out.parallelism;
                partitions = out.partitions;
                result.put("indexMode", resolveIndexMode());
                result.put("droppedIndexes", out.droppedIndexes);
                result.put("indexRebuildMs", out.indexRebuildMs);
            }

            long elapsed = System.currentTimeMillis() - startedAt;
            result.put("mode", mode);
            result.put("totalRows", processed);
            result.put("maskedColumns", rules.size());
            result.put("batchSize", batchSize);
            result.put("backupMode", BACKUP_NONE.equals(backupMode) ? null : backupMode);
            result.put("parallelism", parallelism);
            result.put("partitions", partitions);
            result.put("rowsPerSec", elapsed > 0 ? Math.round(processed * 1000.0 / elapsed) : 0);
            result.put("elapsedMs", elapsed);
            result.put("samples", samples);

            maskTaskMapper.update(null, new LambdaUpdateWrapper<MaskTask>()
                    .eq(MaskTask::getId, task.getId())
                    .set(MaskTask::getStatus, "success")
                    .set(MaskTask::getProgress, 100)
                    .set(MaskTask::getProcessedRows, processed)
                    .set(MaskTask::getFinishedAt, now())
                    .set(MaskTask::getElapsedMs, elapsed)
                    .set(MaskTask::getResult, writeJson(result))
                    .set(MaskTask::getError, null));
            log.info("脱敏任务 [{}] 完成（{}）：{} 行，耗时 {} ms", taskId, mode, processed, elapsed);
        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - startedAt;
            log.error("脱敏任务 [{}] 执行失败（已耗时 {} ms）：{}", taskId, elapsed, e.getMessage(), e);
            fail(task, e.getMessage(), elapsed);
        }
    }

    /**
     * 记录 target 全量开始前的 binlog 位点，作为 Canal 实时同步的基线。
     * 使用独立的复制账号执行 SHOW MASTER STATUS，不依赖数据源业务账号。
     */
    private void captureBaseline(MaskTask task, DsDatasource ds) {
        if (ds.getHost() == null || ds.getPort() == null) {
            log.warn("记录基线位点失败 task={}：数据源缺少 host/port", task.getId());
            return;
        }
        if (baselineProps.getUsername() == null || baselineProps.getUsername().isBlank()) {
            log.warn("记录基线位点失败 task={}：未配置 datamask.cdc.baseline.username", task.getId());
            return;
        }
        String url = "jdbc:mysql://" + ds.getHost() + ":" + ds.getPort()
                + "/?useUnicode=true&characterEncoding=utf8&useSSL=false"
                + "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true";
        try (Connection conn = DriverManager.getConnection(url,
                baselineProps.getUsername(), baselineProps.getPassword());
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SHOW MASTER STATUS")) {
            if (rs.next()) {
                task.setBinlogFile(rs.getString(1));
                task.setBinlogPos(rs.getLong(2));
                maskTaskMapper.updateById(task);
                log.info("[METRICS] type=baseline task={} binlog={}:{}",
                        task.getId(), task.getBinlogFile(), task.getBinlogPos());
            }
        } catch (Exception e) {
            log.warn("记录全量基线位点失败 task={}：{}", task.getId(), e.getMessage());
        }
    }

    // =====================================================================
    // 原地脱敏：主键分页 + 批量事务 + 游标续跑
    // =====================================================================

    private InplaceOutcome runInplace(MaskTask task, DsDatasource ds, String plainPwd,
                                      List<MaskFieldRule> rules, Map<String, MaskRule> ruleMap,
                                      int batchSize, String backupMode) throws SQLException {
        String taskId = task.getId();
        String sourceTable = quote(task.getSourceTable());
        long methodStart = System.currentTimeMillis();
        timingStart(taskId, "runInplace");
        try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
            long t0 = System.currentTimeMillis();
            ensureProgressTable(conn);
            timingEnd(taskId, "ensureProgressTable", t0);

            t0 = System.currentTimeMillis();
            List<String> pkCols = primaryKeyColumns(conn, task.getSourceTable());
            if (pkCols.isEmpty()) {
                throw new SQLException("原地脱敏需要源表有主键：" + task.getSourceTable()
                        + "（没有主键无法安全分页并定位回写行）");
            }
            int[] pkTypes = pkColumnTypes(conn, task.getSourceTable(), pkCols);
            List<String> tableCols = tableColumns(conn, task.getSourceTable());
            List<String> maskCols = maskableColumns(rules, tableCols, pkCols);
            if (maskCols.isEmpty()) {
                throw new SQLException("没有可脱敏的列：规则列不存在或均为主键");
            }
            timingEnd(taskId, "读取表结构/主键/可脱敏列", t0);

            t0 = System.currentTimeMillis();
            Progress progress = loadProgress(conn, taskId);
            boolean resume = progress != null;
            long estimate = resume ? progress.totalRows : estimateRows(conn, task.getSourceTable());
            timingEnd(taskId, "读取断点/估算行数", t0);

            String backupName = resolveBackupName(task);
            String backupTable = BACKUP_NONE.equals(backupMode) ? null : quote(backupName);

            // 先取样（脱敏前的真实值），供详情页展示；大表每条规则只取一行
            t0 = System.currentTimeMillis();
            List<Map<String, Object>> samples = collectSamples(conn, sourceTable, rules, ruleMap);
            timingEnd(taskId, "采样 collectSamples", t0);

            if (resume) {
                updateTaskProgress(taskId, progress.processedRows, estimate, percent(progress.processedRows, estimate));
                log.info("脱敏任务 [{}] 从断点继续：已处理 {} 行", taskId, progress.processedRows);
            } else {
                t0 = System.currentTimeMillis();
                clearProgress(conn, taskId);
                updateTaskProgress(taskId, 0L, estimate, 0);
                if (backupTable != null) {
                    prepareBackupTable(conn, sourceTable, backupTable, backupMode, pkCols, maskCols);
                }
                timingEnd(taskId, "准备游标/备份表", t0);
            }

            Map<String, MaskRule> colRule = toColRule(rules, ruleMap);
            Object[] cursor = (resume && progress.cursorJson != null) ? parseCursor(progress.cursorJson, pkTypes) : null;
            long processed = resume ? progress.processedRows : 0L;

            TimingStats stats = new TimingStats();
            int batchNo = 0;
            int lastPct = -1;
            long lastLogAt = System.currentTimeMillis();
            while (!Thread.currentThread().isInterrupted()) {
                long readStart = System.currentTimeMillis();
                Batch batch = readBatch(conn, sourceTable, pkCols, pkTypes, cursor, batchSize);
                long readMs = System.currentTimeMillis() - readStart;
                if (batch.rows.isEmpty()) {
                    break;
                }
                long processedAfter = processed + batch.rows.size();
                BatchTiming bt = executeInPlaceBatch(conn, taskId, sourceTable, backupTable, backupMode,
                        batch, colRule, pkCols, pkTypes, processedAfter, estimate, batchNo + 1);

                stats.readMs += readMs;
                stats.backupMs += bt.backupMs;
                stats.updateMs += bt.updateMs;
                stats.cursorMs += bt.cursorMs;
                stats.commitMs += bt.commitMs;
                stats.dataMs += bt.totalMs;
                stats.batches++;
                stats.rows += batch.rows.size();
                if (timing()) {
                    log.info("[计时] 批次 {} task={} 行数={} 读取={}ms 备份={}ms 更新={}ms 游标={}ms 提交={}ms 合计={}ms",
                            batchNo + 1, taskId, batch.rows.size(), readMs,
                            bt.backupMs, bt.updateMs, bt.cursorMs, bt.commitMs, readMs + bt.totalMs);
                }

                cursor = batch.lastPk;
                processed = processedAfter;
                batchNo++;

                int pct = percent(processed, estimate);
                if (pct != lastPct || batchNo % 10 == 0) {
                    updateTaskProgress(taskId, processed, estimate, pct);
                    lastPct = pct;
                }
                long nowMs = System.currentTimeMillis();
                if (nowMs - lastLogAt >= 5000) {
                    log.info("脱敏任务 [{}] 进度：{} 行（估算 {}，{}%），批次 {}",
                            taskId, processed, estimate, pct, batchNo);
                    lastLogAt = nowMs;
                }
                throttle();
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("任务被中断（进度已保存，可重试续跑）");
            }

            // 全部完成：清理游标表，下一次从头开始
            t0 = System.currentTimeMillis();
            clearProgress(conn, taskId);
            timingEnd(taskId, "clearProgress", t0);

            if (timing()) {
                stats.print(taskId, MODE_INPLACE);
            }

            InplaceOutcome out = new InplaceOutcome();
            out.processedRows = processed;
            out.samples = samples;
            out.target = qualifiedName(conn, task.getSourceTable());
            out.backup = backupTable == null ? null : qualifiedName(conn, backupName);
            out.resumed = resume;
            return out;
        } finally {
            timingEnd(taskId, "runInplace", methodStart);
        }
    }

    /** 执行一批原地更新：备份原值 + 批量 UPDATE + 更新游标，全部在同一事务内，可重试。 */
    private BatchTiming executeInPlaceBatch(Connection conn, String taskId, String sourceTable, String backupTable,
                                            String backupMode, Batch batch, Map<String, MaskRule> colRule,
                                            List<String> pkCols, int[] pkTypes, long processedAfter, long estimate,
                                            int batchNo) throws SQLException {
        long methodStart = System.currentTimeMillis();
        int[] pkIdx = indexesOf(batch.columns, pkCols);
        Set<String> pkLower = lowerSet(pkCols);

        List<String> maskCols = new ArrayList<>();
        List<Integer> maskIdx = new ArrayList<>();
        List<MaskRule> maskRules = new ArrayList<>();
        for (Map.Entry<String, MaskRule> e : colRule.entrySet()) {
            if (pkLower.contains(e.getKey().toLowerCase())) {
                continue; // 主键不参与脱敏，避免破坏引用
            }
            int idx = indexOfIgnoreCase(batch.columns, e.getKey());
            if (idx < 0) {
                continue;
            }
            maskCols.add(batch.columns.get(idx));
            maskIdx.add(idx);
            maskRules.add(e.getValue());
        }
        if (maskCols.isEmpty()) {
            throw new SQLException("没有可脱敏的列：规则列不存在或均为主键");
        }

        List<Object[]> masked = new ArrayList<>(batch.rows.size());
        for (Object[] row : batch.rows) {
            Object[] mv = new Object[maskIdx.size()];
            for (int j = 0; j < maskIdx.size(); j++) {
                Object v = row[maskIdx.get(j)];
                mv[j] = (v == null) ? null : mask(maskRules.get(j), v);
            }
            masked.add(mv);
        }

        String cursorJson = serializeCursor(batch.lastPk);
        int attempt = 0;
        while (true) {
            long backupMs = 0;
            long updateMs = 0;
            long cursorMs = 0;
            long commitMs = 0;
            try {
                conn.setAutoCommit(false);
                long t = System.currentTimeMillis();
                if (backupTable != null) {
                    insertBackup(conn, backupTable, backupMode, batch, pkIdx, maskIdx);
                }
                backupMs = System.currentTimeMillis() - t;

                t = System.currentTimeMillis();
                updateSource(conn, sourceTable, pkCols, pkIdx, maskCols, batch.rows, masked);
                updateMs = System.currentTimeMillis() - t;

                t = System.currentTimeMillis();
                upsertProgress(conn, taskId, cursorJson, processedAfter, estimate);
                cursorMs = System.currentTimeMillis() - t;

                t = System.currentTimeMillis();
                conn.commit();
                commitMs = System.currentTimeMillis() - t;

                BatchTiming bt = new BatchTiming();
                bt.backupMs = backupMs;
                bt.updateMs = updateMs;
                bt.cursorMs = cursorMs;
                bt.commitMs = commitMs;
                bt.totalMs = System.currentTimeMillis() - methodStart;
                return bt;
            } catch (SQLException e) {
                rollbackQuietly(conn);
                if (isRetryable(e) && attempt < props.getMaxRetries()) {
                    attempt++;
                    log.warn("批次 {} task={} 处理失败（errorCode={}），第 {} 次重试：{}",
                            batchNo, taskId, e.getErrorCode(), attempt, e.getMessage());
                    sleepQuietly(props.getRetryBackoffMs() * attempt);
                    continue;
                }
                throw e;
            } finally {
                restoreAutoCommit(conn);
            }
        }
    }

    private void updateSource(Connection conn, String sourceTable, List<String> pkCols, int[] pkIdx,
                              List<String> maskCols, List<Object[]> rows, List<Object[]> masked) throws SQLException {
        StringBuilder sql = new StringBuilder("UPDATE ").append(sourceTable).append(" SET ");
        for (int j = 0; j < maskCols.size(); j++) {
            if (j > 0) {
                sql.append(", ");
            }
            sql.append(quote(maskCols.get(j))).append(" = ?");
        }
        sql.append(" WHERE ");
        for (int k = 0; k < pkCols.size(); k++) {
            if (k > 0) {
                sql.append(" AND ");
            }
            sql.append(quote(pkCols.get(k))).append(" = ?");
        }
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int r = 0; r < rows.size(); r++) {
                int i = 1;
                Object[] mv = masked.get(r);
                for (Object v : mv) {
                    ps.setObject(i++, v);
                }
                Object[] row = rows.get(r);
                for (int k = 0; k < pkIdx.length; k++) {
                    ps.setObject(i++, row[pkIdx[k]]);
                }
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /** 备份本批原值：full=整行；light=主键+脱敏列。 */
    private void insertBackup(Connection conn, String backupTable, String backupMode, Batch batch,
                              int[] pkIdx, List<Integer> maskIdx) throws SQLException {
        if (BACKUP_FULL.equals(backupMode)) {
            StringBuilder sql = new StringBuilder("INSERT INTO ").append(backupTable).append(" VALUES (");
            for (int i = 0; i < batch.columns.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
            }
            sql.append(")");
            try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                for (Object[] row : batch.rows) {
                    for (int i = 0; i < row.length; i++) {
                        ps.setObject(i + 1, row[i]);
                    }
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        } else {
            List<Integer> cols = new ArrayList<>();
            for (int idx : pkIdx) {
                if (!cols.contains(idx)) {
                    cols.add(idx);
                }
            }
            for (int idx : maskIdx) {
                if (!cols.contains(idx)) {
                    cols.add(idx);
                }
            }
            StringBuilder sql = new StringBuilder("INSERT INTO ").append(backupTable).append(" (");
            StringBuilder ph = new StringBuilder(") VALUES (");
            for (int i = 0; i < cols.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                    ph.append(", ");
                }
                sql.append(quote(batch.columns.get(cols.get(i))));
                ph.append("?");
            }
            sql.append(ph).append(")");
            try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                for (Object[] row : batch.rows) {
                    for (int i = 0; i < cols.size(); i++) {
                        ps.setObject(i + 1, row[cols.get(i)]);
                    }
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    // =====================================================================
    // 复制式脱敏：流式读取 + 批量写入目标表
    // =====================================================================

    /** target 模式入口：并发 > 1 时走分区并行，否则保持原单线程逻辑。 */
    private TargetOutcome runTarget(MaskTask task, DsDatasource ds, String plainPwd,
                                    List<MaskFieldRule> rules, Map<String, MaskRule> ruleMap,
                                    int batchSize) throws SQLException {
        int parallelism = resolveParallelism();
        if (parallelism > 1) {
            return runTargetParallel(task, ds, plainPwd, rules, ruleMap, batchSize, parallelism);
        }
        return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
    }

    private TargetOutcome runTargetDirect(MaskTask task, DsDatasource ds, String plainPwd,
                                          List<MaskFieldRule> rules, Map<String, MaskRule> ruleMap,
                                          int batchSize) throws SQLException {
        String taskId = task.getId();
        String sourceTable = quote(task.getSourceTable());
        String targetTable = fullTableName(task.getTargetDb(), task.getTargetTable());
        long processed = 0L;
        List<Map<String, Object>> samples;
        long methodStart = System.currentTimeMillis();
        timingStart(taskId, "runTarget");
        TargetIndexPlan indexPlan = TargetIndexPlan.empty();
        long indexRebuildMs = 0L;

        // 读连接只用于流式查询，写连接用于目标表，避免 MySQL 流式结果集被同连接其它语句打断
        try (Connection readConn = connectionFactory.connect(ds, plainPwd);
             Connection writeConn = connectionFactory.connect(ds, plainPwd)) {
            long t0 = System.currentTimeMillis();
            guardTargetNotSource(readConn, task);
            long estimate = estimateRows(readConn, task.getSourceTable());
            ensureTargetDatabase(writeConn, task.getTargetDb());
            indexPlan = ensureTargetTable(writeConn, targetTable, sourceTable, taskId);
            updateTaskProgress(taskId, 0L, estimate, 0);
            timingEnd(taskId, "准备目标表", t0);

            t0 = System.currentTimeMillis();
            samples = collectSamples(readConn, sourceTable, rules, ruleMap);
            timingEnd(taskId, "采样 collectSamples", t0);
            Map<String, MaskRule> colRule = toColRule(rules, ruleMap);

            long totalInsertMs = 0L;
            long totalCommitMs = 0L;
            long totalBatchMs = 0L;
            int batchNo = 0;

            writeConn.setAutoCommit(false);
            try (PreparedStatement select = readConn.prepareStatement(
                    "SELECT * FROM " + sourceTable, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                select.setFetchSize(Integer.MIN_VALUE); // MySQL 流式读取
                try (ResultSet rs = select.executeQuery()) {
                    ResultSetMetaData md = rs.getMetaData();
                    int colCount = md.getColumnCount();
                    List<String> cols = new ArrayList<>(colCount);
                    for (int i = 1; i <= colCount; i++) {
                        cols.add(md.getColumnLabel(i));
                    }
                    List<Integer> maskIdx = new ArrayList<>();
                    List<MaskRule> maskRules = new ArrayList<>();
                    for (Map.Entry<String, MaskRule> e : colRule.entrySet()) {
                        int idx = indexOfIgnoreCase(cols, e.getKey());
                        if (idx >= 0) {
                            maskIdx.add(idx);
                            maskRules.add(e.getValue());
                        }
                    }
                    String insertSql = buildInsertSql(targetTable, cols);
                    try (PreparedStatement insert = writeConn.prepareStatement(insertSql)) {
                        int batch = 0;
                        int lastPct = -1;
                        long batchStart = System.currentTimeMillis();
                        while (rs.next()) {
                            Object[] row = new Object[colCount];
                            for (int i = 0; i < colCount; i++) {
                                row[i] = rs.getObject(i + 1);
                            }
                            for (int m = 0; m < maskIdx.size(); m++) {
                                int idx = maskIdx.get(m);
                                if (row[idx] != null) {
                                    row[idx] = mask(maskRules.get(m), row[idx]);
                                }
                            }
                            for (int i = 0; i < colCount; i++) {
                                insert.setObject(i + 1, row[i]);
                            }
                            insert.addBatch();
                            processed++;
                            if (++batch >= batchSize) {
                                long ti = System.currentTimeMillis();
                                insert.executeBatch();
                                long insertMs = System.currentTimeMillis() - ti;
                                ti = System.currentTimeMillis();
                                writeConn.commit();
                                long commitMs = System.currentTimeMillis() - ti;
                                long batchMs = System.currentTimeMillis() - batchStart;
                                totalInsertMs += insertMs;
                                totalCommitMs += commitMs;
                                totalBatchMs += batchMs;
                                batchNo++;
                                if (timing()) {
                                    log.info("[计时] target 批次 {} task={} 行数={} 插入={}ms 提交={}ms 合计={}ms",
                                            batchNo, taskId, batch, insertMs, commitMs, batchMs);
                                }
                                batch = 0;
                                batchStart = System.currentTimeMillis();
                                int pct = percent(processed, estimate);
                                if (pct != lastPct || batchNo % 10 == 0) {
                                    updateTaskProgress(taskId, processed, estimate, pct);
                                    lastPct = pct;
                                }
                                throttle();
                            }
                        }
                        if (batch > 0) {
                            long ti = System.currentTimeMillis();
                            insert.executeBatch();
                            long insertMs = System.currentTimeMillis() - ti;
                            ti = System.currentTimeMillis();
                            writeConn.commit();
                            long commitMs = System.currentTimeMillis() - ti;
                            long batchMs = System.currentTimeMillis() - batchStart;
                            totalInsertMs += insertMs;
                            totalCommitMs += commitMs;
                            totalBatchMs += batchMs;
                            batchNo++;
                            if (timing()) {
                                log.info("[计时] target 批次 {} task={} 行数={} 插入={}ms 提交={}ms 合计={}ms",
                                        batchNo, taskId, batch, insertMs, commitMs, batchMs);
                            }
                        }
                    }
                    if (timing()) {
                        log.info("[计时汇总] target task={} 批次={} 行={} 插入={}ms 提交={}ms 合计={}ms",
                                taskId, batchNo, processed, totalInsertMs, totalCommitMs, totalBatchMs);
                    }
                    long elapsedMs = System.currentTimeMillis() - methodStart;
                    long readMaskMs = Math.max(0L, totalBatchMs - totalInsertMs - totalCommitMs);
                    long rowsPerSec = elapsedMs > 0 ? Math.round(processed * 1000.0 / elapsedMs) : 0;
                    log.info("[METRICS] type=target_summary task={} mode=target parallelism=1 partitions=1 "
                                    + "batch_size={} rows={} elapsed_ms={} rows_per_sec={} "
                                    + "read_mask_ms={} insert_ms={} commit_ms={} batches={}",
                            taskId, batchSize, processed, elapsedMs, rowsPerSec,
                            readMaskMs, totalInsertMs, totalCommitMs, batchNo);
                }
            } catch (SQLException e) {
                rollbackQuietly(writeConn);
                throw e;
            } finally {
                restoreAutoCommit(writeConn);
            }
            indexRebuildMs = rebuildTargetIndexes(writeConn, targetTable, indexPlan.addClauses, taskId);
        } finally {
            timingEnd(taskId, "runTarget", methodStart);
        }

        TargetOutcome out = new TargetOutcome();
        out.processedRows = processed;
        out.samples = samples;
        out.target = targetTable;
        out.droppedIndexes = indexPlan.dropped;
        out.indexRebuildMs = indexRebuildMs;
        return out;
    }

    // =====================================================================
    // target 并行脱敏：按单列整型主键分区，每 worker 独立连接 + keyset 分页
    // =====================================================================

    /** 读取配置并封顶；不依赖本机 CPU 核数，避免本机 16 核而数据库只有 2 核时开太多。 */
    private int resolveParallelism() {
        return Math.max(1, configService.getInt(ConfigService.KEY_PARALLELISM, props.getTargetParallelism()));
    }

    private String resolveIndexMode() {
        return normalizeIndexMode(configService.getString(
                ConfigService.KEY_INDEX_MODE, props.getTargetIndexMode()));
    }

    private TargetOutcome runTargetParallel(MaskTask task, DsDatasource ds, String plainPwd,
                                            List<MaskFieldRule> rules, Map<String, MaskRule> ruleMap,
                                            int batchSize, int parallelism) throws SQLException {
        String taskId = task.getId();
        String sourceTable = quote(task.getSourceTable());
        String targetTable = fullTableName(task.getTargetDb(), task.getTargetTable());
        long methodStart = System.currentTimeMillis();

        List<Map<String, Object>> samples;
        long estimate;
        String pkCol;
        long min;
        long max;
        int partitions;
        long[] bounds;
        TargetIndexPlan indexPlan;
        Map<String, MaskRule> colRule = toColRule(rules, ruleMap);

        try (Connection setup = connectionFactory.connect(ds, plainPwd)) {
            // 只有单列整型主键才能安全地按范围切分；其余情况回退单线程。
            List<String> pkCols = primaryKeyColumns(setup, task.getSourceTable());
            if (pkCols.size() != 1) {
                log.info("脱敏任务 [{}] 主键不是单列，回退单线程 target 模式", taskId);
                return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
            }
            int[] pkTypes = pkColumnTypes(setup, task.getSourceTable(), pkCols);
            if (pkTypes.length != 1 || !isIntegralType(pkTypes[0])) {
                log.info("脱敏任务 [{}] 主键不是整型，回退单线程 target 模式", taskId);
                return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
            }
            pkCol = pkCols.get(0);
            long[] mm = minMax(setup, sourceTable, pkCol);
            if (mm == null || mm[1] <= mm[0]) {
                log.info("脱敏任务 [{}] 主键范围为空或单值，回退单线程 target 模式", taskId);
                return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
            }
            min = mm[0];
            max = mm[1];
            long span;
            try {
                span = Math.subtractExact(max, min);
            } catch (ArithmeticException e) {
                log.info("脱敏任务 [{}] 主键范围过大，回退单线程 target 模式", taskId);
                return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
            }
            partitions = (int) Math.max(1, Math.min(parallelism, span));
            if (partitions < 2) {
                return runTargetDirect(task, ds, plainPwd, rules, ruleMap, batchSize);
            }

            guardTargetNotSource(setup, task);
            estimate = estimateRows(setup, task.getSourceTable());
            ensureTargetDatabase(setup, task.getTargetDb());
            indexPlan = ensureTargetTable(setup, targetTable, sourceTable, taskId);
            updateTaskProgress(taskId, 0L, estimate, 0);
            samples = collectSamples(setup, sourceTable, rules, ruleMap);

            bounds = new long[partitions - 1];
            long step = span / partitions;
            for (int i = 1; i < partitions; i++) {
                bounds[i - 1] = min + step * i;
            }
        }

        timingStart(taskId, "runTargetParallel");
        String shortId = taskId.length() > 8 ? taskId.substring(0, 8) : taskId;
        AtomicLong processed = new AtomicLong(0L);
        AtomicLong aggReadMs = new AtomicLong(0L);
        AtomicLong aggMaskMs = new AtomicLong(0L);
        AtomicLong aggInsertMs = new AtomicLong(0L);
        AtomicLong aggCommitMs = new AtomicLong(0L);
        AtomicInteger aggBatches = new AtomicInteger(0);
        AtomicReference<Throwable> error = new AtomicReference<>();
        AtomicBoolean stop = new AtomicBoolean(false);
        AtomicBoolean done = new AtomicBoolean(false);

        Thread reporter = new Thread(() -> {
            while (!done.get()) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                updateTaskProgress(taskId, processed.get(), estimate,
                        percent(processed.get(), estimate));
            }
        }, "mask-progress-" + shortId);
        reporter.setDaemon(true);
        reporter.start();

        ExecutorService pool = Executors.newFixedThreadPool(partitions, r -> {
            Thread t = new Thread(r, "mask-target-" + shortId);
            t.setDaemon(true);
            return t;
        });
        int finalPartitions = partitions;
        long finalMin = min;
        long finalMax = max;
        long[] finalBounds = bounds;
        try {
            List<Future<?>> futures = new ArrayList<>(finalPartitions);
            for (int i = 0; i < finalPartitions; i++) {
                long lo = i == 0 ? finalMin : finalBounds[i - 1];
                long hi = i == finalPartitions - 1 ? finalMax : finalBounds[i];
                boolean lowerInclusive = i == 0;
                int workerNo = i + 1;
                futures.add(pool.submit(() -> runTargetPartition(task, ds, plainPwd, sourceTable,
                        targetTable, pkCol, lowerInclusive, lo, hi, batchSize, colRule,
                        processed, aggReadMs, aggMaskMs, aggInsertMs, aggCommitMs, aggBatches,
                        error, stop, workerNo)));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    error.compareAndSet(null, e);
                    stop.set(true);
                    break;
                } catch (ExecutionException e) {
                    error.compareAndSet(null, e.getCause() == null ? e : e.getCause());
                    stop.set(true);
                }
            }
        } finally {
            done.set(true);
            reporter.interrupt();
            pool.shutdownNow();
        }

        Throwable failure = error.get();
        if (failure != null) {
            if (failure instanceof SQLException se) {
                throw se;
            }
            throw new SQLException("并行脱敏失败：" + failure.getMessage(), failure);
        }

        long processedRows = processed.get();
        long elapsedMs = System.currentTimeMillis() - methodStart;
        long rowsPerSec = elapsedMs > 0 ? Math.round(processedRows * 1000.0 / elapsedMs) : 0;
        updateTaskProgress(taskId, processedRows, estimate, percent(processedRows, estimate));
        if (timing()) {
            log.info("[计时汇总] target task={} parallelism={} partitions={} 行={} 合计={}ms",
                    taskId, parallelism, finalPartitions, processedRows, elapsedMs);
        }
        log.info("[METRICS] type=target_summary task={} mode=target parallelism={} partitions={} "
                        + "batch_size={} rows={} elapsed_ms={} rows_per_sec={} "
                        + "read_ms={} mask_ms={} insert_ms={} commit_ms={} batches={}",
                taskId, parallelism, finalPartitions, batchSize, processedRows, elapsedMs, rowsPerSec,
                aggReadMs.get(), aggMaskMs.get(), aggInsertMs.get(), aggCommitMs.get(), aggBatches.get());

        long indexRebuildMs = 0L;
        if (indexPlan != null && !indexPlan.addClauses.isEmpty()) {
            try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
                indexRebuildMs = rebuildTargetIndexes(conn, targetTable, indexPlan.addClauses, taskId);
            }
        }

        TargetOutcome out = new TargetOutcome();
        out.processedRows = processedRows;
        out.samples = samples;
        out.target = targetTable;
        out.parallelism = finalPartitions;
        out.partitions = finalPartitions;
        out.droppedIndexes = indexPlan == null ? 0 : indexPlan.dropped;
        out.indexRebuildMs = indexRebuildMs;
        timingEnd(taskId, "runTargetParallel", methodStart);
        return out;
    }

    /** 单个分区 worker：独立连接，范围内 keyset 分页读取 → 脱敏 → 批量 INSERT。 */
    private void runTargetPartition(MaskTask task, DsDatasource ds, String plainPwd,
                                    String sourceTable, String targetTable, String pkCol,
                                    boolean lowerInclusive, long lower, long upper, int batchSize,
                                    Map<String, MaskRule> colRule, AtomicLong processed,
                                    AtomicLong aggReadMs, AtomicLong aggMaskMs,
                                    AtomicLong aggInsertMs, AtomicLong aggCommitMs, AtomicInteger aggBatches,
                                    AtomicReference<Throwable> error, AtomicBoolean stop, int workerNo) {
        long totalReadMs = 0L;
        long totalMaskMs = 0L;
        long totalInsertMs = 0L;
        long totalCommitMs = 0L;
        long totalBatchMs = 0L;
        int batches = 0;
        long rows = 0L;
        try {
            try (Connection conn = connectionFactory.connect(ds, plainPwd)) {
                conn.setAutoCommit(true);
                boolean first = true;
                long lastPk = lower;
                while (!stop.get()) {
                    long t0 = System.currentTimeMillis();
                    Batch batch = readTargetBatch(conn, sourceTable, pkCol,
                            first ? lowerInclusive : false, first ? lower : lastPk, upper, batchSize);
                    long readMs = System.currentTimeMillis() - t0;
                    if (batch.rows.isEmpty()) {
                        break;
                    }
                    totalReadMs += readMs;

                    long tm = System.currentTimeMillis();
                    List<Object[]> masked = maskRows(batch, colRule);
                    long maskMs = System.currentTimeMillis() - tm;
                    totalMaskMs += maskMs;

                    long[] ic = insertTargetBatch(conn, targetTable, batch.columns, masked);
                    totalInsertMs += ic[0];
                    totalCommitMs += ic[1];
                    totalBatchMs += System.currentTimeMillis() - t0;
                    batches++;
                    rows += batch.rows.size();
                    processed.addAndGet(batch.rows.size());
                    lastPk = ((Number) batch.lastPk[0]).longValue();
                    first = false;

                    if (timing()) {
                        log.info("[计时] target worker={} 批次={} 行={} 读取={}ms 脱敏={}ms 插入={}ms 提交={}ms 合计={}ms",
                                workerNo, batches, batch.rows.size(), readMs, maskMs, ic[0], ic[1],
                                System.currentTimeMillis() - t0);
                    }
                    throttle();
                }
            }
            aggReadMs.addAndGet(totalReadMs);
            aggMaskMs.addAndGet(totalMaskMs);
            aggInsertMs.addAndGet(totalInsertMs);
            aggCommitMs.addAndGet(totalCommitMs);
            aggBatches.addAndGet(batches);
            log.info("[METRICS] type=target_worker task={} worker={} range_lo={} range_hi={} "
                            + "rows={} batches={} read_ms={} mask_ms={} insert_ms={} commit_ms={} total_ms={}",
                    task.getId(), workerNo, lower, upper, rows, batches,
                    totalReadMs, totalMaskMs, totalInsertMs, totalCommitMs, totalBatchMs);
            if (timing()) {
                log.info("[计时汇总] target worker={} 批次={} 行={} 插入={}ms 提交={}ms 数据合计={}ms",
                        workerNo, batches, rows, totalInsertMs, totalCommitMs, totalBatchMs);
            }
        } catch (Throwable e) {
            log.warn("[METRICS] type=target_worker_error task={} worker={} range_lo={} range_hi={} "
                            + "rows={} batches={} error={}",
                    task.getId(), workerNo, lower, upper, rows, batches, e.getMessage());
            error.compareAndSet(null, e);
            stop.set(true);
        }
    }

    /** 在 (lower, upper] 范围内按主键 keyset 分页读取一批。 */
    private Batch readTargetBatch(Connection conn, String sourceTable, String pkCol,
                                  boolean lowerInclusive, long lower, long upper, int limit) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT * FROM ").append(sourceTable)
                .append(" WHERE ").append(quote(pkCol))
                .append(lowerInclusive ? " >= ?" : " > ?")
                .append(" AND ").append(quote(pkCol)).append(" <= ?")
                .append(" ORDER BY ").append(quote(pkCol))
                .append(" LIMIT ?");
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            ps.setLong(1, lower);
            ps.setLong(2, upper);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int colCount = md.getColumnCount();
                List<String> columns = new ArrayList<>(colCount);
                for (int i = 1; i <= colCount; i++) {
                    columns.add(md.getColumnLabel(i));
                }
                int[] pkIdx = indexesOf(columns, List.of(pkCol));
                List<Object[]> rows = new ArrayList<>();
                Object[] lastPk = null;
                while (rs.next()) {
                    Object[] row = new Object[colCount];
                    for (int i = 0; i < colCount; i++) {
                        row[i] = rs.getObject(i + 1);
                    }
                    rows.add(row);
                    lastPk = new Object[]{row[pkIdx[0]]};
                }
                return new Batch(columns, rows, lastPk);
            }
        }
    }

    /** 复制一份行并脱敏，保证重试时不会对已脱敏的值再次脱敏。 */
    private List<Object[]> maskRows(Batch batch, Map<String, MaskRule> colRule) {
        List<Integer> idx = new ArrayList<>();
        List<MaskRule> rules = new ArrayList<>();
        for (Map.Entry<String, MaskRule> e : colRule.entrySet()) {
            int i = indexOfIgnoreCase(batch.columns, e.getKey());
            if (i >= 0) {
                idx.add(i);
                rules.add(e.getValue());
            }
        }
        List<Object[]> out = new ArrayList<>(batch.rows.size());
        for (Object[] row : batch.rows) {
            Object[] copy = row.clone();
            for (int m = 0; m < idx.size(); m++) {
                int i = idx.get(m);
                if (copy[i] != null) {
                    copy[i] = mask(rules.get(m), copy[i]);
                }
            }
            out.add(copy);
        }
        return out;
    }

    /** 批量写入目标表，返回 [executeBatch 耗时, commit 耗时]。 */
    private long[] insertTargetBatch(Connection conn, String targetTable, List<String> columns,
                                     List<Object[]> rows) throws SQLException {
        String sql = buildInsertSql(targetTable, columns);
        int attempt = 0;
        while (true) {
            try {
                conn.setAutoCommit(false);
                long t = System.currentTimeMillis();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    for (Object[] row : rows) {
                        for (int i = 0; i < row.length; i++) {
                            ps.setObject(i + 1, row[i]);
                        }
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                long insertMs = System.currentTimeMillis() - t;
                t = System.currentTimeMillis();
                conn.commit();
                long commitMs = System.currentTimeMillis() - t;
                conn.setAutoCommit(true);
                return new long[]{insertMs, commitMs};
            } catch (SQLException e) {
                rollbackQuietly(conn);
                restoreAutoCommit(conn);
                if (isRetryable(e) && attempt < props.getMaxRetries()) {
                    attempt++;
                    log.warn("target worker 批次失败（errorCode={}），第 {} 次重试：{}",
                            e.getErrorCode(), attempt, e.getMessage());
                    sleepQuietly(props.getRetryBackoffMs() * attempt);
                    continue;
                }
                throw e;
            }
        }
    }

    private long[] minMax(Connection conn, String sourceTable, String pkCol) throws SQLException {
        String sql = "SELECT MIN(" + quote(pkCol) + "), MAX(" + quote(pkCol) + ") FROM " + sourceTable;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                return null;
            }
            long min = rs.getLong(1);
            boolean minNull = rs.wasNull();
            long max = rs.getLong(2);
            boolean maxNull = rs.wasNull();
            if (minNull || maxNull) {
                return null;
            }
            return new long[]{min, max};
        }
    }

    private boolean isIntegralType(int sqlType) {
        return sqlType == Types.TINYINT
                || sqlType == Types.SMALLINT
                || sqlType == Types.INTEGER
                || sqlType == Types.BIGINT;
    }

    // =====================================================================
    // 分页读取 / 游标
    // =====================================================================

    private Batch readBatch(Connection conn, String sourceTable, List<String> pkCols, int[] pkTypes,
                            Object[] cursor, int limit) throws SQLException {
        boolean hasCursor = cursor != null && cursor.length == pkCols.size();
        StringBuilder sql = new StringBuilder("SELECT * FROM ").append(sourceTable);
        if (hasCursor) {
            if (pkCols.size() == 1) {
                sql.append(" WHERE ").append(quote(pkCols.get(0))).append(" > ?");
            } else {
                sql.append(" WHERE (");
                for (int i = 0; i < pkCols.size(); i++) {
                    if (i > 0) {
                        sql.append(", ");
                    }
                    sql.append(quote(pkCols.get(i)));
                }
                sql.append(") > (");
                for (int i = 0; i < pkCols.size(); i++) {
                    if (i > 0) {
                        sql.append(", ");
                    }
                    sql.append("?");
                }
                sql.append(")");
            }
        }
        sql.append(" ORDER BY ");
        for (int i = 0; i < pkCols.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(quote(pkCols.get(i)));
        }
        sql.append(" LIMIT ?");

        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            int idx = 1;
            if (hasCursor) {
                for (int i = 0; i < pkCols.size(); i++) {
                    ps.setObject(idx++, cursor[i], pkTypes[i]);
                }
            }
            ps.setInt(idx, limit);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int colCount = md.getColumnCount();
                List<String> columns = new ArrayList<>(colCount);
                for (int i = 1; i <= colCount; i++) {
                    columns.add(md.getColumnLabel(i));
                }
                int[] pkIdx = indexesOf(columns, pkCols);
                List<Object[]> rows = new ArrayList<>();
                Object[] lastPk = null;
                while (rs.next()) {
                    Object[] row = new Object[colCount];
                    for (int i = 0; i < colCount; i++) {
                        row[i] = rs.getObject(i + 1);
                    }
                    rows.add(row);
                    lastPk = new Object[pkCols.size()];
                    for (int i = 0; i < pkCols.size(); i++) {
                        lastPk[i] = row[pkIdx[i]];
                    }
                }
                return new Batch(columns, rows, lastPk);
            }
        }
    }

    private String serializeCursor(Object[] pk) {
        List<String> list = new ArrayList<>(pk.length);
        for (Object v : pk) {
            list.add(v == null ? null : String.valueOf(v));
        }
        try {
            return MAPPER.writeValueAsString(list);
        } catch (Exception e) {
            throw new IllegalStateException("序列化游标失败：" + e.getMessage(), e);
        }
    }

    private Object[] parseCursor(String json, int[] types) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            List<String> list = MAPPER.readValue(json, new TypeReference<List<String>>() {
            });
            Object[] out = new Object[list.size()];
            for (int i = 0; i < list.size(); i++) {
                out[i] = convertCursor(list.get(i), types[Math.min(i, types.length - 1)]);
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("解析游标失败：" + e.getMessage(), e);
        }
    }

    /** 把游标字符串转换为与主键列匹配的 Java 类型，保证 WHERE pk > ? 能走索引。 */
    private Object convertCursor(String s, int sqlType) {
        if (s == null) {
            return null;
        }
        try {
            switch (sqlType) {
                case Types.TINYINT:
                case Types.SMALLINT:
                case Types.INTEGER:
                    return Integer.valueOf(s);
                case Types.BIGINT:
                    return Long.valueOf(s);
                case Types.DECIMAL:
                case Types.NUMERIC:
                    return new BigDecimal(s);
                case Types.DATE:
                    return java.sql.Date.valueOf(s);
                case Types.TIME:
                    return java.sql.Time.valueOf(s);
                case Types.TIMESTAMP:
                    return java.sql.Timestamp.valueOf(s);
                case Types.BOOLEAN:
                case Types.BIT:
                    return Boolean.valueOf(s);
                default:
                    return s;
            }
        } catch (RuntimeException e) {
            return s;
        }
    }

    private int[] pkColumnTypes(Connection conn, String table, List<String> pkCols) throws SQLException {
        Map<String, Integer> types = new HashMap<>();
        DatabaseMetaData md = conn.getMetaData();
        try (ResultSet rs = md.getColumns(conn.getCatalog(), null, table, "%")) {
            while (rs.next()) {
                types.put(rs.getString("COLUMN_NAME").toLowerCase(), rs.getInt("DATA_TYPE"));
            }
        }
        int[] out = new int[pkCols.size()];
        for (int i = 0; i < pkCols.size(); i++) {
            Integer t = types.get(pkCols.get(i).toLowerCase());
            out[i] = (t == null) ? Types.VARCHAR : t;
        }
        return out;
    }

    // =====================================================================
    // 游标表 __mask_progress（源库，和数据更新同事务）
    // =====================================================================

    private void ensureProgressTable(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + quote(PROGRESS_TABLE) + " ("
                    + "task_id VARCHAR(64) NOT NULL,"
                    + "cursor_pk TEXT NULL,"
                    + "processed_rows BIGINT NOT NULL DEFAULT 0,"
                    + "total_rows BIGINT NOT NULL DEFAULT 0,"
                    + "updated_at DATETIME NOT NULL,"
                    + "PRIMARY KEY (task_id)"
                    + ") ENGINE=InnoDB");
        }
    }

    private Progress loadProgress(Connection conn, String taskId) throws SQLException {
        String sql = "SELECT cursor_pk, processed_rows, total_rows FROM " + quote(PROGRESS_TABLE)
                + " WHERE task_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, taskId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Progress p = new Progress();
                p.cursorJson = rs.getString(1);
                p.processedRows = rs.getLong(2);
                p.totalRows = rs.getLong(3);
                return p;
            }
        }
    }

    private void clearProgress(Connection conn, String taskId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + quote(PROGRESS_TABLE) + " WHERE task_id = ?")) {
            ps.setString(1, taskId);
            ps.executeUpdate();
        }
    }

    private void upsertProgress(Connection conn, String taskId, String cursorJson, long processed, long total)
            throws SQLException {
        String sql = "INSERT INTO " + quote(PROGRESS_TABLE)
                + " (task_id, cursor_pk, processed_rows, total_rows, updated_at) VALUES (?, ?, ?, ?, NOW())"
                + " ON DUPLICATE KEY UPDATE cursor_pk=VALUES(cursor_pk), processed_rows=VALUES(processed_rows),"
                + " total_rows=VALUES(total_rows), updated_at=NOW()";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, taskId);
            ps.setString(2, cursorJson);
            ps.setLong(3, processed);
            ps.setLong(4, total);
            ps.executeUpdate();
        }
    }

    // =====================================================================
    // 备份表
    // =====================================================================

    private void prepareBackupTable(Connection conn, String sourceTable, String backupTable, String backupMode,
                                    List<String> pkCols, List<String> maskCols) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DROP TABLE IF EXISTS " + backupTable);
            if (BACKUP_FULL.equals(backupMode)) {
                st.executeUpdate("CREATE TABLE " + backupTable + " LIKE " + sourceTable);
            } else {
                List<String> cols = new ArrayList<>(pkCols);
                for (String c : maskCols) {
                    if (!containsIgnoreCase(cols, c)) {
                        cols.add(c);
                    }
                }
                StringBuilder sel = new StringBuilder();
                for (int i = 0; i < cols.size(); i++) {
                    if (i > 0) {
                        sel.append(", ");
                    }
                    sel.append(quote(cols.get(i)));
                }
                st.executeUpdate("CREATE TABLE " + backupTable + " AS SELECT " + sel
                        + " FROM " + sourceTable + " WHERE 1=0");
                StringBuilder key = new StringBuilder();
                for (int i = 0; i < pkCols.size(); i++) {
                    if (i > 0) {
                        key.append(", ");
                    }
                    key.append(quote(pkCols.get(i)));
                }
                st.executeUpdate("ALTER TABLE " + backupTable + " ADD UNIQUE KEY uq_mask_bak_pk (" + key + ")");
            }
        }
    }

    // =====================================================================
    // 元数据 / 规则辅助
    // =====================================================================

    private List<String> primaryKeyColumns(Connection conn, String table) throws SQLException {
        TreeMap<Integer, String> ordered = new TreeMap<>();
        DatabaseMetaData md = conn.getMetaData();
        try (ResultSet rs = md.getPrimaryKeys(conn.getCatalog(), null, table)) {
            while (rs.next()) {
                ordered.put(rs.getInt("KEY_SEQ"), rs.getString("COLUMN_NAME"));
            }
        }
        return new ArrayList<>(ordered.values());
    }

    private List<String> tableColumns(Connection conn, String table) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + quote(table) + " WHERE 1=0");
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData md = rs.getMetaData();
            List<String> cols = new ArrayList<>(md.getColumnCount());
            for (int i = 1; i <= md.getColumnCount(); i++) {
                cols.add(md.getColumnLabel(i));
            }
            return cols;
        }
    }

    private List<String> maskableColumns(List<MaskFieldRule> rules, List<String> tableCols, List<String> pkCols) {
        Set<String> pk = lowerSet(pkCols);
        Set<String> out = new LinkedHashSet<>();
        for (MaskFieldRule fr : rules) {
            if (fr.getColumn() == null || pk.contains(fr.getColumn().toLowerCase())) {
                continue;
            }
            int idx = indexOfIgnoreCase(tableCols, fr.getColumn());
            if (idx >= 0) {
                out.add(tableCols.get(idx));
            }
        }
        return new ArrayList<>(out);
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

    private Map<String, MaskRule> toColRule(List<MaskFieldRule> rules, Map<String, MaskRule> ruleMap) {
        Map<String, MaskRule> map = new LinkedHashMap<>();
        for (MaskFieldRule fr : rules) {
            MaskRule rule = ruleMap.get(fr.getRuleId());
            if (rule != null && fr.getColumn() != null) {
                map.putIfAbsent(fr.getColumn(), rule);
            }
        }
        return map;
    }

    private int[] indexesOf(List<String> cols, List<String> wanted) {
        int[] idx = new int[wanted.size()];
        for (int i = 0; i < wanted.size(); i++) {
            idx[i] = indexOfIgnoreCase(cols, wanted.get(i));
            if (idx[i] < 0) {
                throw new IllegalStateException("找不到主键列：" + wanted.get(i));
            }
        }
        return idx;
    }

    private int indexOfIgnoreCase(List<String> cols, String name) {
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    private boolean containsIgnoreCase(List<String> cols, String name) {
        return indexOfIgnoreCase(cols, name) >= 0;
    }

    private Set<String> lowerSet(List<String> cols) {
        Set<String> set = new HashSet<>();
        for (String c : cols) {
            set.add(c.toLowerCase());
        }
        return set;
    }

    private long estimateRows(Connection conn, String table) {
        String sql = "SELECT TABLE_ROWS FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long v = rs.getLong(1);
                    if (!rs.wasNull()) {
                        return v;
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("估算表 {} 行数失败：{}", table, e.getMessage());
        }
        return 0;
    }

    // =====================================================================
    // 结果 / 采样 / 算法
    // =====================================================================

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

    // =====================================================================
    // 通用工具
    // =====================================================================

    private String normalizeMode(String mode) {
        return MODE_INPLACE.equalsIgnoreCase(mode) ? MODE_INPLACE : MODE_TARGET;
    }

    private int resolveBatchSize(MaskTask task) {
        Integer v = task.getBatchSize();
        return (v != null && v > 0) ? v
                : Math.max(1, configService.getInt(ConfigService.KEY_BATCH_SIZE, props.getBatchSize()));
    }

    private String resolveBackupMode(MaskTask task) {
        String v = task.getBackupMode();
        if (v == null || v.isBlank()) {
            v = props.getBackupMode();
        }
        if (BACKUP_FULL.equalsIgnoreCase(v) || BACKUP_LIGHT.equalsIgnoreCase(v) || BACKUP_NONE.equalsIgnoreCase(v)) {
            return v.toLowerCase();
        }
        return BACKUP_LIGHT;
    }

    private String resolveBackupName(MaskTask task) {
        String name = "__mask_bak_" + task.getSourceTable().replace("`", "");
        return name.length() > 64 ? name.substring(0, 64) : name;
    }

    private int percent(long processed, long total) {
        if (total <= 0) {
            return 0;
        }
        long pct = processed * 100 / total;
        return (int) Math.min(99, pct);
    }

    private void updateTaskProgress(String taskId, long processed, long estimate, int pct) {
        try {
            maskTaskMapper.update(null, new LambdaUpdateWrapper<MaskTask>()
                    .eq(MaskTask::getId, taskId)
                    .set(MaskTask::getProcessedRows, processed)
                    .set(MaskTask::getProgress, pct));
        } catch (Exception e) {
            log.warn("更新任务进度失败 taskId={}: {}", taskId, e.getMessage());
        }
    }

    private boolean isRetryable(SQLException e) {
        int code = e.getErrorCode();
        String state = e.getSQLState();
        return code == 1213 || code == 1205 || "40001".equals(state) || "41000".equals(state);
    }

    private void throttle() {
        if (props.getThrottleMs() > 0) {
            sleepQuietly(props.getThrottleMs());
        }
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (SQLException e) {
            log.warn("回滚失败：{}", e.getMessage());
        }
    }

    private void restoreAutoCommit(Connection conn) {
        try {
            conn.setAutoCommit(true);
        } catch (SQLException e) {
            log.warn("恢复自动提交失败：{}", e.getMessage());
        }
    }

    private void guardTargetNotSource(Connection conn, MaskTask task) throws SQLException {
        String srcDb = conn.getCatalog();
        if (srcDb == null || srcDb.isEmpty()) {
            return;
        }
        String tgtDb = (task.getTargetDb() == null || task.getTargetDb().isEmpty())
                ? srcDb : task.getTargetDb();
        if (tgtDb.equalsIgnoreCase(srcDb) && task.getTargetTable().equalsIgnoreCase(task.getSourceTable())) {
            throw new SQLException("目标表与源表相同（" + srcDb + "." + task.getTargetTable()
                    + "）：复制模式下目标表不能与源表同名，如需回写源表请使用「原地脱敏」模式");
        }
    }

    private void ensureTargetDatabase(Connection conn, String targetDb) throws SQLException {
        if (targetDb == null || targetDb.isEmpty()) {
            return;
        }
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE DATABASE IF NOT EXISTS " + quote(targetDb));
        }
    }

    private TargetIndexPlan ensureTargetTable(Connection conn, String targetTable, String sourceTable,
                                              String taskId) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DROP TABLE IF EXISTS " + targetTable);
            st.executeUpdate("CREATE TABLE " + targetTable + " LIKE " + sourceTable);
        }
        String mode = resolveIndexMode();
        if (INDEX_KEEP.equals(mode)) {
            log.info("[METRICS] type=index_plan task={} mode=keep dropped=0 rebuild=0", taskId);
            return TargetIndexPlan.empty();
        }

        List<IndexDef> indexes;
        try {
            indexes = readRebuildableIndexes(conn, sourceTable);
        } catch (SQLException e) {
            log.warn("[METRICS] type=index_plan task={} mode={} error=read_index_failed message={}",
                    taskId, mode, e.getMessage());
            return TargetIndexPlan.empty();
        }
        if (indexes.isEmpty()) {
            log.info("[METRICS] type=index_plan task={} mode={} dropped=0 rebuild=0 note=no_secondary_btree_indexes",
                    taskId, mode);
            return TargetIndexPlan.empty();
        }

        List<String> addClauses = new ArrayList<>();
        try (Statement st = conn.createStatement()) {
            for (IndexDef idx : indexes) {
                st.executeUpdate("ALTER TABLE " + targetTable + " DROP INDEX " + quote(idx.name));
                addClauses.add("ADD " + idx.addClause());
            }
        }
        boolean rebuild = INDEX_REBUILD.equals(mode);
        log.info("[METRICS] type=index_plan task={} mode={} dropped={} rebuild={}",
                taskId, mode, indexes.size(), rebuild ? addClauses.size() : 0);
        return new TargetIndexPlan(rebuild ? addClauses : new ArrayList<>(), indexes.size());
    }

    /**
     * 读取源表上可安全重建的二级索引：普通 BTREE / UNIQUE。
     * FULLTEXT / SPATIAL / HASH / 函数索引会跳过（保留在目标表上，不参与优化）。
     */
    private List<IndexDef> readRebuildableIndexes(Connection conn, String table) throws SQLException {
        Map<String, IndexDef> defs = new LinkedHashMap<>();
        Map<String, List<IndexPart>> parts = new LinkedHashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SHOW INDEX FROM " + table)) {
            while (rs.next()) {
                String name = rs.getString("Key_name");
                if (name == null || "PRIMARY".equalsIgnoreCase(name)) {
                    continue;
                }
                String type = rs.getString("Index_type");
                if (!"BTREE".equalsIgnoreCase(type)) {
                    continue;
                }
                String column = rs.getString("Column_name");
                if (column == null || column.isEmpty()) {
                    continue;
                }
                IndexPart p = new IndexPart();
                p.seq = rs.getInt("Seq_in_index");
                p.column = column;
                String sub = rs.getString("Sub_part");
                p.subPart = (sub == null || sub.isEmpty()) ? null : Integer.valueOf(sub);
                p.desc = "D".equalsIgnoreCase(rs.getString("Collation"));
                parts.computeIfAbsent(name, k -> new ArrayList<>()).add(p);
                defs.putIfAbsent(name, new IndexDef(name, rs.getInt("Non_unique") == 0));
            }
        }
        List<IndexDef> result = new ArrayList<>();
        for (Map.Entry<String, List<IndexPart>> e : parts.entrySet()) {
            IndexDef def = defs.get(e.getKey());
            if (def == null) {
                continue;
            }
            List<IndexPart> ps = e.getValue();
            ps.sort(Comparator.comparingInt(p -> p.seq));
            def.parts = ps;
            result.add(def);
        }
        return result;
    }

    private long rebuildTargetIndexes(Connection conn, String targetTable, List<String> addClauses,
                                      String taskId) throws SQLException {
        if (addClauses == null || addClauses.isEmpty()) {
            return 0L;
        }
        long t = System.currentTimeMillis();
        // 合并成一条 ALTER TABLE，多索引共享一次表扫描，避免每个索引各扫一遍
        String sql = "ALTER TABLE " + targetTable + " " + String.join(", ", addClauses);
        try (Statement st = conn.createStatement()) {
            st.executeUpdate(sql);
        }
        long elapsed = System.currentTimeMillis() - t;
        log.info("[METRICS] type=index_rebuild task={} indexes={} elapsed_ms={}",
                taskId, addClauses.size(), elapsed);
        return elapsed;
    }

    private String normalizeIndexMode(String mode) {
        if (mode == null) {
            return INDEX_KEEP;
        }
        String m = mode.trim().toLowerCase();
        if (INDEX_DROP.equals(m) || INDEX_REBUILD.equals(m)) {
            return m;
        }
        return INDEX_KEEP;
    }

    private static String quoteStatic(String identifier) {
        return "`" + identifier.replace("`", "") + "`";
    }

    private static final class TargetIndexPlan {
        final List<String> addClauses;
        final int dropped;

        TargetIndexPlan(List<String> addClauses, int dropped) {
            this.addClauses = addClauses;
            this.dropped = dropped;
        }

        static TargetIndexPlan empty() {
            return new TargetIndexPlan(new ArrayList<>(), 0);
        }
    }

    private static final class IndexDef {
        final String name;
        final boolean unique;
        List<IndexPart> parts = new ArrayList<>();

        IndexDef(String name, boolean unique) {
            this.name = name;
            this.unique = unique;
        }

        String addClause() {
            StringBuilder sb = new StringBuilder();
            if (unique) {
                sb.append("UNIQUE ");
            }
            sb.append("INDEX ").append(quoteStatic(name)).append(" (");
            for (int i = 0; i < parts.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                IndexPart p = parts.get(i);
                sb.append(quoteStatic(p.column));
                if (p.subPart != null) {
                    sb.append("(").append(p.subPart).append(")");
                }
                if (p.desc) {
                    sb.append(" DESC");
                }
            }
            return sb.append(")").toString();
        }
    }

    private static final class IndexPart {
        int seq;
        String column;
        Integer subPart;
        boolean desc;
    }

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

    private void fail(MaskTask task, String msg, long elapsedMs) {
        try {
            maskTaskMapper.update(null, new LambdaUpdateWrapper<MaskTask>()
                    .eq(MaskTask::getId, task.getId())
                    .set(MaskTask::getStatus, "failed")
                    .set(MaskTask::getError, msg)
                    .set(MaskTask::getFinishedAt, now())
                    .set(MaskTask::getElapsedMs, elapsedMs));
        } catch (Exception e) {
            log.error("更新失败状态异常 taskId={}: {}", task.getId(), e.getMessage());
        }
    }

    private String qualifiedName(Connection conn, String table) throws SQLException {
        String db = conn.getCatalog();
        return (db == null || db.isEmpty()) ? quote(table) : quote(db) + "." + quote(table);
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

    // =====================================================================
    // 耗时调试（timing-log 开启时输出）
    // =====================================================================

    private boolean timing() {
        return props.isTimingLog();
    }

    private void timingStart(String taskId, String name) {
        if (timing()) {
            log.info("[计时] task={} {} 开始", taskId, name);
        }
    }

    private void timingEnd(String taskId, String name, long startMs) {
        if (timing()) {
            log.info("[计时] task={} {} 结束，用时 {} ms", taskId, name, System.currentTimeMillis() - startMs);
        }
    }

    private static final class TimingStats {
        long readMs;
        long backupMs;
        long updateMs;
        long cursorMs;
        long commitMs;
        long dataMs;
        int batches;
        long rows;

        void print(String taskId, String mode) {
            log.info("[计时汇总] task={} mode={} 批次={} 行={} 读取={}ms 备份={}ms 更新={}ms 游标={}ms 提交={}ms 数据合计={}ms",
                    taskId, mode, batches, rows, readMs, backupMs, updateMs, cursorMs, commitMs, dataMs + readMs);
        }
    }

    private static final class BatchTiming {
        long backupMs;
        long updateMs;
        long cursorMs;
        long commitMs;
        long totalMs;
    }

    // =====================================================================
    // 内部数据结构
    // =====================================================================

    private static final class Batch {
        final List<String> columns;
        final List<Object[]> rows;
        final Object[] lastPk;

        Batch(List<String> columns, List<Object[]> rows, Object[] lastPk) {
            this.columns = columns;
            this.rows = rows;
            this.lastPk = lastPk;
        }
    }

    private static final class Progress {
        String cursorJson;
        long processedRows;
        long totalRows;
    }

    private static final class InplaceOutcome {
        long processedRows;
        List<Map<String, Object>> samples;
        String target;
        String backup;
        boolean resumed;
    }

    private static final class TargetOutcome {
        long processedRows;
        List<Map<String, Object>> samples;
        String target;
        int parallelism = 1;
        int partitions = 1;
        int droppedIndexes;
        long indexRebuildMs;
    }
}
