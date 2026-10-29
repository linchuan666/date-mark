package com.datamask.entity;

import lombok.Data;

import java.util.List;

/** 数据源下的表结构（嵌套在 data_source.tables JSON 里）。 */
@Data
public class TableInfo {

    private String id;
    private String name;
    private String comment;
    private Long rows;
    private List<ColumnInfo> columns;
}
