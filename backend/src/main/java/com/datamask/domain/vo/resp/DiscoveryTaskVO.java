package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.List;

/**
 * 发现任务响应体：把 entity 里的 JSON 文本字段还原为 List / 对象。
 */
@Data
public class DiscoveryTaskVO {

    private String id;
    private String tenantId;
    private String name;
    private String sourceId;
    private List<String> tableIds;
    private List<String> ruleIds;
    private String schedule;
    private String cron;
    private String status;
    private Integer progress;
    private String createdAt;
    private String finishedAt;
    private String error;
    private DiscoveryResultVO result;
}
