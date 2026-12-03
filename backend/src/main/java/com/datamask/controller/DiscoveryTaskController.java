package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.DiscoveryTaskVO;
import com.datamask.domain.vo.resp.ExactCountResultVO;
import com.datamask.dto.DiscoveryTaskDTO;
import com.datamask.dto.ScheduleUpdateDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.DiscoveryTaskService;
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
 * 发现任务接口。
 */
@RestController
@RequestMapping("/discovery-tasks")
@Tag(name = "发现任务", description = "敏感数据发现任务增删查与触发")
public class DiscoveryTaskController {

    @Resource
    private DiscoveryTaskService discoveryTaskService;

    @RequirePermission("discovery:task:list")
    @Operation(summary = "发现任务列表")
    @GetMapping
    public Result<List<DiscoveryTaskVO>> list() {
        return Result.success(discoveryTaskService.list());
    }

    @RequirePermission("discovery:task:add")
    @Operation(summary = "创建发现任务（立即执行会同步完成并返回结果）")
    @PostMapping
    public Result<DiscoveryTaskVO> create(@Valid @RequestBody DiscoveryTaskDTO dto) {
        return Result.success("创建成功", discoveryTaskService.create(dto));
    }

    @RequirePermission("discovery:task:delete")
    @Operation(summary = "删除发现任务")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        discoveryTaskService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("discovery:task:trigger")
    @Operation(summary = "手动触发执行")
    @PostMapping("/{id}/trigger")
    public Result<DiscoveryTaskVO> trigger(@PathVariable String id) {
        return Result.success("执行完成", discoveryTaskService.trigger(id));
    }

    @RequirePermission("discovery:task:add")
    @Operation(summary = "重新设定执行计划（编辑定时任务）")
    @PutMapping("/{id}/schedule")
    public Result<DiscoveryTaskVO> updateSchedule(@PathVariable String id, @RequestBody ScheduleUpdateDTO dto) {
        return Result.success("已更新执行计划", discoveryTaskService.updateSchedule(id, dto));
    }

    @RequirePermission("discovery:task:list")
    @Operation(summary = "启动异步精确行数统计（每表最多 3 秒，超时回退估算）")
    @PostMapping("/{id}/exact-count")
    public Result<ExactCountResultVO> startExactCount(@PathVariable String id) {
        return Result.success(discoveryTaskService.startExactCount(id));
    }

    @RequirePermission("discovery:task:list")
    @Operation(summary = "查询精确行数统计状态")
    @GetMapping("/{id}/exact-count")
    public Result<ExactCountResultVO> getExactCount(@PathVariable String id) {
        return Result.success(discoveryTaskService.getExactCount(id));
    }
}
