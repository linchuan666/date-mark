package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.List;

/**
 * 脱敏规则响应体：把 entity 里的 JSON 文本字段还原为 List / 对象。
 */
@Data
public class MaskRuleVO {

    private String id;
    private String tenantId;
    private String name;
    private String description;
    private String category;
    private Boolean reversible;
    private String algorithm;
    private String targetType;
    private List<String> applicableTypes;
    private MaskSampleVO sample;
    private Boolean builtin;
}
