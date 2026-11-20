package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据脱敏规则，对应表 mask_rule。
 * <p>
 * applicable_types / sample 以 JSON 文本存储（列类型 TEXT），
 * 由服务层用 Jackson 在 List / 对象与文本之间互转。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mask_rule")
public class MaskRule extends BaseEntity {

    /** 租户 ID（内置规则为 NULL，表示全局可见） */
    private String tenantId;

    /** 规则名称，如「手机号脱敏」 */
    private String name;

    /** 规则描述 */
    private String description;

    /** 分类：static（静态）/ dynamic（动态） */
    private String category;

    /** 是否可还原 */
    private Boolean reversible;

    /** 算法：char / fpe / ope / token / rand */
    private String algorithm;

    /** 目标字段类型：char（字符）/ number（数值） */
    private String targetType;

    /** 适用敏感类型列表（JSON 数组文本），如 ["phone","id_card"] */
    private String applicableTypes;

    /** 脱敏示例（JSON 对象文本），如 {"before":"13812345678","after":"138****5678"} */
    private String sample;

    /** 是否内置规则 */
    private Boolean builtin;
}
