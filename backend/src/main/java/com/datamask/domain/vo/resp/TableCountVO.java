package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 单表行数统计结果。
 * <p>exact=true 表示通过 COUNT(*) 精确统计；false 表示超时/不支持而回退为元数据估算值。</p>
 */
@Data
public class TableCountVO {

    /** 表名 */
    private String tableName;

    /** 统计行数（精确或估算） */
    private Long count;

    /** 是否精确统计 */
    private boolean exact;

    /** 回退原因（精确统计失败时） */
    private String error;
}