package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 连接测试结果。
 */
@Data
public class TestResultVO {

    private boolean success;
    private String message;
}
