package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 数据源列表 / 详情返回对象（不含密码等敏感字段）。
 */
@Data
public class DataSourceVO {

    private String id;
    private String tenantId;
    private String name;
    private String type;
    private String host;
    private Integer port;
    private String database;
    private String username;
    private String status;
    private String lastTestTime;
    private String syncStatus;
    private String lastSyncTime;
    private String description;

    /** 已缓存的表数量 */
    private Long tableCount;
}
