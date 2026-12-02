package com.datamask.service;

import com.datamask.domain.vo.resp.MaskTaskVO;
import com.datamask.dto.MaskTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;

import java.util.List;

/**
 * 脱敏任务服务：CRUD + 触发（执行引擎由 MaskEngine 在线程池异步跑）。
 */
public interface MaskTaskService {

    List<MaskTaskVO> list();

    MaskTaskVO get(String id);

    MaskTaskVO create(MaskTaskDTO dto);

    MaskTaskVO trigger(String id);

    /**
     * 待调度的定时任务列表（schedule=cron 且 status=pending），
     * 供外部定时调度框架拉取，判断 cron 到期后调用 {@link #run(String)} 执行。
     */
    List<MaskTaskVO> due();

    /**
     * 执行一次任务（供外部定时调度器在 cron 到期时调用）。
     * 语义与 trigger 一致：running 防重、重置状态并提交线程池由 MaskEngine 执行。
     */
    MaskTaskVO run(String id);

    void delete(String id);

    /** 重新设定执行计划（编辑定时任务）：注销旧调度并按新计划重排/执行 */
    MaskTaskVO updateSchedule(String id, ScheduleUpdateDTO dto);
}
