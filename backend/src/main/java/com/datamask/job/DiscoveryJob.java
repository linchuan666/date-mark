package com.datamask.job;

import com.datamask.service.DiscoveryTaskService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.quartz.Job;
import org.quartz.JobExecutionContext;
import org.springframework.stereotype.Component;

/**
 * 发现任务定时 Job：cron 到期时重新执行一次敏感数据扫描。
 * <p>
 * 任务 ID 通过 JobDataMap 传入；执行复用 {@link DiscoveryTaskService#trigger(String)}，
 * 会清空旧敏感标记后重新扫描并回填结果。
 * </p>
 */
@Slf4j
@Component
public class DiscoveryJob implements Job {

    @Resource
    private DiscoveryTaskService discoveryTaskService;

    @Override
    public void execute(JobExecutionContext context) {
        String taskId = context.getMergedJobDataMap().getString("taskId");
        if (taskId == null) {
            log.warn("发现任务定时触发失败：缺少 taskId");
            return;
        }
        try {
            discoveryTaskService.trigger(taskId);
        } catch (Exception e) {
            // 不让异常中断 Quartz 线程，任务状态由 service 内部回写
            log.error("发现任务 [{}] 定时执行失败：{}", taskId, e.getMessage(), e);
        }
    }
}
