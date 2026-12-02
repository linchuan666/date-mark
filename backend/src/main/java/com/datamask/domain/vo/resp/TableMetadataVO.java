package com.datamask.domain.vo.resp;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 表元数据（含列）。
 */
@Data
public class TableMetadataVO {

    private String tableName;
    private String tableComment;
    private Long estimatedRows;
    private List<ColumnVO> columns = new ArrayList<>();
}
