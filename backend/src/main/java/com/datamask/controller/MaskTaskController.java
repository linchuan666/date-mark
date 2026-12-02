package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.MaskTaskVO;
import com.datamask.dto.MaskTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.MaskTaskService;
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
 * 脱敏任务接口。
 */
@RestController
@RequestMapping("/mask-tasks")
@Tag(name = "脱敏任务", description = "脱敏任务增删查")
public class MaskTaskController {

    @Resource
    private MaskTaskService maskTaskService;

    @RequirePermission("mask:task:list")
    @Operation(summary = "脱敏任务列表")
    @GetMapping
    public Result<List<MaskTaskVO>> list() {
        return Result.success(maskTaskService.list());
    }

    @RequirePermission("mask:task:list")
    @Operation(summary = "脱敏任务详情（轮询真实状态用）")
    @GetMapping("/{id}")
    public Result<MaskTaskVO> get(@PathVariable String id) {
        return Result.success(maskTaskService.get(id));
    }

    @RequirePermission("mask:task:add")
    @Operation(summary = "创建脱敏任务")
    @PostMapping
    public Result<MaskTaskVO> create(@Valid @RequestBody MaskTaskDTO dto) {
        return Result.success("创建成功", maskTaskService.create(dto));
    }

    @RequirePermission("mask:task:trigger")
    @Operation(summary = "手动触发脱敏任务")
    @PostMapping("/{id}/trigger")
    public Result<MaskTaskVO> trigger(@PathVariable String id) {
        return Result.success("已触发", maskTaskService.trigger(id));
    }

    @RequirePermission("mask:task:delete")
    @Operation(summary = "删除脱敏任务")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        maskTaskService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("mask:task:list")
    @Operation(summary = "待调度的定时任务列表（供外部调度器拉取）")
    @GetMapping("/due")
    public Result<List<MaskTaskVO>> due() {
        return Result.success(maskTaskService.due());
    }

    @RequirePermission("mask:task:trigger")
    @Operation(summary = "执行一次任务（供外部定时调度器在 cron 到期时调用）")
    @PostMapping("/{id}/run")
    public Result<MaskTaskVO> run(@PathVariable String id) {
        return Result.success("已执行", maskTaskService.run(id));
    }

    @RequirePermission("mask:task:add")
    @Operation(summary = "重新设定执行计划（编辑定时任务）")
    @PutMapping("/{id}/schedule")
    public Result<MaskTaskVO> updateSchedule(@PathVariable String id, @RequestBody ScheduleUpdateDTO dto) {
        return Result.success("已更新执行计划", maskTaskService.updateSchedule(id, dto));
    }
}
