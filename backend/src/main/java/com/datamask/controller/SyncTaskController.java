package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.SyncTaskVO;
import com.datamask.dto.SyncTaskDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.SyncTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 实时同步任务接口。
 */
@RestController
@RequestMapping("/sync-tasks")
@Tag(name = "实时同步", description = "基于 binlog 的源表到目标表实时同步")
public class SyncTaskController {

    @Resource
    private SyncTaskService syncTaskService;

    @RequirePermission("sync:task:list")
    @Operation(summary = "同步任务列表")
    @GetMapping
    public Result<List<SyncTaskVO>> list() {
        return Result.success(syncTaskService.list());
    }

    @RequirePermission("sync:task:add")
    @Operation(summary = "创建同步任务（默认暂停）")
    @PostMapping
    public Result<SyncTaskVO> create(@Valid @RequestBody SyncTaskDTO dto) {
        return Result.success("创建成功", syncTaskService.create(dto));
    }

    @RequirePermission("sync:task:edit")
    @Operation(summary = "修改同步任务")
    @PutMapping("/{id}")
    public Result<SyncTaskVO> update(@PathVariable String id, @Valid @RequestBody SyncTaskDTO dto) {
        return Result.success("修改成功", syncTaskService.update(id, dto));
    }

    @RequirePermission("sync:task:delete")
    @Operation(summary = "删除同步任务")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        syncTaskService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("sync:task:start")
    @Operation(summary = "启动同步任务")
    @PostMapping("/{id}/start")
    public Result<SyncTaskVO> start(@PathVariable String id) {
        return Result.success("已启动", syncTaskService.start(id));
    }

    @RequirePermission("sync:task:start")
    @Operation(summary = "停止同步任务")
    @PostMapping("/{id}/stop")
    public Result<SyncTaskVO> stop(@PathVariable String id) {
        return Result.success("已停止", syncTaskService.stop(id));
    }
}