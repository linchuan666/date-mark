package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 发现规则新增 / 更新入参。
 * <p>
 * 更新时前端会把整条规则对象回传（含 id/tenantId/type/builtin 等），
 * 这些额外字段会被 Jackson 忽略；type/builtin 由后端在创建时定死，更新不改动。
 */
@Data
public class DiscoveryRuleDTO {

    private String tenantId;

    @NotBlank(message = "规则名称不能为空")
    private String name;

    /** 敏感类型标识；新增自定义规则时为 custom，内置规则由后端种子维护 */
    private String type;

    @NotBlank(message = "正则表达式不能为空")
    private String regex;

    private String description;

    private Boolean builtin;

    private Boolean enabled;
}
