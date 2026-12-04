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

    /**
     * target 模式并行 worker 数。
     * <p>1 = 单线程（默认，兼容原有行为）；建议按数据库能力配置，2–4 为宜。</p>
     */
    private int targetParallelism = 1;

    /**
     * 并发的硬上限，防止配置过大压垮数据库或网络。
     * <p>2 核 2G 的数据库建议保持默认 4，不要调高。</p>
     */
    private int targetParallelismMax = 4;

    /**
     * target 模式目标表索引策略：
     * <ul>
     *   <li>{@code keep}：保留源表索引，边写入边维护（默认）；</li>
     *   <li>{@code drop}：写入前删除二级索引，写完后不重建（目标表只保留主键）；</li>
     *   <li>{@code rebuild}：写入前删除二级索引，写完后统一重建。</li>
     * </ul>
     * 只处理普通 BTREE / UNIQUE 索引；FULLTEXT / SPATIAL / 函数索引会保留原样。
     */
    private String targetIndexMode = "keep";
}
