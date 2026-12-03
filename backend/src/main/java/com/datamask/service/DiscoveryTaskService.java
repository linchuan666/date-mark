package com.datamask.service;

import com.datamask.domain.vo.resp.DiscoveryTaskVO;
import com.datamask.domain.vo.resp.ExactCountResultVO;
import com.datamask.dto.DiscoveryTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;

import java.util.List;

/**
 * 发现任务服务：CRUD + 执行。
 */
public interface DiscoveryTaskService {

    List<DiscoveryTaskVO> list();

    /** 创建任务；schedule 为 immediate 时同步执行一次 */
    DiscoveryTaskVO create(DiscoveryTaskDTO dto);

    void delete(String id);

    /** 手动触发（用于 pending / failed 任务） */
    DiscoveryTaskVO trigger(String id);

    /** 重新设定执行计划（编辑定时任务）：注销旧调度并按新计划重排/执行 */
    DiscoveryTaskVO updateSchedule(String id, ScheduleUpdateDTO dto);

    /**
     * 启动异步「精确统计行数」：对任务选中的表执行 COUNT(*)。
     * 每表最多等待 3 秒，超时或非 MySQL/Oracle/StarRocks 时回退为元数据估算值。
     */
    ExactCountResultVO startExactCount(String id);

    /** 查询精确统计任务状态；未启动过返回 status=idle */
    ExactCountResultVO getExactCount(String id);
}
