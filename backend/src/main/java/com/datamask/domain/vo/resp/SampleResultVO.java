package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 抽样结果：列名 + 行数据。
 */
@Data
public class SampleResultVO {

    private String tableName;
    private List<String> columns;
    private List<Map<String, Object>> rows;
}
