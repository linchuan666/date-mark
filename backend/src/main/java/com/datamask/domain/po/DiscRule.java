package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 敏感数据发现规则，对应表 disc_rule。
 * <p>
 * regex 为正则表达式，发现执行时同时用它匹配「列名」与「抽样内容」（大小写不敏感、find 语义）。
 * type 为敏感类型标识：内置规则用 phone/id_card 等，自定义规则为 custom。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("disc_rule")
public class DiscRule extends BaseEntity {

    /** 租户 ID（内置规则为 NULL，表示全局可见） */
    private String tenantId;

    /** 规则名称，如「手机号」 */
    private String name;

    /** 敏感类型标识，如 phone / id_card / custom */
    private String type;

    /** 正则表达式（匹配列名或抽样内容） */
    private String regex;

    /** 规则描述 */
    private String description;

    /** 是否内置规则 */
    private Boolean builtin;

    /** 是否启用 */
    private Boolean enabled;
}
