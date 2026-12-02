package com.datamask.dto;

import lombok.Data;

/**
 * 脱敏任务字段规则：某列应用哪条脱敏规则。
 */
@Data
public class MaskFieldRule {

    /** 字段名 */
    private String column;

    /** 字段完整类型，如 varchar(255) */
    private String columnType;

    /** 敏感类型标识，如 phone / id_card */
    private String sensitiveType;

    /** 应用的脱敏规则 ID */
    private String ruleId;
}
