package com.datamask.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.Result;
import com.datamask.entity.DataSource;
import com.datamask.mapper.DataSourceMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/datasources")
public class DataSourceController {

    private final DataSourceMapper dataSourceMapper;

    public DataSourceController(DataSourceMapper dataSourceMapper) {
        this.dataSourceMapper = dataSourceMapper;
    }

    @GetMapping
    public Result<List<DataSource>> list(@RequestParam(required = false) String tenantId) {
        List<DataSource> list = tenantId == null
                ? dataSourceMapper.selectList(null)
                : dataSourceMapper.selectList(
                        new LambdaQueryWrapper<DataSource>().eq(DataSource::getTenantId, tenantId));
        return Result.ok(list);
    }

    @PostMapping
    public Result<DataSource> create(@RequestBody DataSource ds) {
        dataSourceMapper.insert(ds);
        return Result.ok(ds);
    }

    @PutMapping("/{id}")
    public Result<DataSource> update(@PathVariable String id, @RequestBody DataSource ds) {
        ds.setId(id);
        dataSourceMapper.updateById(ds);
        return Result.ok(dataSourceMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        dataSourceMapper.deleteById(id);
        return Result.ok();
    }
}
