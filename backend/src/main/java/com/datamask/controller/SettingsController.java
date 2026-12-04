package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.PerformanceConfigVO;
import com.datamask.dto.PerformanceConfigDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.ConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统设置：target 模式性能配置。
 */
@RestController
@RequestMapping("/settings")
@Tag(name = "系统设置", description = "脱敏性能配置")
public class SettingsController {

    @Resource
    private ConfigService configService;

    @RequirePermission("system:config:view")
    @Operation(summary = "获取性能配置")
    @GetMapping("/performance")
    public Result<PerformanceConfigVO> getPerformance() {
        return Result.success(configService.getPerformance());
    }

    @RequirePermission("system:config:edit")
    @Operation(summary = "更新性能配置")
    @PutMapping("/performance")
    public Result<PerformanceConfigVO> updatePerformance(@Valid @RequestBody PerformanceConfigDTO dto) {
        return Result.success("配置已更新，下一次任务生效", configService.updatePerformance(dto));
    }
}