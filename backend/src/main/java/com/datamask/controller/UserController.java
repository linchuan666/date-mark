package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.UserVO;
import com.datamask.dto.ResetPasswordDTO;
import com.datamask.dto.UserDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.UserService;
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
 * 用户管理接口。
 * <p>
 * 每个接口都用 {@link RequirePermission} 声明所需权限串（sys_menu.perms），
 * 由 JwtInterceptor 在进入方法前校验；admin 角色（role_key=admin）自动放行。
 */
@RequestMapping("/users")
@RestController
@Tag(name = "用户管理", description = "系统用户增删改查与角色分配、重置密码")
public class UserController {

    @Resource
    private UserService userService;

    @RequirePermission("system:user:list")
    @Operation(summary = "用户列表")
    @GetMapping
    public Result<List<UserVO>> list() {
        return Result.success(userService.list());
    }

    @RequirePermission("system:user:add")
    @Operation(summary = "新增用户")
    @PostMapping
    public Result<UserVO> create(@Valid @RequestBody UserDTO dto) {
        return Result.success("创建成功", userService.create(dto));
    }

    @RequirePermission("system:user:edit")
    @Operation(summary = "更新用户（显示名 + 角色）")
    @PutMapping("/{id}")
    public Result<UserVO> update(@PathVariable String id, @Valid @RequestBody UserDTO dto) {
        return Result.success("更新成功", userService.update(id, dto));
    }

    @RequirePermission("system:user:delete")
    @Operation(summary = "删除用户")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        userService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("system:user:resetPwd")
    @Operation(summary = "重置密码")
    @PutMapping("/{id}/password")
    public Result<Void> resetPassword(@PathVariable String id, @Valid @RequestBody ResetPasswordDTO dto) {
        userService.resetPassword(id, dto.getPassword());
        return Result.success("密码已重置");
    }
}
