package com.datamask.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.domain.po.DiscTask;
import com.datamask.domain.po.MaskTask;
import com.datamask.exception.BusinessException;
import com.datamask.job.DiscoveryJob;
import com.datamask.job.MaskJob;
import com.datamask.mapper.DiscTaskMapper;
import com.datamask.mapper.MaskTaskMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.Job;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.TriggerKey;
import org.quartz.TriggerBuilder;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Quartz 调度器封装：负责发现任务 / 脱敏任务的定时调度注册、移除与启动对账。
 * <p>
 * 使用 JDBC JobStore（见 {@code application.yml} 的 {@code spring.quartz.job-store-type=jdbc}）：
 * JobDetail / CronTrigger 由 Quartz 持久化到 MySQL 的 11 张标准 QRTZ_* 表中，应用重启后自动恢复，
 * 不再依赖内存 JobStore 手动重建。
 * </p>
 * <p>
 * 调度命名约定：Job/Trigger 的 name 前缀 "job-" / "trigger-"，后接任务 ID；
 * group 用 "discovery" / "mask" 区分两类任务。
 * </p>
 */
@Slf4j
@Component
public class QuartzTaskScheduler {

    private static final String DISC_GROUP = "discovery";
    private static final String MASK_GROUP = "mask";
    private static final String JOB_PREFIX = "job-";
    private static final String TRIGGER_PREFIX = "trigger-";

    @Resource
    private Scheduler scheduler;
    @Resource
    private DiscTaskMapper discTaskMapper;
    @Resource
    private MaskTaskMapper maskTaskMapper;

    public void scheduleDiscovery(String taskId, String cron) {
        schedule(DiscoveryJob.class, DISC_GROUP, taskId, cron);
    }

    public void scheduleMask(String taskId, String cron) {
        schedule(MaskJob.class, MASK_GROUP, taskId, cron);
    }

    public void unscheduleDiscovery(String taskId) {
        unschedule(DISC_GROUP, taskId);
    }

    public void unscheduleMask(String taskId) {
        unschedule(MASK_GROUP, taskId);
    }

