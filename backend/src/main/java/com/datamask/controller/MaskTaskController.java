package com.datamask.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.Result;
import com.datamask.entity.MaskTask;
import com.datamask.mapper.MaskTaskMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/mask-tasks")
public class MaskTaskController {

    private final MaskTaskMapper maskTaskMapper;

    public MaskTaskController(MaskTaskMapper maskTaskMapper) {
        this.maskTaskMapper = maskTaskMapper;
    }

    @GetMapping
    public Result<List<MaskTask>> list(@RequestParam(required = false) String tenantId) {
        List<MaskTask> list = tenantId == null
                ? maskTaskMapper.selectList(null)
                : maskTaskMapper.selectList(
                        new LambdaQueryWrapper<MaskTask>().eq(MaskTask::getTenantId, tenantId));
        return Result.ok(list);
    }

    @GetMapping("/{id}")
    public Result<MaskTask> detail(@PathVariable String id) {
        return Result.ok(maskTaskMapper.selectById(id));
    }

    @PostMapping
    public Result<MaskTask> create(@RequestBody MaskTask task) {
        maskTaskMapper.insert(task);
        return Result.ok(task);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        maskTaskMapper.deleteById(id);
        return Result.ok();
    }
}
