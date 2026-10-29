package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
@TableName(value = "data_source", autoResultMap = true)
public class DataSource {

    @TableId
    private String id;

    private String tenantId;
    private String name;
    private String type;
    private String host;
    private Integer port;
    /** database 是 MySQL 保留字，列名用反引号包裹。 */
    @TableField("`database`")
    private String database;
    private String username;
    private String password;
    private String status;

    /** 前端 JSON 键为 desc；数据库列名为 description（desc 是 MySQL 保留字）。 */
    @JsonProperty("desc")
    private String description;

    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<TableInfo> tables;
}
