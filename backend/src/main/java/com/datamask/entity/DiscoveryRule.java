package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("discovery_rule")
public class DiscoveryRule {

    @TableId
    private String id;

    /** 内置规则为 null，自定义规则归属某个租户。 */
    private String tenantId;
    private String name;
    private String type;
    private String regex;
    private String description;
    private Boolean builtin;
    private Boolean enabled;
}
