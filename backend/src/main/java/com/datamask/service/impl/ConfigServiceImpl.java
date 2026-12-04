package com.datamask.service.impl;

import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.vo.resp.PerformanceConfigVO;
import com.datamask.dto.PerformanceConfigDTO;
import com.datamask.service.ConfigService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 基于 sys_config 表的配置服务。读取失败时回退到调用方提供的默认值。
 */
@Slf4j
@Service
public class ConfigServiceImpl implements ConfigService {

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public int getInt(String key, int defaultValue) {
        String v = getString(key, null);
        if (v == null || v.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Override
    public String getString(String key, String defaultValue) {
        try {
            List<String> list = jdbcTemplate.queryForList(
                    "SELECT config_value FROM sys_config WHERE config_key = ?", String.class, key);
            if (list.isEmpty() || list.get(0) == null || list.get(0).isBlank()) {
                return defaultValue;
            }
            return list.get(0).trim();
        } catch (Exception e) {
            log.debug("读取配置失败 key={}，使用默认值：{}", key, e.getMessage());
            return defaultValue;
        }
    }

    @Override
    public PerformanceConfigVO getPerformance() {
        PerformanceConfigVO vo = new PerformanceConfigVO();
        vo.setWorker(Math.max(1, getInt(KEY_PARALLELISM, 6)));
        vo.setBatchSize(Math.max(1, getInt(KEY_BATCH_SIZE, 5000)));
        vo.setIndexMode(normalizeIndexMode(getString(KEY_INDEX_MODE, "rebuild")));
        return vo;
    }

    @Override
    @Transactional
    public PerformanceConfigVO updatePerformance(PerformanceConfigDTO dto) {
        upsert(KEY_PARALLELISM, String.valueOf(Math.max(1, dto.getWorker())), "target 模式默认 worker 数");
        upsert(KEY_BATCH_SIZE, String.valueOf(Math.max(1, dto.getBatchSize())), "target 模式默认 batch size");
        upsert(KEY_INDEX_MODE, normalizeIndexMode(dto.getIndexMode()), "target 模式索引策略 keep/drop/rebuild");
        return getPerformance();
    }

    private void upsert(String key, String value, String description) {
        jdbcTemplate.update(
                "INSERT INTO sys_config (config_key, config_value, description, update_by, update_time) "
                        + "VALUES (?, ?, ?, ?, NOW()) "
                        + "ON DUPLICATE KEY UPDATE config_value=VALUES(config_value), "
                        + "description=VALUES(description), update_by=VALUES(update_by), update_time=NOW()",
                key, value, description, SecurityUtil.getUsername());
    }

    private String normalizeIndexMode(String mode) {
        if (mode == null) {
            return "rebuild";
        }
        String v = mode.trim().toLowerCase();
        if ("keep".equals(v) || "drop".equals(v) || "rebuild".equals(v)) {
            return v;
        }
        return "rebuild";
    }
}