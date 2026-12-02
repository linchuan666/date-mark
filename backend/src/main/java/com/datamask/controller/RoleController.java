package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.po.SysRole;
import com.datamask.dto.RoleDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.RoleService;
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
 * 角色管理接口。
 */
@RequestMapping("/roles")
@RestController
@Tag(name = "角色管理", description = "角色增删改查与菜单授权")
public class RoleController {

    @Resource
    private RoleService roleService;

    @RequirePermission("system:role:list")
    @Operation(summary = "角色列表")
    @GetMapping
    public Result<List<SysRole>> list() {
        return Result.success(roleService.list());
    }

    @RequirePermission("system:role:add")
    @Operation(summary = "新增角色")
    @PostMapping
    public Result<SysRole> create(@Valid @RequestBody RoleDTO dto) {
        return Result.success("创建成功", roleService.create(dto));
    }

    @RequirePermission("system:role:edit")
    @Operation(summary = "更新角色")
    @PutMapping("/{id}")
    public Result<SysRole> update(@PathVariable Long id, @Valid @RequestBody RoleDTO dto) {
        return Result.success("更新成功", roleService.update(id, dto));
    }

    @RequirePermission("system:role:delete")
    @Operation(summary = "删除角色")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        roleService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("system:role:list")
    @Operation(summary = "查询角色已分配的菜单 id")
    @GetMapping("/{id}/menus")
    public Result<List<Long>> getMenuIds(@PathVariable Long id) {
        return Result.success(roleService.getMenuIds(id));
    }

    @RequirePermission("system:role:auth")
    @Operation(summary = "给角色分配菜单权限")
    @PutMapping("/{id}/menus")
    public Result<Void> assignMenus(@PathVariable Long id, @RequestBody List<Long> menuIds) {
        roleService.assignMenus(id, menuIds);
        return Result.success("授权成功");
    }
}
