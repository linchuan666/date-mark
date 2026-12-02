package com.datamask.dto;

import com.datamask.domain.vo.resp.MaskSampleVO;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 脱敏规则新增 / 更新入参。
 * <p>
 * 更新时前端会把整条规则对象回传（含 id/tenantId/builtin 等），
 * 这些额外字段会被 Jackson 忽略；builtin 由后端在创建时定死（自定义规则恒为 false）。
 */
@Data
public class MaskRuleDTO {

    private String tenantId;

    @NotBlank(message = "规则名称不能为空")
    private String name;

    private String description;

    /** 分类：static（静态）/ dynamic（动态） */
    private String category;

    /** 是否可还原 */
    private Boolean reversible;

    /** 算法：char / fpe / ope / token / rand */
    private String algorithm;

    /** 目标字段类型：char（字符）/ number（数值） */
    private String targetType;

    /** 适用敏感类型列表，如 ["phone","id_card"] */
    private List<String> applicableTypes;

    /** 脱敏示例（before → after） */
    private MaskSampleVO sample;

    private Boolean builtin;
}
