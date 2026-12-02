package com.datamask.service;

import com.datamask.domain.vo.resp.DiscoveryTaskVO;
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
}
