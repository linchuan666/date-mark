package com.datamask.config;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时确保实时同步表与菜单存在，兼容已初始化过的数据库。
 */
@Slf4j
@Component
public class SyncInitializer implements CommandLineRunner {

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        try {
            createTables();
            ensureColumns();
            ensureMenu();
        } catch (Exception e) {
            log.warn("初始化实时同步表/菜单失败（不影响启动）：{}", e.getMessage());
        }
    }

    private void createTables() {
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS sync_task ("
                + "id VARCHAR(64) NOT NULL COMMENT '主键',"
                + "tenant_id VARCHAR(64) DEFAULT 't1' COMMENT '租户',"
                + "name VARCHAR(128) NOT NULL COMMENT '任务名称',"
                + "source_id VARCHAR(64) NOT NULL COMMENT '数据源ID',"
                + "source_table VARCHAR(128) NOT NULL COMMENT '源表',"
                + "target_db VARCHAR(128) DEFAULT NULL COMMENT '目标库',"
                + "target_table VARCHAR(128) NOT NULL COMMENT '目标表',"
                + "mask_task_id VARCHAR(64) DEFAULT NULL COMMENT '基线脱敏任务ID',"
                + "baseline_binlog_file VARCHAR(255) DEFAULT NULL COMMENT '基线binlog文件',"
                + "baseline_binlog_pos BIGINT DEFAULT NULL COMMENT '基线binlog位置',"
                + "field_rules TEXT COMMENT '字段规则 JSON',"
                + "status VARCHAR(16) DEFAULT 'paused' COMMENT 'paused/running/failed',"
                + "binlog_file VARCHAR(255) DEFAULT NULL COMMENT 'binlog 文件',"
                + "binlog_pos BIGINT DEFAULT NULL COMMENT 'binlog 位置',"
                + "last_event_at VARCHAR(32) DEFAULT NULL COMMENT '最近事件时间',"
                + "last_error VARCHAR(512) DEFAULT NULL COMMENT '最近错误',"
                + "create_by VARCHAR(64), update_by VARCHAR(64),"
                + "create_date VARCHAR(32), update_date VARCHAR(32),"
                + "PRIMARY KEY (id), KEY idx_sync_tenant (tenant_id)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='实时同步任务'");

        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS sync_checkpoint ("
                + "task_id VARCHAR(64) NOT NULL COMMENT '同步任务ID',"
                + "binlog_file VARCHAR(255) DEFAULT NULL COMMENT 'binlog 文件',"
                + "binlog_pos BIGINT DEFAULT NULL COMMENT 'binlog 位置',"
                + "gtid_set TEXT COMMENT 'GTID',"
                + "update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',"
                + "PRIMARY KEY (task_id)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='同步位点'");
    }

    /** 兼容已经建好的 mask_task / sync_task 表。 */
    private void ensureColumns() {
        addColumnIfMissing("mask_task", "binlog_file", "VARCHAR(255) DEFAULT NULL");
        addColumnIfMissing("mask_task", "binlog_pos", "BIGINT DEFAULT NULL");
        addColumnIfMissing("sync_task", "mask_task_id", "VARCHAR(64) DEFAULT NULL");
        addColumnIfMissing("sync_task", "baseline_binlog_file", "VARCHAR(255) DEFAULT NULL");
        addColumnIfMissing("sync_task", "baseline_binlog_pos", "BIGINT DEFAULT NULL");
    }

    private void addColumnIfMissing(String table, String column, String ddl) {
        try {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.COLUMNS "
                            + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                    Integer.class, table, column);
            if (count == null || count == 0) {
                jdbcTemplate.execute("ALTER TABLE `" + table + "` ADD COLUMN `" + column + "` " + ddl);
            }
        } catch (Exception e) {
            log.warn("补充列 {}.{} 失败：{}", table, column, e.getMessage());
        }
    }

    private void ensureMenu() {
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (501, 5, '实时同步', 'C', 'sync:task:list', '/sync-tasks', 'SyncTasksView', '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (5011, 501, '同步任务查询', 'F', 'sync:task:list', NULL, NULL, '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (5012, 501, '同步任务新增', 'F', 'sync:task:add', NULL, NULL, '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (5013, 501, '同步任务修改', 'F', 'sync:task:edit', NULL, NULL, '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (5014, 501, '同步任务删除', 'F', 'sync:task:delete', NULL, NULL, '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                + "VALUES (5015, 501, '同步任务启停', 'F', 'sync:task:start', NULL, NULL, '0', '0', '0')");
        jdbcTemplate.update("INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES "
                + "(1, 501), (1, 5011), (1, 5012), (1, 5013), (1, 5014), (1, 5015)");
    }
}