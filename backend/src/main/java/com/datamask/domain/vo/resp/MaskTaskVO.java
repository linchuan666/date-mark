package com.datamask.domain.vo.resp;

import com.datamask.dto.MaskFieldRule;
import lombok.Data;

import java.util.List;

/**
 * 脱敏任务响应体：把 entity 里的 JSON 文本字段还原为 List。
 */
@Data
public class MaskTaskVO {

    private String id;
    private String tenantId;
    private String name;
    private String sourceId;
    private String sourceTable;
    private String targetDb;
    private String targetTable;
    private String maskMode;
    private String backupMode;
    private Integer batchSize;
    private Long processedRows;
    private List<MaskFieldRule> fieldRules;
    private String schedule;
    private String cron;
    private String status;
    private Integer progress;
    private String createdAt;
    private String startedAt;
    private String finishedAt;
    private Long elapsedMs;
    private String result;
    private String error;
    private String binlogFile;
    private Long binlogPos;
}
