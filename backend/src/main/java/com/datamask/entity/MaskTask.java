package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.util.List;

@Data
@TableName(value = "mask_task", autoResultMap = true)
public class MaskTask {

    @TableId
    private String id;

    private String tenantId;
    private String name;
    private String sourceId;
    private String sourceTable;
    private String targetTable;
    private String targetDb;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<FieldRule> fieldRules;

    private String schedule;
    private String cron;
    private String status;
    private Integer progress;
    private String createdAt;
    private String finishedAt;
}
