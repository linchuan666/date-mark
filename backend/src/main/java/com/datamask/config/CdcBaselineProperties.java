package com.datamask.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * CDC 基线位点配置。
 * <p>target 全量开始前，用该复制账号执行 {@code SHOW MASTER STATUS} 记录基线，
 * 供 Canal 实时同步使用。该账号只用于记录位点，不用于消费 binlog。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "datamask.cdc.baseline")
public class CdcBaselineProperties {

    /** 复制账号（需要 REPLICATION CLIENT 权限） */
    private String username = "cdc";

    private String password = "";
}