package com.datamask.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
@TableName("tenant")
public class Tenant {

    @TableId
    private String id;

    private String name;

    private String industry;

    /** 前端 JSON 键为 desc；数据库列名为 description（desc 是 MySQL 保留字）。 */
    @JsonProperty("desc")
    private String description;
}
