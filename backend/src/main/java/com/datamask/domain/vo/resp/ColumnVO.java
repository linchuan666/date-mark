package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 列元数据。
 */
@Data
public class ColumnVO {

    private String columnName;
    private String dataType;
    private String columnType;
    private String columnComment;
    private Boolean primaryKey;
    private Boolean nullable;

    /** 是否敏感（发现结果回填后为 true） */
    private Boolean sensitive;

    /** 敏感类型，如 phone、id_card */
    private String sensitiveType;
}
