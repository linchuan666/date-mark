package com.datamask.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.util.AesEncryptor;
import com.datamask.config.BinlogProperties;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.SyncTask;
import com.datamask.mapper.DsDatasourceMapper;
import com.datamask.mapper.SyncTaskMapper;
import com.github.shyiko.mysql.binlog.BinaryLogClient;
import com.github.shyiko.mysql.binlog.event.DeleteRowsEventData;
import com.github.shyiko.mysql.binlog.event.Event;
import com.github.shyiko.mysql.binlog.event.EventData;
import com.github.shyiko.mysql.binlog.event.EventHeaderV4;
import com.github.shyiko.mysql.binlog.event.EventType;
import com.github.shyiko.mysql.binlog.event.QueryEventData;
import com.github.shyiko.mysql.binlog.event.RotateEventData;
import com.github.shyiko.mysql.binlog.event.TableMapEventData;
import com.github.shyiko.mysql.binlog.event.UpdateRowsEventData;
import com.github.shyiko.mysql.binlog.event.WriteRowsEventData;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 嵌入式 binlog 客户端：每个源数据源一个连接，按 schema.table 分发到运行中的 sync_task。
 * <p>不依赖 Canal Server / Kafka；使用复制账号直接读 MySQL binlog。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "datamask.cdc.provider", havingValue = "embedded", matchIfMissing = true)
public class BinlogClientManager implements CdcManager {

    private static final Pattern DDL_TABLE = Pattern.compile(
            "(?is)^\\s*(?:ALTER|CREATE|DROP|TRUNCATE)\\s+TABLE\\s+"
                    + "(?:IF\\s+(?:NOT\\s+)?EXISTS\\s+)?([`A-Za-z0-9_.]+)");
    private static final Pattern DDL_INDEX = Pattern.compile(
            "(?is)^\\s*(?:CREATE\\s+(?:UNIQUE\\s+)?INDEX[\\s\\S]*?\\s+ON|DROP\\s+INDEX[\\s\\S]*?\\s+ON)\\s+"
                    + "([`A-Za-z0-9_.]+)");
    private static final Pattern DDL_RENAME = Pattern.compile(
            "(?is)^\\s*RENAME\\s+TABLE\\s+([`A-Za-z0-9_.]+)");

    @Resource
    private BinlogProperties props;
    @Resource
    private SyncTaskMapper syncTaskMapper;
    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
    @Resource
    private SyncApplier syncApplier;
    @Resource
    private JdbcConnectionFactory connectionFactory;
    @Resource
    private AesEncryptor aesEncryptor;

