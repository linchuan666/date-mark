package com.datamask.entity;

import lombok.Data;

/** 脱敏规则效果示例（嵌套在 mask_rule.sample JSON 里）。 */
@Data
public class Sample {

    private String before;
    private String after;
}
