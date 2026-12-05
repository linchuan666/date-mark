package com.datamask.domain.vo.resp;

import com.datamask.dto.MaskFieldRule;
import lombok.Data;

import java.util.List;

/**
 * 实时同步任务响应体。
 */
@Data
public class SyncTaskVO {

    private String id;
    private String tenantId;
    private String name;
    private String sourceId;
    private String sourceTable;
    private String targetDb;
    private String targetTable;
    private String maskTaskId;
    private String baselineBinlogFile;
    private Long baselineBinlogPos;
    private List<MaskFieldRule> fieldRules;
    private String status;
    private String binlogFile;
    private Long binlogPos;
    private String lastEventAt;
    private String lastError;
    private String createDate;
    private String updateDate;
}