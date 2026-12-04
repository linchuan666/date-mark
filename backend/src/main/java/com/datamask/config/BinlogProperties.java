package com.datamask.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 嵌入式 MySQL binlog 客户端配置。
 * <p>直接使用复制账号读取源库 binlog，不依赖 Canal Server / Kafka。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "datamask.binlog")
public class BinlogProperties {

    private boolean enabled = false;

    /** 复制账号（需要 REPLICATION SLAVE / REPLICATION CLIENT） */
    private String username = "cdc";

    private String password = "";

    /** 每个连接必须唯一的 server_id 基数 */
    private int serverId = 1234;

    /** 断线重试退避毫秒 */
    private long retryBackoffMs = 5000;
}