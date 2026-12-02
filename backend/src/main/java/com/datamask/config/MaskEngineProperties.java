package com.datamask.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 脱敏引擎的大表执行参数。
 * <pre>
 * datamask:
 *   mask:
 *     batch-size: 2000        # 每批读取/更新行数
 *     backup-mode: light      # 默认备份策略：full / light / none
 *     throttle-ms: 0          # 批间休眠，降低锁竞争/主从延迟
 *     max-retries: 3          # 死锁、锁等待超时的重试次数
 *     retry-backoff-ms: 500   # 重试退避基数
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "datamask.mask")
public class MaskEngineProperties {

    /** 每批读取/更新行数 */
    private int batchSize = 2000;

    /** 默认备份策略：full（整行备份）/ light（仅主键+脱敏列）/ none（不备份） */
    private String backupMode = "light";

    /** 批间休眠毫秒数，0 表示不限流 */
    private long throttleMs = 0;

    /** 死锁 / 锁等待超时重试次数 */
    private int maxRetries = 3;

    /** 重试退避基数（毫秒），第 n 次重试等待 n * retryBackoffMs */
    private long retryBackoffMs = 500;

    /** 是否打印方法级/批次级耗时日志（调试用；生产建议 false，避免日志过多） */
    private boolean timingLog = false;
}
