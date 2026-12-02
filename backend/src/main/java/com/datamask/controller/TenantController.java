package com.datamask.controller;

import com.datamask.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 租户接口。
 * TODO(M1): 当前返回一个写死的默认租户，保证登录页可用；后续改为从 tenant 表读取。
 */
@RestController
@RequestMapping("/tenants")
@Tag(name = "租户管理", description = "租户相关接口")
public class TenantController {

    @GetMapping
    @Operation(summary = "租户列表")
    public Result<List<Map<String, Object>>> list() {
        Map<String, Object> t1 = Map.of(
                "id", "t1",
                "name", "默认租户",
                "industry", "通用"
        );
        return Result.success(List.of(t1));
    }
}
