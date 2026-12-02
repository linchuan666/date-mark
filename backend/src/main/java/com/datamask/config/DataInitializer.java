package com.datamask.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.domain.po.SysRole;
import com.datamask.domain.po.SysUser;
import com.datamask.domain.po.SysUserRole;
import com.datamask.mapper.SysRoleMapper;
import com.datamask.mapper.SysUserMapper;
import com.datamask.mapper.SysUserRoleMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 启动时初始化：确保 admin 账号存在，并给 admin 分配超级管理员角色（幂等）。
 * <p>
 * 密码用 BCrypt 加密后入库；角色/菜单的静态数据在 sql/init.sql 里维护。
 */
@Slf4j
@Component
public class DataInitializer implements CommandLineRunner {

    @Resource
    private SysUserMapper sysUserMapper;

    @Resource
    private SysRoleMapper sysRoleMapper;

    @Resource
    private SysUserRoleMapper sysUserRoleMapper;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        try {
            // 1. 确保 admin 用户存在（不存在则创建，密码 BCrypt 加密）
            SysUser admin = sysUserMapper.selectUserByUsername("admin");
            if (admin == null) {
                admin = new SysUser();
                admin.setUserName("admin");
                admin.setPassword(passwordEncoder.encode("admin123"));
                admin.setDisplayName("系统管理员");
                sysUserMapper.insert(admin);
                log.info("已初始化管理员账号：admin / admin123");
            }

            // 2. 确保 admin 拥有超级管理员角色（role_key = 'admin'，由 init.sql 预置）
            SysRole adminRole = sysRoleMapper.selectOne(
                    new LambdaQueryWrapper<SysRole>().eq(SysRole::getRoleKey, "admin"));
            if (adminRole != null) {
                Long cnt = sysUserRoleMapper.selectCount(
                        new LambdaQueryWrapper<SysUserRole>()
                                .eq(SysUserRole::getUserId, admin.getId())
                                .eq(SysUserRole::getRoleId, adminRole.getRoleId()));
                if (cnt == null || cnt == 0) {
                    sysUserRoleMapper.insertIgnore(admin.getId(), adminRole.getRoleId());
                    log.info("已为 admin 分配超级管理员角色");
                }
            } else {
                log.warn("未找到 role_key='admin' 的角色，请先执行 sql/init.sql 初始化角色数据");
            }
        } catch (Exception e) {
            // 数据库未就绪时不阻塞启动，登录时会给出明确报错
            log.warn("初始化管理员失败（数据库未就绪？请先执行 sql/init.sql）：{}", e.getMessage());
        }
    }
}
