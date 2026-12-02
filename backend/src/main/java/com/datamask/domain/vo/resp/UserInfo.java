package com.datamask.domain.vo.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Set;

@Data
@Builder
@Schema(description = "登录用户信息")
public class UserInfo {

    @Schema(description = "用户id")
    private String id;

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "显示名称")
    private String displayName;

    @Schema(description = "主角色标识（如 admin，用于顶栏展示）")
    private String role;

    @Schema(description = "角色标识集合")
    private List<String> roles;

    @Schema(description = "权限串集合（按钮/接口级，如 datasource:add）")
    private Set<String> permissions;

    @Schema(description = "可访问的菜单树（用于前端侧边栏动态渲染）")
    private List<MenuVO> menus;
}
