package com.datamask.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.Result;
import com.datamask.entity.DiscoveryTask;
import com.datamask.mapper.DiscoveryTaskMapper;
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
@RequestMapping("/api/discovery-tasks")
public class DiscoveryTaskController {

    private final DiscoveryTaskMapper discoveryTaskMapper;

    public DiscoveryTaskController(DiscoveryTaskMapper discoveryTaskMapper) {
        this.discoveryTaskMapper = discoveryTaskMapper;
    }

    @GetMapping
    public Result<List<DiscoveryTask>> list(@RequestParam(required = false) String tenantId) {
        List<DiscoveryTask> list = tenantId == null
                ? discoveryTaskMapper.selectList(null)
                : discoveryTaskMapper.selectList(
                        new LambdaQueryWrapper<DiscoveryTask>().eq(DiscoveryTask::getTenantId, tenantId));
        return Result.ok(list);
    }

    @GetMapping("/{id}")
    public Result<DiscoveryTask> detail(@PathVariable String id) {
        return Result.ok(discoveryTaskMapper.selectById(id));
    }

    @PostMapping
    public Result<DiscoveryTask> create(@RequestBody DiscoveryTask task) {
        discoveryTaskMapper.insert(task);
        return Result.ok(task);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        discoveryTaskMapper.deleteById(id);
        return Result.ok();
    }
}