    private final Map<String, ClientRunner> runners = new ConcurrentHashMap<>();

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        reload();
    }

    @PreDestroy
    public void shutdown() {
        for (ClientRunner runner : runners.values()) {
            runner.stop();
        }
        runners.clear();
    }

    @Override
    public synchronized void reload() {
        if (!props.isEnabled()) {
            log.info("binlog 实时同步未启用（datamask.binlog.enabled=false）");
            return;
        }
        List<SyncTask> tasks = syncTaskMapper.selectList(
                new LambdaQueryWrapper<SyncTask>().eq(SyncTask::getStatus, "running"));
        Map<String, List<SyncTask>> byDs = new LinkedHashMap<>();
        for (SyncTask task : tasks) {
            byDs.computeIfAbsent(task.getSourceId(), k -> new ArrayList<>()).add(task);
        }

        for (String dsId : new ArrayList<>(runners.keySet())) {
            if (!byDs.containsKey(dsId)) {
                ClientRunner runner = runners.remove(dsId);
                if (runner != null) {
                    runner.stop();
                    log.info("停止 binlog 连接 ds={}", dsId);
                }
            }
        }

        for (Map.Entry<String, List<SyncTask>> entry : byDs.entrySet()) {
            DsDatasource ds = dsDatasourceMapper.selectById(entry.getKey());
            if (ds == null || ds.getHost() == null || ds.getPort() == null) {
                log.warn("同步任务数据源不存在或缺少 host/port：{}", entry.getKey());
                continue;
            }
            ClientRunner runner = runners.get(entry.getKey());
            if (runner == null) {
                runner = new ClientRunner(ds);
                runners.put(entry.getKey(), runner);
                runner.start();
            }
            runner.updateTasks(entry.getValue());
        }
        log.info("当前 binlog 连接：{} 个，运行任务：{} 个", runners.size(), tasks.size());
    }

    private final class ClientRunner {

        private final DsDatasource ds;
        private final int serverId;
        private final Map<Long, TableRef> tableRefs = new ConcurrentHashMap<>();
        private final Map<String, List<String>> columnCache = new ConcurrentHashMap<>();
        private volatile Map<String, SyncTask> tasks = new LinkedHashMap<>();
        private volatile BinaryLogClient client;
        private volatile Thread thread;
        private volatile boolean running = false;
        private volatile String currentFile = "";
        private volatile long currentPos = 0;
        private volatile String startFile;
        private volatile long startPos;

        ClientRunner(DsDatasource ds) {
            this.ds = ds;
            this.serverId = props.getServerId() + Math.abs(ds.getId().hashCode() % 1000);
        }

        void updateTasks(List<SyncTask> list) {
            Map<String, SyncTask> map = new LinkedHashMap<>();
            String oldFile = startFile;
            long oldPos = startPos;
            String newFile = null;
            long newPos = 0;
            for (SyncTask task : list) {
                map.put(ds.getDbName() + "." + task.getSourceTable(), task);
                String file = task.getBaselineBinlogFile();
                Long pos = task.getBaselineBinlogPos();
                if (file != null && pos != null) {
                    if (newFile == null || file.compareTo(newFile) < 0
                            || (file.equals(newFile) && pos < newPos)) {
                        newFile = file;
                        newPos = pos;
                    }
                }
            }
            tasks = map;
            startFile = newFile;
            startPos = newPos;

            // 基线位点变化时断开当前连接，让 loop 从新位点重连
            boolean changed = oldFile == null ? newFile != null
                    : !oldFile.equals(newFile) || oldPos != newPos;
            if (changed && running) {
                BinaryLogClient c = client;
                if (c != null) {
                    try {
                        c.disconnect();
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        void start() {
            running = true;
            thread = new Thread(this::loop, "binlog-" + ds.getId());
            thread.setDaemon(true);
            thread.start();
        }

        void stop() {
            running = false;
            BinaryLogClient c = client;
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
            if (thread != null) {
                thread.interrupt();
            }
        }

        private void loop() {
            while (running) {
                try {
                    BinaryLogClient c = new BinaryLogClient(ds.getHost(), ds.getPort(),
                            props.getUsername(), props.getPassword());
                    c.setServerId(serverId);
                    c.setKeepAlive(true);
                    c.setKeepAliveInterval(10000);
                    if (startFile != null) {
                        c.setBinlogFilename(startFile);
                        c.setBinlogPosition(startPos);
                    }
                    c.registerEventListener(this::onEvent);
                    client = c;
                    log.info("binlog 连接 {}:{} serverId={} 起点={}:{}",
                            ds.getHost(), ds.getPort(), serverId,
                            startFile == null ? "latest" : startFile, startPos);
                    c.connect();
                } catch (Throwable e) {
                    if (!running) {
                        break;
                    }
                    log.error("binlog 连接/消费失败 ds={}：{}", ds.getId(), e.getMessage(), e);
                    sleep(props.getRetryBackoffMs());
                }
            }
        }

        private void onEvent(Event event) {
            try {
                EventHeaderV4 header = event.getHeader();
                EventType type = header.getEventType();
                EventData data = event.getData();

                if (type == EventType.ROTATE && data instanceof RotateEventData rotate) {
                    currentFile = rotate.getBinlogFilename();
                    currentPos = rotate.getBinlogPosition();
                    return;
                }
                if (type == EventType.TABLE_MAP && data instanceof TableMapEventData tableMap) {
                    tableRefs.put(tableMap.getTableId(), new TableRef(tableMap.getDatabase(), tableMap.getTable()));
                    return;
                }
                if (type == EventType.QUERY && data instanceof QueryEventData query) {
                    handleQuery(query.getDatabase(), query.getSql());
                    return;
                }
                if (type == EventType.EXT_WRITE_ROWS || type == EventType.WRITE_ROWS) {
                    handleInsert((WriteRowsEventData) data, header);
                    return;
                }
                if (type == EventType.EXT_UPDATE_ROWS || type == EventType.UPDATE_ROWS) {
                    handleUpdate((UpdateRowsEventData) data, header);
                    return;
                }
                if (type == EventType.EXT_DELETE_ROWS || type == EventType.DELETE_ROWS) {
                    handleDelete((DeleteRowsEventData) data, header);
                }
            } catch (Throwable e) {
                log.error("处理 binlog 事件失败 ds={}：{}", ds.getId(), e.getMessage(), e);
            }
        }

        private void handleInsert(WriteRowsEventData data, EventHeaderV4 header) {
            TableRef ref = tableRefs.get(data.getTableId());
            SyncTask task = taskOf(ref);
            if (task == null) {
                return;
            }
            List<String> cols = columns(ref);
            for (Serializable[] row : data.getRows()) {
                apply(task, "INSERT", Collections.emptyMap(), rowMap(cols, row), header);
            }
        }

        private void handleUpdate(UpdateRowsEventData data, EventHeaderV4 header) {
            TableRef ref = tableRefs.get(data.getTableId());
            SyncTask task = taskOf(ref);
            if (task == null) {
                return;
            }
            List<String> cols = columns(ref);
            for (Map.Entry<Serializable[], Serializable[]> row : data.getRows()) {
                apply(task, "UPDATE", rowMap(cols, row.getKey()), rowMap(cols, row.getValue()), header);
            }
        }

        private void handleDelete(DeleteRowsEventData data, EventHeaderV4 header) {
            TableRef ref = tableRefs.get(data.getTableId());
            SyncTask task = taskOf(ref);
            if (task == null) {
                return;
            }
            List<String> cols = columns(ref);
            for (Serializable[] row : data.getRows()) {
                apply(task, "DELETE", rowMap(cols, row), Collections.emptyMap(), header);
            }
        }

        private void apply(SyncTask task, String type, Map<String, Object> before,
                           Map<String, Object> after, EventHeaderV4 header) {
            SyncEvent event = new SyncEvent();
            event.setTaskId(task.getId());
            event.setEventType(type);
            event.setBefore(before);
            event.setAfter(after);
            event.setBinlogFile(currentFile);
            event.setBinlogPos(header.getNextPosition());
            event.setExecuteTime(header.getTimestamp());
            currentPos = header.getNextPosition();
            syncApplier.apply(Collections.singletonList(event));
        }

        private SyncTask taskOf(TableRef ref) {
            if (ref == null) {
                return null;
            }
            return tasks.get(ref.schema + "." + ref.table);
        }

        private Map<String, Object> rowMap(List<String> cols, Serializable[] row) {
            Map<String, Object> map = new LinkedHashMap<>();
            int n = Math.min(cols.size(), row.length);
            for (int i = 0; i < n; i++) {
                map.put(cols.get(i), row[i]);
            }
            return map;
        }

        private List<String> columns(TableRef ref) {
            if (ref == null) {
                return Collections.emptyList();
            }
            String key = ref.schema + "." + ref.table;
            return columnCache.computeIfAbsent(key, k -> loadColumns(ref));
        }

        private List<String> loadColumns(TableRef ref) {
            String pwd;
            try {
                pwd = aesEncryptor.decrypt(ds.getPassword());
            } catch (Exception e) {
                pwd = ds.getPassword();
            }
            TreeMap<Integer, String> ordered = new TreeMap<>();
            try (Connection conn = connectionFactory.connect(ds, pwd);
                 ResultSet rs = conn.getMetaData().getColumns(ref.schema, null, ref.table, "%")) {
                while (rs.next()) {
                    ordered.put(rs.getInt("ORDINAL_POSITION"), rs.getString("COLUMN_NAME"));
                }
            } catch (Exception e) {
                log.warn("读取表字段失败 {}.{}：{}", ref.schema, ref.table, e.getMessage());
            }
            return new ArrayList<>(ordered.values());
        }

        private void handleQuery(String database, String sql) {
            String table = ddlTable(sql);
            if (table == null) {
                return;
            }
            boolean paused = false;
            for (SyncTask task : tasks.values()) {
                if (table.equalsIgnoreCase(task.getSourceTable())) {
                    task.setStatus("paused");
                    task.setLastError("检测到 DDL，任务已暂停：" + sql);
                    syncTaskMapper.updateById(task);
                    paused = true;
                }
            }
            if (paused) {
                log.warn("检测到源表 DDL，暂停相关同步任务：{}", sql);
            } else {
                log.debug("忽略非源表 DDL：{}", sql);
            }
        }

        /** 只返回 DDL 实际作用的表名；目标表 DDL 不会误伤源表任务。 */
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
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class TableRef {
        final String schema;
        final String table;

        TableRef(String schema, String table) {
            this.schema = schema;
            this.table = table;
        }
    }
}