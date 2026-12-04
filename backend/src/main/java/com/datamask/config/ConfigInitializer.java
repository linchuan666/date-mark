package com.datamask.config;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时确保 sys_config 表、默认性能配置与性能配置菜单存在。
 * 兼容已经初始化过的数据库。
 */
@Slf4j
@Component
public class ConfigInitializer implements CommandLineRunner {

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        try {
            jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS sys_config ("
                    + "config_key VARCHAR(128) NOT NULL COMMENT '配置键',"
                    + "config_value VARCHAR(512) DEFAULT NULL COMMENT '配置值',"
                    + "description VARCHAR(255) DEFAULT NULL COMMENT '说明',"
                    + "update_by VARCHAR(64) DEFAULT NULL COMMENT '更新人',"
                    + "update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',"
                    + "PRIMARY KEY (config_key)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统配置'");

            jdbcTemplate.update("INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES (?, ?, ?)",
                    "mask.target-parallelism", "6", "target 模式默认 worker 数");
            jdbcTemplate.update("INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES (?, ?, ?)",
                    "mask.batch-size", "5000", "target 模式默认 batch size");
            jdbcTemplate.update("INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES (?, ?, ?)",
                    "mask.target-index-mode", "rebuild", "target 模式索引策略 keep/drop/rebuild");

            ensureMenu();
        } catch (Exception e) {
            log.warn("初始化性能配置失败（不影响启动）：{}", e.getMessage());
        }
    }

    private void ensureMenu() {
        try {
            jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                            + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                            + "VALUES (602, 6, '性能配置', 'C', 'system:config:view', '/settings', 'SettingsView', '0', '0', '0')");
            jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                            + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                            + "VALUES (6021, 602, '配置查询', 'F', 'system:config:view', NULL, NULL, '0', '0', '0')");
            jdbcTemplate.update("INSERT IGNORE INTO sys_menu "
                            + "(menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) "
                            + "VALUES (6022, 602, '配置修改', 'F', 'system:config:edit', NULL, NULL, '0', '0', '0')");
            jdbcTemplate.update("INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES "
                    + "(1, 602), (1, 6021), (1, 6022)");
        } catch (Exception e) {
            log.warn("初始化性能配置菜单失败（请确认 sys_menu / sys_role_menu 已存在）：{}", e.getMessage());
        }
    }
}