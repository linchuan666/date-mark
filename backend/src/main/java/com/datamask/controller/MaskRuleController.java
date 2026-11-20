package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.MaskRuleVO;
import com.datamask.dto.MaskRuleDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.MaskRuleService;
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
 * 脱敏规则接口。
 */
@RestController
@RequestMapping("/mask-rules")
@Tag(name = "脱敏规则", description = "脱敏规则增删改查")
public class MaskRuleController {

    @Resource
    private MaskRuleService maskRuleService;

    @RequirePermission("mask:rule:list")
    @Operation(summary = "脱敏规则列表")
    @GetMapping
    public Result<List<MaskRuleVO>> list() {
        return Result.success(maskRuleService.list());
    }

    @RequirePermission("mask:rule:add")
    @Operation(summary = "新增自定义脱敏规则")
    @PostMapping
    public Result<MaskRuleVO> create(@Valid @RequestBody MaskRuleDTO dto) {
        return Result.success("创建成功", maskRuleService.create(dto));
    }

    @RequirePermission("mask:rule:edit")
    @Operation(summary = "更新脱敏规则")
    @PutMapping("/{id}")
    public Result<MaskRuleVO> update(@PathVariable String id, @RequestBody MaskRuleDTO dto) {
        return Result.success("更新成功", maskRuleService.update(id, dto));
    }

    @RequirePermission("mask:rule:delete")
    @Operation(summary = "删除脱敏规则")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        maskRuleService.delete(id);
        return Result.success("删除成功");
    }
}
