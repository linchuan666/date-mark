package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.MenuVO;
import com.datamask.security.RequirePermission;
import com.datamask.service.PermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 菜单接口：给“角色授权”界面提供完整菜单树（含 F 按钮）。
 */
@RequestMapping("/menus")
@RestController
@Tag(name = "菜单管理", description = "菜单树查询（角色授权用）")
public class MenuController {

    @Resource
    private PermissionService permissionService;

    @RequirePermission("system:role:list")
    @Operation(summary = "全部菜单树（含按钮）")
    @GetMapping("/tree")
    public Result<List<MenuVO>> tree() {
        return Result.success(permissionService.getAllMenus());
    }
}
