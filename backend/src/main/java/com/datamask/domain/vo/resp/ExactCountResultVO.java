package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 发现任务「精确统计行数」的异步任务结果。
 * <p>status：running / success / failed / idle。</p>
 */
@Data
public class ExactCountResultVO {

    /** 发现任务 ID */
    private String taskId;

    /** running / success / failed / idle */
    private String status;

    /** 所有表行数之和（精确值 + 回退估算值） */
    private long total;

    /** 参与统计的表数量 */
    private int tableCount;

    /** 精确统计成功的表数量 */
    private int exactCount;

    /** 回退为估算值的表数量 */
    private int estimatedCount;

    /** 结果说明 / 失败原因 */
    private String message;

    /** 统计开始时间 */
    private String startedAt;

    /** 统计完成时间 */
    private String finishedAt;

    /** 每张表的统计明细 */
    private List<TableCountVO> tables = new ArrayList<>();
}