package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.po.DiscRule;
import com.datamask.dto.DiscoveryRuleDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.DiscoveryRuleService;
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
 * 发现规则接口。
 */
@RestController
@RequestMapping("/discovery-rules")
@Tag(name = "发现规则", description = "敏感数据发现规则增删改查")
public class DiscoveryRuleController {

    @Resource
    private DiscoveryRuleService discoveryRuleService;

    @RequirePermission("discovery:rule:list")
    @Operation(summary = "发现规则列表")
    @GetMapping
    public Result<List<DiscRule>> list() {
        return Result.success(discoveryRuleService.list());
    }

    @RequirePermission("discovery:rule:add")
    @Operation(summary = "新增自定义规则")
    @PostMapping
    public Result<DiscRule> create(@Valid @RequestBody DiscoveryRuleDTO dto) {
        return Result.success("创建成功", discoveryRuleService.create(dto));
    }

    @RequirePermission("discovery:rule:edit")
    @Operation(summary = "更新规则")
    @PutMapping("/{id}")
    public Result<DiscRule> update(@PathVariable String id, @RequestBody DiscoveryRuleDTO dto) {
        return Result.success("更新成功", discoveryRuleService.update(id, dto));
    }

    @RequirePermission("discovery:rule:delete")
    @Operation(summary = "删除规则")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        discoveryRuleService.delete(id);
        return Result.success("删除成功");
    }
}
