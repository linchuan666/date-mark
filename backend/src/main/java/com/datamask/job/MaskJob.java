package com.datamask.job;

import com.datamask.service.MaskTaskService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.springframework.stereotype.Component;

/**
 * 脱敏任务定时 Job：cron 到期时执行一次脱敏。
 * <p>
 * 任务 ID 通过 JobDataMap 传入；执行复用 {@link MaskTaskService#run(String)}，
 * 语义与手动触发一致（running 防重、重置状态后提交线程池由 MaskEngine 异步执行）。
 * </p>
 */
@Slf4j
@Component
@DisallowConcurrentExecution   // 同一任务的 cron 触发串行化，避免重叠执行
public class MaskJob implements Job {

    @Resource
    private MaskTaskService maskTaskService;

    @Override
    public void execute(JobExecutionContext context) {
        String taskId = context.getMergedJobDataMap().getString("taskId");
        if (taskId == null) {
            log.warn("脱敏任务定时触发失败：缺少 taskId");
            return;
        }
        try {
            maskTaskService.run(taskId);
        } catch (Exception e) {
            log.error("脱敏任务 [{}] 定时执行失败：{}", taskId, e.getMessage(), e);
        }
    }
}
