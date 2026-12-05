package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.MaskTask;
import com.datamask.domain.po.SyncTask;
import com.datamask.domain.vo.resp.SyncTaskVO;
import com.datamask.dto.MaskFieldRule;
import com.datamask.dto.SyncTaskDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.MaskTaskMapper;
import com.datamask.mapper.SyncTaskMapper;
import com.datamask.service.BinlogClientManager;
import com.datamask.service.SyncTaskService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 实时同步任务：基于一条已成功的 target 模式全量脱敏任务作为基线。
 */
@Slf4j
@Service
public class SyncTaskServiceImpl implements SyncTaskService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource
    private SyncTaskMapper syncTaskMapper;
    @Resource
    private MaskTaskMapper maskTaskMapper;
    @Resource
    private BinlogClientManager binlogClientManager;
    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public List<SyncTaskVO> list() {
        List<SyncTask> tasks = syncTaskMapper.selectList(
                new LambdaQueryWrapper<SyncTask>().orderByDesc(SyncTask::getCreateDate));
        List<SyncTaskVO> result = new ArrayList<>();
        for (SyncTask t : tasks) {
            result.add(toVO(t));
        }
        return result;
    }

    @Override
    public SyncTaskVO create(SyncTaskDTO dto) {
        MaskTask mask = loadBaseline(dto.getMaskTaskId());
        SyncTask t = new SyncTask();
        t.setTenantId(blankToDefault(dto.getTenantId(),
                mask.getTenantId() == null ? "t1" : mask.getTenantId()));
        t.setName(dto.getName().trim());
        t.setMaskTaskId(mask.getId());
        t.setSourceId(mask.getSourceId());
        t.setSourceTable(mask.getSourceTable());
        t.setTargetDb(mask.getTargetDb());
        t.setTargetTable(mask.getTargetTable());
        t.setFieldRules(mask.getFieldRules());
        t.setBaselineBinlogFile(mask.getBinlogFile());
        t.setBaselineBinlogPos(mask.getBinlogPos());
        t.setStatus("paused");
        t.setCreateBy(SecurityUtil.getUsername());
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setCreateDate(now());
        t.setUpdateDate(now());
        syncTaskMapper.insert(t);
        return toVO(t);
    }

    @Override
    public SyncTaskVO update(String id, SyncTaskDTO dto) {
        SyncTask t = getOrThrow(id);
        if ("running".equals(t.getStatus())) {
            throw new BusinessException(ResultCode.ERROR, "任务运行中，请先停止再修改");
        }
        MaskTask mask = loadBaseline(dto.getMaskTaskId());
        t.setName(dto.getName().trim());
        t.setMaskTaskId(mask.getId());
        t.setSourceId(mask.getSourceId());
        t.setSourceTable(mask.getSourceTable());
        t.setTargetDb(mask.getTargetDb());
        t.setTargetTable(mask.getTargetTable());
        t.setFieldRules(mask.getFieldRules());
        t.setBaselineBinlogFile(mask.getBinlogFile());
        t.setBaselineBinlogPos(mask.getBinlogPos());
        t.setStatus("paused");
        t.setLastError(null);
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setUpdateDate(now());
        syncTaskMapper.updateById(t);
        return toVO(t);
    }

    @Override
    public void delete(String id) {
        SyncTask t = getOrThrow(id);
        if ("running".equals(t.getStatus())) {
            t.setStatus("paused");
            syncTaskMapper.updateById(t);
            binlogClientManager.reload();
        }
        jdbcTemplate.update("DELETE FROM sync_checkpoint WHERE task_id = ?", id);
        syncTaskMapper.deleteById(id);
    }

    @Override
    public SyncTaskVO start(String id) {
        SyncTask t = getOrThrow(id);
        if (t.getBaselineBinlogFile() == null || t.getBaselineBinlogPos() == null) {
            throw new BusinessException(ResultCode.ERROR, "该同步任务没有基线位点，请删除后选择新的全量脱敏任务");
        }
        t.setStatus("running");
        t.setLastError(null);
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setUpdateDate(now());
        syncTaskMapper.updateById(t);
        binlogClientManager.reload();
        return toVO(t);
    }

    @Override
    public SyncTaskVO stop(String id) {
        SyncTask t = getOrThrow(id);
        t.setStatus("paused");
        t.setUpdateBy(SecurityUtil.getUsername());
        t.setUpdateDate(now());
        syncTaskMapper.updateById(t);
        binlogClientManager.reload();
        return toVO(t);
    }

    /** 基线必须是已成功完成、且记录了全量开始前 binlog 位点的 target 模式任务。 */
    private MaskTask loadBaseline(String maskTaskId) {
        MaskTask mask = maskTaskMapper.selectById(maskTaskId);
        if (mask == null) {
            throw new BusinessException(ResultCode.ERROR, "基线脱敏任务不存在");
        }
        if (!"target".equalsIgnoreCase(mask.getMaskMode())) {
            throw new BusinessException(ResultCode.ERROR, "只能选择 target 模式的全量脱敏任务");
        }
        if (!"success".equals(mask.getStatus())) {
            throw new BusinessException(ResultCode.ERROR, "请选择已成功完成的全量脱敏任务");
        }
        if (mask.getBinlogFile() == null || mask.getBinlogPos() == null) {
            throw new BusinessException(ResultCode.ERROR,
                    "该脱敏任务没有记录基线 binlog 位点，请重新执行一次全量脱敏（需要配置 cdc 复制账号）");
        }
        return mask;
    }

    private SyncTask getOrThrow(String id) {
        SyncTask t = syncTaskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException(ResultCode.ERROR, "同步任务不存在");
        }
        return t;
    }

    private SyncTaskVO toVO(SyncTask t) {
        SyncTaskVO vo = new SyncTaskVO();
        vo.setId(t.getId());
        vo.setTenantId(t.getTenantId());
        vo.setName(t.getName());
        vo.setSourceId(t.getSourceId());
        vo.setSourceTable(t.getSourceTable());
        vo.setTargetDb(t.getTargetDb());
        vo.setTargetTable(t.getTargetTable());
        vo.setMaskTaskId(t.getMaskTaskId());
        vo.setBaselineBinlogFile(t.getBaselineBinlogFile());
        vo.setBaselineBinlogPos(t.getBaselineBinlogPos());
        vo.setFieldRules(readJson(t.getFieldRules()));
        vo.setStatus(t.getStatus());
        vo.setBinlogFile(t.getBinlogFile());
        vo.setBinlogPos(t.getBinlogPos());
        vo.setLastEventAt(t.getLastEventAt());
        vo.setLastError(t.getLastError());
        vo.setCreateDate(t.getCreateDate());
        vo.setUpdateDate(t.getUpdateDate());
        return vo;
    }

    private List<MaskFieldRule> readJson(String json) {
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<MaskFieldRule>>() {
            });
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }

    private String blankToDefault(String v, String def) {
        return v == null || v.isBlank() ? def : v.trim();
    }
}