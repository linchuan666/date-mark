package com.datamask.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Canal 客户端配置。默认关闭；部署 Canal Server 后再开启。
 */
@Data
@Component
@ConfigurationProperties(prefix = "datamask.canal")
public class CanalProperties {

    private boolean enabled = false;

    private String host = "127.0.0.1";

    private int port = 11111;

    private String destination = "example";

    private String username = "";

    private String password = "";

    /** 每次拉取的最大事件数 */
    private int batchSize = 200;

    /** 拉取超时毫秒 */
    private long timeoutMs = 1000;

    /** 连接失败/处理失败后的退避毫秒 */
    private long retryBackoffMs = 5000;
}