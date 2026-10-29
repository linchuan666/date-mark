package com.datamask.entity;

import lombok.Data;

/** 表字段信息。sensitive 为命中的敏感类型，非敏感列为 null。 */
@Data
public class ColumnInfo {

    private String name;
    private String type;
    private String sensitive;
}
