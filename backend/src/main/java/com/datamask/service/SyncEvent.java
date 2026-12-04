package com.datamask.service;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一条 binlog 行变更事件。
 */
@Data
public class SyncEvent {

    private String taskId;

    /** INSERT / UPDATE / DELETE */
    private String eventType;

    private Map<String, Object> before = new LinkedHashMap<>();

    private Map<String, Object> after = new LinkedHashMap<>();

    private String binlogFile;

    private long binlogPos;

    private long executeTime;
}