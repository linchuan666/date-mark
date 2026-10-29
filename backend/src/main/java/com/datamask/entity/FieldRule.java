package com.datamask.entity;

import lombok.Data;

/** 脱敏任务里单个字段的规则配置（嵌套在 mask_task.field_rules JSON 里）。 */
@Data
public class FieldRule {

    private String column;
    private String columnType;
    private String sensitiveType;
    private String ruleId;
}
