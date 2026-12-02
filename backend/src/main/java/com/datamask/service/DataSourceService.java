package com.datamask.service;

import com.datamask.domain.vo.resp.DataSourceVO;
import com.datamask.domain.vo.resp.SampleResultVO;
import com.datamask.domain.vo.resp.TableMetadataVO;
import com.datamask.domain.vo.resp.TestResultVO;
import com.datamask.dto.DataSourceDTO;

import java.util.List;

/**
 * 数据源服务：连接信息 CRUD + 连接测试 + 元数据读取 + 抽样。
 */
public interface DataSourceService {

    List<DataSourceVO> list();

    DataSourceVO create(DataSourceDTO dto);

    DataSourceVO update(String id, DataSourceDTO dto);

    void delete(String id);

    /** 测试已保存的数据源连接，并回写 status */
    TestResultVO test(String id);

    /** 测试未保存的连接配置（表单里的「测试连接」） */
    TestResultVO testConfig(DataSourceDTO dto);

    /** 异步读取外部库元数据并缓存到本地（ds_table / ds_column）；立即返回，后台线程池执行 */
    void syncMetadata(String id);

    /** 返回本地缓存的表元数据（支持关键字搜索 + 排序） */
    List<TableMetadataVO> listTables(String id, String keyword, String sortBy, String sortOrder);

    /** 抽样：读取表的前 N 行 */
    SampleResultVO sample(String id, String tableName, Integer limit);
}
