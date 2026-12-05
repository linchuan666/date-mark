package com.datamask.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Canal 客户端配置。Canal Server 可以部署在本机，也可以部署在独立 Linux 服务器。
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

    /** 连接/处理失败后退避毫秒 */
    private long retryBackoffMs = 5000;
}