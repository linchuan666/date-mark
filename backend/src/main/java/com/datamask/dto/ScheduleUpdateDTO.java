package com.datamask.dto;

import lombok.Data;

/**
 * 重新设定任务执行计划入参（编辑定时任务）。
 * <p>
 * schedule=cron 时 cron 必填；schedule=immediate 时 cron 可留空（服务端会置空）。
 * </p>
 */
@Data
public class ScheduleUpdateDTO {

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式（schedule=cron 时必填） */
    private String cron;
}
