package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.config.QuartzTaskScheduler;
import com.datamask.domain.po.MaskTask;
import com.datamask.domain.vo.resp.MaskTaskVO;
import com.datamask.dto.MaskFieldRule;
import com.datamask.dto.MaskTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.MaskTaskMapper;
import com.datamask.service.MaskEngine;
import com.datamask.service.MaskTaskService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
public class MaskTaskServiceImpl implements MaskTaskService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private MaskTaskMapper maskTaskMapper;

    @Resource(name = "maskExecutor")
    private ThreadPoolTaskExecutor maskExecutor;

    @Resource
    private MaskEngine maskEngine;
    @Resource
    private QuartzTaskScheduler quartzTaskScheduler;

    @Override
    public List<MaskTaskVO> list() {
        List<MaskTask> tasks = maskTaskMapper.selectList(
                new LambdaQueryWrapper<MaskTask>().orderByDesc(MaskTask::getCreateDate));
        List<MaskTaskVO> result = new ArrayList<>();
        for (MaskTask t : tasks) {
            result.add(toVO(t));
        }
        return result;
    }

    @Override
    public MaskTaskVO create(MaskTaskDTO dto) {
        MaskTask t = new MaskTask();
        t.setTenantId(blankToDefault(dto.getTenantId(), "t1"));
        t.setName(dto.getName().trim());
        t.setSourceId(dto.getSourceId());
        t.setSourceTable(dto.getSourceTable().trim());
        // 执行模式：target=复制到目标表（默认）；inplace=原地脱敏，回写源表
        String maskMode = blankToDefault(dto.getMaskMode(), "target");
        if (!"target".equals(maskMode) && !"inplace".equals(maskMode)) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "执行模式无效：" + maskMode);
        }
        t.setMaskMode(maskMode);
        if ("inplace".equals(maskMode)) {
            // 原地模式不使用目标库/目标表；target_table 为 NOT NULL，存源表名作占位
            t.setTargetDb("");
            t.setTargetTable(t.getSourceTable());
        } else {
            if (dto.getTargetTable() == null || dto.getTargetTable().trim().isEmpty()) {
                throw new BusinessException(ResultCode.VALIDATE_FAILED, "目标表不能为空");
            }
            t.setTargetDb(dto.getTargetDb());
            t.setTargetTable(dto.getTargetTable().trim());
        }
        // 大表执行参数：备份策略、每批行数（空则使用全局配置）
        String backupMode = dto.getBackupMode();
        if (backupMode != null && !backupMode.isBlank()) {
            if (!"full".equals(backupMode) && !"light".equals(backupMode) && !"none".equals(backupMode)) {
                throw new BusinessException(ResultCode.VALIDATE_FAILED, "备份策略无效：" + backupMode);
            }
            t.setBackupMode(backupMode);
        }
        if (dto.getBatchSize() != null) {
            if (dto.getBatchSize() <= 0 || dto.getBatchSize() > 100000) {
                throw new BusinessException(ResultCode.VALIDATE_FAILED, "每批行数需在 1~100000 之间");
            }
            t.setBatchSize(dto.getBatchSize());
        }
        t.setProcessedRows(0L);
        t.setFieldRules(writeJson(dto.getFieldRules() == null ? new ArrayList<>() : dto.getFieldRules()));
        t.setSchedule(blankToDefault(dto.getSchedule(), "immediate"));
        t.setCron("cron".equals(t.getSchedule()) ? dto.getCron() : null);
        // 立即执行置 running，提交线程池由 MaskEngine 真正执行；cron 置 pending 等待调度
        t.setStatus("cron".equals(t.getSchedule()) ? "pending" : "running");
        t.setProgress(0);
        t.setCreatedAt(now());
        // 立即执行：创建即开始；定时任务：等首次触发时再记录开始时间
        t.setStartedAt("immediate".equals(t.getSchedule()) ? now() : null);
        t.setElapsedMs(null);
        t.setCreateBy(SecurityUtil.getUsername());
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setCreateDate(now());
        t.setUpdateDate(now());
        if ("cron".equals(t.getSchedule())) {
            // 落库前先校验 cron，非法则直接报错，避免留下永不被调度的孤儿任务
            QuartzTaskScheduler.validateCron(t.getCron());
        }
        maskTaskMapper.insert(t);
        if ("immediate".equals(t.getSchedule())) {
            // 立即执行的任务：提交到线程池，由 MaskEngine 异步执行源表→目标表脱敏
            submitTask(t);
        } else {
            // 定时任务：注册 Quartz 调度，初始 pending，到期后由 MaskJob 触发执行
            quartzTaskScheduler.scheduleMask(t.getId(), t.getCron());
        }
        return toVO(t);
    }

    @Override
    public MaskTaskVO get(String id) {
        return toVO(getOrThrow(id));
    }

    @Override
    public MaskTaskVO trigger(String id) {
        MaskTask t = getOrThrow(id);
        if ("running".equals(t.getStatus())) {
            return toVO(t); // 已在执行，避免重复提交
        }
        // 原子抢占：只有状态不是 running 才能抢到本次执行，避免手动触发与 cron 并发跑同一任务
        int claimed = maskTaskMapper.update(null, new LambdaUpdateWrapper<MaskTask>()
                .eq(MaskTask::getId, id)
                .ne(MaskTask::getStatus, "running")
                .set(MaskTask::getStatus, "running")
                .set(MaskTask::getStartedAt, now())
                .set(MaskTask::getFinishedAt, null)
                .set(MaskTask::getElapsedMs, null)
                .set(MaskTask::getResult, null)
                .set(MaskTask::getError, null)
                .set(MaskTask::getUpdateDate, now()));
        if (claimed == 0) {
            return toVO(getOrThrow(id));
        }
        submitTask(t);
        return toVO(getOrThrow(id));
    }

    @Override
    public List<MaskTaskVO> due() {
        List<MaskTask> tasks = maskTaskMapper.selectList(
                new LambdaQueryWrapper<MaskTask>()
                        .eq(MaskTask::getSchedule, "cron")
                        .eq(MaskTask::getStatus, "pending")
                        .orderByAsc(MaskTask::getCreateDate));
        List<MaskTaskVO> result = new ArrayList<>();
        for (MaskTask t : tasks) {
            result.add(toVO(t));
        }
        return result;
    }

    @Override
    public MaskTaskVO run(String id) {
        // 供外部定时调度器调用：执行语义与手动触发一致
        return trigger(id);
    }

    @Override
    public MaskTaskVO updateSchedule(String id, ScheduleUpdateDTO dto) {
        getOrThrow(id);
        String schedule = blankToDefault(dto.getSchedule(), "immediate");
        String cron = "cron".equals(schedule) ? dto.getCron() : null;
        if ("cron".equals(schedule)) {
            // 落库前先校验 cron，非法则直接报错，避免覆盖成无效计划
            QuartzTaskScheduler.validateCron(cron);
        }
        // 先注销旧调度（幂等：非 cron 任务调用也安全）
        quartzTaskScheduler.unscheduleMask(id);

        // 用 UpdateWrapper 显式落库，保证能把 cron/result/error/finishedAt 置空
        LambdaUpdateWrapper<MaskTask> uw = new LambdaUpdateWrapper<MaskTask>()
                .eq(MaskTask::getId, id)
                .set(MaskTask::getSchedule, schedule)
                .set(MaskTask::getCron, cron)
                .set(MaskTask::getUpdateBy, SecurityUtil.getUsername())
                .set(MaskTask::getUpdateDate, now());
        if ("cron".equals(schedule)) {
            // 定时：重置为待执行，等待 Quartz 到期触发
            uw.set(MaskTask::getStatus, "pending")
                    .set(MaskTask::getProgress, 0)
                    .set(MaskTask::getFinishedAt, null)
                    .set(MaskTask::getResult, null)
                    .set(MaskTask::getError, null);
            maskTaskMapper.update(null, uw);
            quartzTaskScheduler.scheduleMask(id, cron);
        } else {
            // 改为立即执行：先落库计划，再提交执行
            maskTaskMapper.update(null, uw);
            trigger(id);
        }
        return toVO(getOrThrow(id));
    }

    @Override
    public void delete(String id) {
        getOrThrow(id);
        maskTaskMapper.deleteById(id);
        quartzTaskScheduler.unscheduleMask(id);
    }

    private MaskTaskVO toVO(MaskTask t) {
        MaskTaskVO vo = new MaskTaskVO();
        vo.setId(t.getId());
        vo.setTenantId(t.getTenantId());
        vo.setName(t.getName());
        vo.setSourceId(t.getSourceId());
        vo.setSourceTable(t.getSourceTable());
        vo.setTargetDb(t.getTargetDb());
        vo.setTargetTable(t.getTargetTable());
        vo.setMaskMode(t.getMaskMode());
        vo.setBackupMode(t.getBackupMode());
        vo.setBatchSize(t.getBatchSize());
        vo.setProcessedRows(t.getProcessedRows());
        vo.setFieldRules(readJson(t.getFieldRules(), new TypeReference<List<MaskFieldRule>>() {
        }));
        vo.setSchedule(t.getSchedule());
        vo.setCron(t.getCron());
        vo.setStatus(t.getStatus());
        vo.setProgress(t.getProgress());
        vo.setCreatedAt(t.getCreatedAt());
        vo.setStartedAt(t.getStartedAt());
        vo.setFinishedAt(t.getFinishedAt());
        vo.setElapsedMs(t.getElapsedMs());
        vo.setResult(t.getResult());
        vo.setError(t.getError());
        vo.setBinlogFile(t.getBinlogFile());
        vo.setBinlogPos(t.getBinlogPos());
        return vo;
    }

    private MaskTask getOrThrow(String id) {
        MaskTask t = maskTaskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException(ResultCode.ERROR, "任务不存在");
        }
        return t;
    }

    private String writeJson(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, TypeReference<T> tr) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, tr);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "反序列化失败：" + e.getMessage());
        }
    }

    private String blankToDefault(String v, String def) {
        return (v == null || v.isEmpty()) ? def : v;
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }

    /** 把任务提交到线程池异步执行；真正脱敏逻辑在 MaskEngine 里，状态由它回写 */
    private void submitTask(MaskTask t) {
        maskExecutor.submit(() -> maskEngine.execute(t.getId()));
    }
}
