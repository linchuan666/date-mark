package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 数据源新增 / 更新入参。
 */
@Data
public class DataSourceDTO {

    private String tenantId;

    @NotBlank(message = "数据源名称不能为空")
    private String name;

    private String type;

    private String host;

    private Integer port;

    private String database;

    private String username;

    /** 密码：新增时可空；更新时为空表示保留原密码 */
    private String password;

    private String description;
}
