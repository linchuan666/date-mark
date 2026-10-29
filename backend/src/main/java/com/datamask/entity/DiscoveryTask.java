package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.util.List;

@Data
@TableName(value = "discovery_task", autoResultMap = true)
public class DiscoveryTask {

    @TableId
    private String id;

    private String tenantId;
    private String name;
    private String sourceId;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tableIds;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> ruleIds;

    private String schedule;
    private String cron;
    private String status;
    private Integer progress;
    private String createdAt;
    private String finishedAt;
}
