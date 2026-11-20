package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.MaskTask;
import com.datamask.domain.vo.resp.MaskTaskVO;
import com.datamask.dto.MaskFieldRule;
import com.datamask.dto.MaskTaskDTO;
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
        t.setTargetDb(dto.getTargetDb());
        t.setTargetTable(dto.getTargetTable().trim());
        t.setFieldRules(writeJson(dto.getFieldRules() == null ? new ArrayList<>() : dto.getFieldRules()));
        t.setSchedule(blankToDefault(dto.getSchedule(), "immediate"));
        t.setCron("cron".equals(t.getSchedule()) ? dto.getCron() : null);
        // 立即执行置 running，提交线程池由 MaskEngine 真正执行；cron 置 pending 等待调度
        t.setStatus("cron".equals(t.getSchedule()) ? "pending" : "running");
        t.setProgress(0);
        t.setCreatedAt(now());
        t.setCreateBy(SecurityUtil.getUsername());
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setCreateDate(now());
        t.setUpdateDate(now());
        maskTaskMapper.insert(t);
        // 立即执行的任务：提交到线程池，由 MaskEngine 异步执行源表→目标表脱敏
        if ("immediate".equals(t.getSchedule())) {
            submitTask(t);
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
        t.setStatus("running");
        t.setProgress(0);
        t.setFinishedAt(null);
        t.setResult(null);
        t.setError(null);
        t.setUpdateDate(now());
        maskTaskMapper.updateById(t);
        submitTask(t);
        return toVO(t);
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
    public void delete(String id) {
        getOrThrow(id);
        maskTaskMapper.deleteById(id);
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
        vo.setFieldRules(readJson(t.getFieldRules(), new TypeReference<List<MaskFieldRule>>() {
        }));
        vo.setSchedule(t.getSchedule());
        vo.setCron(t.getCron());
        vo.setStatus(t.getStatus());
        vo.setProgress(t.getProgress());
        vo.setCreatedAt(t.getCreatedAt());
        vo.setFinishedAt(t.getFinishedAt());
        vo.setResult(t.getResult());
        vo.setError(t.getError());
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