    /** 校验 cron 表达式，非法或为空时抛 {@link BusinessException}（无任何副作用，供创建任务在落库前调用） */
    public static void validateCron(String cron) {
        if (cron == null || cron.trim().isEmpty()) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "Cron 表达式不能为空");
        }
        try {
            CronScheduleBuilder.cronSchedule(cron.trim());
        } catch (RuntimeException e) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "Cron 表达式无效：" + e.getMessage());
        }
    }

    private void schedule(Class<? extends Job> jobClass, String group, String taskId, String cron) {
        if (cron == null || cron.trim().isEmpty()) {
            return;
        }
        String expr = cron.trim();
        try {
            JobDetail job = JobBuilder.newJob(jobClass)
                    .withIdentity(JOB_PREFIX + taskId, group)
                    .usingJobData("taskId", taskId)
                    .build();
            CronTrigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity(TRIGGER_PREFIX + taskId, group)
                    .withSchedule(CronScheduleBuilder.cronSchedule(expr))
                    .build();
            scheduler.scheduleJob(job, trigger);
            log.info("已注册定时任务 [{}] 的 Quartz 调度，cron={}", taskId, expr);
        } catch (SchedulerException e) {
            log.error("注册 Quartz 调度失败 taskId={} cron={}: {}", taskId, expr, e.getMessage());
            throw new BusinessException(ResultCode.ERROR, "定时调度注册失败：" + e.getMessage());
        } catch (RuntimeException e) {
            // CronScheduleBuilder 对非法 cron 会抛 RuntimeException（内部包装 ParseException）
            log.error("cron 表达式无效 taskId={} cron={}: {}", taskId, expr, e.getMessage());
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "Cron 表达式无效：" + e.getMessage());
        }
    }

    private void unschedule(String group, String taskId) {
        try {
            TriggerKey key = triggerKey(group, taskId);
            if (scheduler.checkExists(key)) {
                scheduler.unscheduleJob(key);
                log.info("已移除定时任务 [{}] 的 Quartz 调度", taskId);
            }
        } catch (SchedulerException e) {
            log.warn("移除 Quartz 调度失败 taskId={}: {}", taskId, e.getMessage());
        }
    }

    private TriggerKey triggerKey(String group, String taskId) {
        return TriggerKey.triggerKey(TRIGGER_PREFIX + taskId, group);
    }

    /**
     * 应用启动引导：自动启动关闭（spring.quartz.auto-startup=false），这里按固定顺序执行：
     * <ol>
     *   <li>把上次进程中断残留的 running 脱敏任务标记为 failed（引擎会从源库游标表断点续跑）；</li>
     *   <li>启动 Quartz 调度器；</li>
     *   <li>与业务表对账，补齐/清理 Trigger。</li>
     * </ol>
     * 这样保证「清理中断任务」一定发生在任何 cron 触发之前。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void bootstrap() {
        try {
            int n = maskTaskMapper.update(null,
                    new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MaskTask>()
                            .eq(MaskTask::getStatus, "running")
                            .set(MaskTask::getStatus, "failed")
                            .set(MaskTask::getError, "上次执行被进程中断，可重试（将从断点续跑）"));
            if (n > 0) {
                log.warn("已将 {} 个中断的脱敏任务标记为 failed", n);
            }
        } catch (Exception e) {
            log.warn("清理中断任务失败：{}", e.getMessage());
        }

        try {
            if (!scheduler.isStarted()) {
                scheduler.start();
                log.info("Quartz 调度器已启动");
            }
        } catch (SchedulerException e) {
            log.error("启动 Quartz 调度器失败：{}", e.getMessage(), e);
        }

        reconcile();
    }

    /**
     * 与业务表对账。
     * <p>
     * 调度本身已持久化在 QRTZ_* 表中，正常情况下 Quartz 会自动恢复，无需重新注册；这里仅做一致性兜底：
     * <ol>
     *   <li>补齐业务表中存在、但 QRTZ_* 中缺失的 cron 调度（首次从内存 JobStore 迁移、或注册失败的补偿）；</li>
     *   <li>清理业务表中已删除 / 已改为立即执行的孤儿 Trigger。</li>
     * </ol>
     * 全程幂等，不会重复创建调度。
     * </p>
     */
    public void reconcile() {
        List<DiscTask> discTasks = discTaskMapper.selectList(
                new LambdaQueryWrapper<DiscTask>().eq(DiscTask::getSchedule, "cron")
                        .isNotNull(DiscTask::getCron));
        Set<String> discCronIds = new HashSet<>();
        for (DiscTask t : discTasks) {
            discCronIds.add(t.getId());
            ensureScheduled(DiscoveryJob.class, DISC_GROUP, t.getId(), t.getCron());
        }

        List<MaskTask> maskTasks = maskTaskMapper.selectList(
                new LambdaQueryWrapper<MaskTask>().eq(MaskTask::getSchedule, "cron")
                        .isNotNull(MaskTask::getCron));
        Set<String> maskCronIds = new HashSet<>();
        for (MaskTask t : maskTasks) {
            maskCronIds.add(t.getId());
            ensureScheduled(MaskJob.class, MASK_GROUP, t.getId(), t.getCron());
        }

        removeOrphans(DISC_GROUP, discCronIds);
        removeOrphans(MASK_GROUP, maskCronIds);
        log.info("Quartz 调度对账完成：发现任务 {} 个、脱敏任务 {} 个", discCronIds.size(), maskCronIds.size());
    }

    private void ensureScheduled(Class<? extends Job> jobClass, String group, String taskId, String cron) {
        try {
            if (scheduler.checkExists(triggerKey(group, taskId))) {
                return;
            }
            schedule(jobClass, group, taskId, cron);
        } catch (Exception e) {
            log.warn("对账任务 [{}] 调度失败：{}", taskId, e.getMessage());
        }
    }

    private void removeOrphans(String group, Set<String> validTaskIds) {
        try {
            for (TriggerKey key : scheduler.getTriggerKeys(GroupMatcher.triggerGroupEquals(group))) {
                String name = key.getName();
                String taskId = name.startsWith(TRIGGER_PREFIX)
                        ? name.substring(TRIGGER_PREFIX.length()) : name;
                if (!validTaskIds.contains(taskId)) {
                    scheduler.unscheduleJob(key);
                    log.info("已清理无对应业务任务的孤儿调度 {}.{}", group, name);
                }
            }
        } catch (SchedulerException e) {
            log.warn("清理组 [{}] 孤儿调度失败：{}", group, e.getMessage());
        }
    }
}
