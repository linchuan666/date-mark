package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 发现结果明细：一个命中的敏感字段。
 */
@Data
public class DiscoveryHitVO {

    /** 表名 */
    private String table;

    /** 表注释 */
    private String tableComment;

    /** 列名 */
    private String column;

    /** 完整列类型，如 varchar(255) */
    private String columnType;

    /** 命中的敏感类型标识，如 phone / id_card / custom */
    private String sensitiveType;

    /** 命中的规则名称 */
    private String ruleName;
}
