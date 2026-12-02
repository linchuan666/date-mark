package com.datamask.exception;

import com.datamask.common.Result;
import com.datamask.common.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理：把各类异常统一转成 Result 返回，避免前端拿到一堆不友好的堆栈。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    /** 业务异常：直接返回业务方定义好的 code + message */
    @ExceptionHandler(BusinessException.class)
    public Result<Void> handleBusiness(BusinessException e) {
        return Result.error(e.getCode(), e.getMessage());
    }

    /** 参数校验失败（@Valid）：取第一条错误信息返回 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValidation(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse(ResultCode.VALIDATE_FAILED.getMessage());
        return Result.error(ResultCode.VALIDATE_FAILED.getCode(), message);
    }

    /** 兜底：其他未预期异常 */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleException(Exception e) {
        log.error("系统异常", e);
        return Result.error(ResultCode.ERROR.getCode(), "系统错误，请稍后重试");
    }
}
