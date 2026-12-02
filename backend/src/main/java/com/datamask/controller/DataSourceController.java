package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.DataSourceVO;
import com.datamask.domain.vo.resp.SampleResultVO;
import com.datamask.domain.vo.resp.TableMetadataVO;
import com.datamask.domain.vo.resp.TestResultVO;
import com.datamask.dto.DataSourceDTO;
import com.datamask.security.RequirePermission;
import com.datamask.service.DataSourceService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据源管理接口：连接信息 CRUD、连接测试、元数据读取、抽样。
 */
@RestController
@RequestMapping("/datasources")
@Tag(name = "数据源管理", description = "数据源增删改查、连接测试、元数据读取与抽样")
public class DataSourceController {

    @Resource
    private DataSourceService dataSourceService;

    @RequirePermission("datasource:list")
    @Operation(summary = "数据源列表")
    @GetMapping
    public Result<List<DataSourceVO>> list() {
        return Result.success(dataSourceService.list());
    }

    @RequirePermission("datasource:add")
    @Operation(summary = "新增数据源")
    @PostMapping
    public Result<DataSourceVO> create(@Valid @RequestBody DataSourceDTO dto) {
        return Result.success("创建成功", dataSourceService.create(dto));
    }

    @RequirePermission("datasource:edit")
    @Operation(summary = "更新数据源")
    @PutMapping("/{id}")
    public Result<DataSourceVO> update(@PathVariable String id, @Valid @RequestBody DataSourceDTO dto) {
        return Result.success("更新成功", dataSourceService.update(id, dto));
    }

    @RequirePermission("datasource:delete")
    @Operation(summary = "删除数据源")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        dataSourceService.delete(id);
        return Result.success("删除成功");
    }

    @RequirePermission("datasource:list")
    @Operation(summary = "测试已保存数据源的连接")
    @PostMapping("/{id}/test")
    public Result<TestResultVO> test(@PathVariable String id) {
        return Result.success(dataSourceService.test(id));
    }

    @RequirePermission("datasource:list")
    @Operation(summary = "测试未保存的连接配置")
    @PostMapping("/test")
    public Result<TestResultVO> testConfig(@RequestBody DataSourceDTO dto) {
        return Result.success(dataSourceService.testConfig(dto));
    }

    @RequirePermission("datasource:edit")
    @Operation(summary = "异步读取外部库元数据并缓存（立即返回，后台线程池执行）")
    @PostMapping("/{id}/sync")
    public Result<Void> sync(@PathVariable String id) {
        dataSourceService.syncMetadata(id);
        return Result.success("已开始读取元数据");
    }

    @RequirePermission("datasource:list")
    @Operation(summary = "查询缓存的表元数据（支持关键字搜索 + 排序）")
    @GetMapping("/{id}/tables")
    public Result<List<TableMetadataVO>> tables(@PathVariable String id,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String sortBy,
                                                @RequestParam(required = false) String sortOrder) {
        return Result.success(dataSourceService.listTables(id, keyword, sortBy, sortOrder));
    }

    @RequirePermission("datasource:list")
    @Operation(summary = "抽样数据")
    @GetMapping("/{id}/tables/{tableName}/sample")
    public Result<SampleResultVO> sample(@PathVariable String id,
                                         @PathVariable String tableName,
                                         @RequestParam(defaultValue = "20") Integer limit) {
        return Result.success(dataSourceService.sample(id, tableName, limit));
    }
}
