package com.datamask.domain.vo.resp;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 菜单树节点 VO，返回给前端渲染侧边栏。
 * <p>
 * 顶层是 M（目录），children 里是 C（菜单）。前端据此动态生成侧边栏分组与菜单项。
 */
@Data
@Builder
public class MenuVO {

    /** 菜单 id */
    private Long id;

    /** 菜单名称（目录名或菜单名） */
    private String name;

    /** 路由地址，如 /datasources（目录为 null） */
    private String path;

    /** 前端组件名，如 DataSourcesView（目录为 null） */
    private String component;

    /** 菜单类型：M / C */
    private String menuType;

    /** 子菜单 */
    private List<MenuVO> children;
}
