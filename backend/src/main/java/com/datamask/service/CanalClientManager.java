package com.datamask.service;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.CanalEntry;
import com.alibaba.otter.canal.protocol.Message;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.config.CanalProperties;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.SyncTask;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.SyncTaskMapper;
import com.google.protobuf.InvalidProtocolBufferException;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Canal TCP 客户端：生产 CDC provider。
 * <p>通过 datamask.cdc.provider=canal 启用；embedded 客户端作为开发 fallback。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "datamask.cdc.provider", havingValue = "canal")
public class CanalClientManager implements CdcManager {

    private static final Pattern DDL_TABLE = Pattern.compile(
            "(?is)^\\s*(?:ALTER|CREATE|DROP|TRUNCATE)\\s+TABLE\\s+"
                    + "(?:IF\\s+(?:NOT\\s+)?EXISTS\\s+)?([`A-Za-z0-9_.]+)");
    private static final Pattern DDL_INDEX = Pattern.compile(
            "(?is)^\\s*(?:CREATE\\s+(?:UNIQUE\\s+)?INDEX[\\s\\S]*?\\s+ON|DROP\\s+INDEX[\\s\\S]*?\\s+ON)\\s+"
                    + "([`A-Za-z0-9_.]+)");
    private static final Pattern DDL_RENAME = Pattern.compile(
            "(?is)^\\s*RENAME\\s+TABLE\\s+([`A-Za-z0-9_.]+)");

    @Resource
    private CanalProperties props;
    @Resource
    private SyncTaskMapper syncTaskMapper;
    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
    @Resource
    private SyncApplier syncApplier;

