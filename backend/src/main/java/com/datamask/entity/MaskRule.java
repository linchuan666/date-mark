package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.util.List;

@Data
@TableName(value = "mask_rule", autoResultMap = true)
public class MaskRule {

    @TableId
    private String id;

    private String name;
    private String category;
    private Boolean reversible;
    private String algorithm;
    private String targetType;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> applicableTypes;

    private String description;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private Sample sample;
}
