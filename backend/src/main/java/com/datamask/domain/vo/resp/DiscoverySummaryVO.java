package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 发现结果汇总。
 */
@Data
public class DiscoverySummaryVO {

    /** 扫描的表数 */
    private Integer tables;

    /** 扫描行数（估算，各表 estimated_rows 之和） */
    private Long rows;

    /** 命中的敏感字段数 */
    private Integer hits;
}
