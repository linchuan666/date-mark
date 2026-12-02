package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 敏感数据发现任务，对应表 disc_task。
 * <p>
 * tableIds / ruleIds / result 以 JSON 文本存储（列类型 TEXT），
 * 由服务层用 Jackson 在 List / VO 与文本之间互转。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("disc_task")
public class DiscTask extends BaseEntity {

    /** 租户 ID */
    private String tenantId;

    /** 任务名称 */
    private String name;

    /** 数据源 ID（ds_datasource.id） */
    private String sourceId;

    /** 扫描的表名列表（JSON 数组文本） */
    private String tableIds;

    /** 应用的规则 ID 列表（JSON 数组文本） */
    private String ruleIds;

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式（schedule=cron 时有效） */
    private String cron;

    /** 状态：pending / running / success / failed */
    private String status;

    /** 进度 0-100 */
    private Integer progress;

    /** 发现结果（JSON 文本，success 时非空） */
    private String result;

    /** 失败原因 */
    private String error;

    /** 任务创建时间 */
    private String createdAt;

    /** 任务完成时间 */
    private String finishedAt;
}
