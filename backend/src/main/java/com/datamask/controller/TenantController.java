package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.entity.Tenant;
import com.datamask.mapper.TenantMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

    private final TenantMapper tenantMapper;

    public TenantController(TenantMapper tenantMapper) {
        this.tenantMapper = tenantMapper;
    }

    @GetMapping
    public Result<List<Tenant>> list() {
        return Result.ok(tenantMapper.selectList(null));
    }
}
