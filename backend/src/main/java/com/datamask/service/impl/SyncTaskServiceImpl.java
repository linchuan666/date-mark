package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.DsDatasource;
import com.datamask.domain.po.SyncTask;
import com.datamask.domain.vo.resp.SyncTaskVO;
import com.datamask.dto.MaskFieldRule;
import com.datamask.dto.SyncTaskDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.DsDatasourceMapper;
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
import java.util.regex.Pattern;

@Slf4j
@Service
public class SyncTaskServiceImpl implements SyncTaskService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern SAFE_NAME = Pattern.compile("^[A-Za-z0-9_]+$");

    @Resource
    private SyncTaskMapper syncTaskMapper;
    @Resource
    private DsDatasourceMapper dsDatasourceMapper;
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
        DsDatasource ds = dsDatasourceMapper.selectById(dto.getSourceId());
        if (ds == null) {
            throw new BusinessException(ResultCode.ERROR, "数据源不存在");
        }
        validateNames(dto, ds);
        SyncTask t = new SyncTask();
        t.setTenantId(blankToDefault(dto.getTenantId(), "t1"));
        t.setName(dto.getName().trim());
        t.setSourceId(dto.getSourceId());
        t.setSourceTable(dto.getSourceTable().trim());
        t.setTargetDb(blankToDefault(dto.getTargetDb(), ds.getDbName()));
        t.setTargetTable(dto.getTargetTable().trim());
        t.setFieldRules(writeJson(dto.getFieldRules()));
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
        DsDatasource ds = dsDatasourceMapper.selectById(dto.getSourceId());
        if (ds == null) {
            throw new BusinessException(ResultCode.ERROR, "数据源不存在");
        }
        validateNames(dto, ds);
        t.setName(dto.getName().trim());
        t.setSourceId(dto.getSourceId());
        t.setSourceTable(dto.getSourceTable().trim());
        t.setTargetDb(blankToDefault(dto.getTargetDb(), ds.getDbName()));
        t.setTargetTable(dto.getTargetTable().trim());
        t.setFieldRules(writeJson(dto.getFieldRules()));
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

    private void validateNames(SyncTaskDTO dto, DsDatasource ds) {
        String sourceTable = dto.getSourceTable() == null ? "" : dto.getSourceTable().trim();
        String targetTable = dto.getTargetTable() == null ? "" : dto.getTargetTable().trim();
        String targetDb = blankToDefault(dto.getTargetDb(), ds.getDbName());
        if (!SAFE_NAME.matcher(sourceTable).matches() || !SAFE_NAME.matcher(targetTable).matches()
                || !SAFE_NAME.matcher(targetDb).matches()) {
            throw new BusinessException(ResultCode.ERROR, "库名/表名只能包含字母、数字、下划线");
        }
        if (targetDb.equalsIgnoreCase(ds.getDbName()) && targetTable.equalsIgnoreCase(sourceTable)) {
            throw new BusinessException(ResultCode.ERROR, "目标表不能与源表相同");
        }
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

    private String writeJson(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("序列化字段规则失败：" + e.getMessage(), e);
        }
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