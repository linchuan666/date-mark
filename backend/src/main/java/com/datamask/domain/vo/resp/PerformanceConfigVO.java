package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * target 模式性能配置（全局默认值）。
 */
@Data
public class PerformanceConfigVO {

    /** 并行 worker 数 */
    private int worker;

    /** 批大小 */
    private int batchSize;

    /** 索引策略：keep / drop / rebuild */
    private String indexMode;
}