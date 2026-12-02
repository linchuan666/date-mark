package com.datamask.exception;

import com.datamask.common.ResultCode;

/**
 * 业务异常：业务逻辑校验不通过时抛出，由 GlobalExceptionHandler 统一转成 Result。
 */
public class BusinessException extends RuntimeException {

    private final Integer code;

    public BusinessException(ResultCode resultCode) {
        this(resultCode.getCode(), resultCode.getMessage());
    }

    public BusinessException(ResultCode resultCode, String message) {
        this(resultCode.getCode(), message);
    }

    public BusinessException(Integer code, String message) {
        super(message);
        this.code = code;
    }

    public Integer getCode() {
        return code;
    }
}