    /** key = schema.table */
    private volatile Map<String, SyncTask> taskMap = new LinkedHashMap<>();
    private volatile CanalConnector connector;
    private volatile Thread worker;
    private volatile boolean running = false;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        reload();
    }

    @PreDestroy
    public void shutdown() {
        running = false;
        if (worker != null) {
            worker.interrupt();
        }
        disconnect();
    }

    @Override
    public synchronized void reload() {
        if (!props.isEnabled()) {
            log.info("Canal 未启用（datamask.canal.enabled=false），实时同步任务不会消费 binlog");
            return;
        }
        loadTasks();
        if (worker == null || !worker.isAlive()) {
            startWorker();
            return;
        }
        if (connector != null) {
            try {
                connector.subscribe(buildFilter());
                log.info("Canal 订阅已更新：{}", buildFilter());
            } catch (Exception e) {
                log.warn("更新 Canal 订阅失败，准备重连：{}", e.getMessage());
                disconnect();
            }
        }
    }

    private void loadTasks() {
        Map<String, SyncTask> map = new LinkedHashMap<>();
        try {
            List<SyncTask> tasks = syncTaskMapper.selectList(
                    new LambdaQueryWrapper<SyncTask>().eq(SyncTask::getStatus, "running"));
            for (SyncTask task : tasks) {
                DsDatasource ds = dsDatasourceMapper.selectById(task.getSourceId());
                if (ds == null || ds.getDbName() == null || ds.getDbName().isBlank()) {
                    log.warn("同步任务 [{}] 的数据源/库名不存在，跳过", task.getId());
                    continue;
                }
                map.put(ds.getDbName() + "." + task.getSourceTable(), task);
            }
        } catch (Exception e) {
            log.warn("加载同步任务失败：{}", e.getMessage());
        }
        taskMap = map;
        log.info("当前运行的实时同步任务：{} 个", map.size());
    }

    private void startWorker() {
        running = true;
        worker = new Thread(this::loop, "canal-sync");
        worker.setDaemon(true);
        worker.start();
        log.info("Canal 同步线程已启动");
    }

    private void loop() {
        while (running) {
            try {
                if (connector == null) {
                    connect();
                }
                Message message = connector.getWithoutAck(
                        props.getBatchSize(), props.getTimeoutMs(), TimeUnit.MILLISECONDS);
                if (message == null || message.getId() < 0) {
                    continue;
                }
                List<SyncEvent> events = parse(message);
                if (!events.isEmpty()) {
                    syncApplier.apply(events);
                }
                connector.ack(message.getId());
            } catch (Throwable e) {
                if (!running) {
                    break;
                }
                log.error("Canal 同步失败：{}", e.getMessage(), e);
                disconnect();
                loadTasks();
                sleep(props.getRetryBackoffMs());
            }
        }
    }

    private void connect() {
        connector = CanalConnectors.newSingleConnector(
                new InetSocketAddress(props.getHost(), props.getPort()),
                props.getDestination(), props.getUsername(), props.getPassword());
        connector.connect();
        connector.subscribe(buildFilter());
        log.info("Canal 已连接 {}:{} destination={} filter={}",
                props.getHost(), props.getPort(), props.getDestination(), buildFilter());
    }

    private void disconnect() {
        CanalConnector c = connector;
        connector = null;
        if (c != null) {
            try {
                c.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private List<SyncEvent> parse(Message message) {
        List<CanalEntry.Entry> entries = message.getEntries();
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        List<SyncEvent> events = new ArrayList<>();
        for (CanalEntry.Entry entry : entries) {
            if (entry.getEntryType() != CanalEntry.EntryType.ROWDATA) {
                continue;
            }
            CanalEntry.Header header = entry.getHeader();
            String key = header.getSchemaName() + "." + header.getTableName();
            SyncTask task = taskMap.get(key);
            if (task == null) {
                continue;
            }
            CanalEntry.RowChange rowChange;
            try {
                rowChange = CanalEntry.RowChange.parseFrom(entry.getStoreValue());
            } catch (InvalidProtocolBufferException e) {
                throw new IllegalStateException("解析 Canal RowChange 失败：" + e.getMessage(), e);
            }
            if (rowChange.getIsDdl()) {
                handleDdl(task, rowChange.getSql());
                continue;
            }
            CanalEntry.EventType eventType = rowChange.getEventType();
            if (eventType != CanalEntry.EventType.INSERT
                    && eventType != CanalEntry.EventType.UPDATE
                    && eventType != CanalEntry.EventType.DELETE) {
                continue;
            }
            for (CanalEntry.RowData rowData : rowChange.getRowDatasList()) {
                SyncEvent event = new SyncEvent();
                event.setTaskId(task.getId());
                event.setEventType(eventType.name());
                event.setBefore(columns(rowData.getBeforeColumnsList()));
                event.setAfter(columns(rowData.getAfterColumnsList()));
                event.setBinlogFile(header.getLogfileName());
                event.setBinlogPos(header.getLogfileOffset());
                event.setExecuteTime(header.getExecuteTime());
                events.add(event);
            }
        }
        return events;
    }

    private Map<String, Object> columns(List<CanalEntry.Column> cols) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (cols == null) {
            return map;
        }
        for (CanalEntry.Column c : cols) {
            map.put(c.getName(), c.getIsNull() ? null : c.getValue());
        }
        return map;
    }

    private void handleDdl(SyncTask task, String sql) {
        String table = ddlTable(sql);
        if (table == null || !table.equalsIgnoreCase(task.getSourceTable())) {
            log.debug("忽略非源表 DDL：{}", sql);
            return;
        }
        log.warn("检测到源表 DDL，暂停同步任务 [{}]：{}", task.getName(), sql);
        task.setStatus("paused");
        task.setLastError("检测到 DDL，任务已暂停，请确认目标表结构：" + (sql == null ? "" : sql));
        syncTaskMapper.updateById(task);
        loadTasks();
    }

    private String ddlTable(String sql) {
        if (sql == null) {
            return null;
        }
        Matcher m = DDL_TABLE.matcher(sql);
        if (m.find()) {
            return cleanTable(m.group(1));
        }
        m = DDL_INDEX.matcher(sql);
        if (m.find()) {
            return cleanTable(m.group(1));
        }
        m = DDL_RENAME.matcher(sql);
        if (m.find()) {
            return cleanTable(m.group(1));
        }
        return null;
    }

    private String cleanTable(String raw) {
        String s = raw.replace("`", "").replace("\"", "");
        int dot = s.lastIndexOf('.');
        return dot >= 0 ? s.substring(dot + 1) : s;
    }

    private String buildFilter() {
        Map<String, SyncTask> map = taskMap;
        if (map.isEmpty()) {
            return "__none__";
        }
        List<String> filters = new ArrayList<>();
        for (String key : map.keySet()) {
            int dot = key.indexOf('.');
            if (dot <= 0) {
                continue;
            }
            String schema = key.substring(0, dot);
            String table = key.substring(dot + 1);
            filters.add(escapeRegex(schema) + "\\." + escapeRegex(table));
        }
        return filters.isEmpty() ? "__none__" : String.join(",", filters);
    }

    private String escapeRegex(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (!Character.isLetterOrDigit(c) && c != '_') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}