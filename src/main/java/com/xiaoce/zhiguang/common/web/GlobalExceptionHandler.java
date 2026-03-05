package com.xiaoce.zhiguang.common.web;

import com.xiaoce.zhiguang.common.exception.BusinessException;
import com.xiaoce.zhiguang.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import javax.validation.ConstraintViolationException;
import java.net.ConnectException;
import java.util.HashMap;
import java.util.Map;

/**
 * 全局异常处理器
 * 使用@Slf4j注解提供日志功能
 * 使用@RestControllerAdvice注解标记这个类是负责处理全局异常的，而且处理完要返回JSON给前端
 */
@Slf4j
@RestControllerAdvice //标记这个类是负责处理全局异常的，而且处理完要返回 JSON 给前端。”
public class GlobalExceptionHandler {
    /**
     * 业务异常统一返回：HTTP 400。
     *
     * @param exception 业务异常，包含错误码与消息。
     * @return 响应体：code/message。
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Map<String, Object>>  handleBusiness(BusinessException exception) {
        HashMap<String, Object> body = new HashMap<>();
        body.put("code", exception.getErrorCode().getCode());
        body.put("message", exception.getMessage());
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * 处理方法参数验证异常的方法
     * 当请求参数不满足验证条件时，此方法会被调用
     * 针对java对象
     * @param exception 方法参数验证异常对象
     * @return 返回包含错误信息和状态码的ResponseEntity
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        // 从异常对象中获取验证错误信息
        String message = exception.getBindingResult().getFieldErrors().stream() // 1. 拿到所有的错误
                .findFirst()                             // 2. 只拿第一个
                .map(FieldError::getDefaultMessage)      // 3. 提取错误提示文字
                .orElse(ErrorCode.BAD_REQUEST.getDefaultMessage()); // 4. 兜底
        // 构造返回的错误信息体
        HashMap<String, Object> body = new HashMap<>();
        body.put("code", ErrorCode.BAD_REQUEST.getCode());  // 设置错误码
        body.put("message", message);                       // 设置错误消息
        // 返回带有400状态码的错误响应
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }
    /**
     * 约束校验失败（如 @Validated 参数）统一返回：HTTP 400。
     * 针对某一个参数
     * @param exception 参数约束异常。
     * @return 响应体：code/message。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraintViolation(ConstraintViolationException exception) {
        // 构造返回的错误信息体
        HashMap<String, Object> body = new HashMap<>();
        body.put("code", ErrorCode.BAD_REQUEST.getCode());  // 设置错误码
        body.put("message", exception.getMessage());                       // 设置错误消息
        // 返回带有400状态码的错误响应
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    /**
     * 未处理异常统一返回：HTTP 500。
     * 记录错误日志并返回通用提示。
     *
     * @param exception 未捕获的异常。
     * @return 响应体：code/message。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneric(Exception exception) {
        log.error("Unhandled exception", exception);
        Map<String, Object> body = new HashMap<>();
        body.put("code", "INTERNAL_ERROR");
        body.put("message", "服务异常，请稍后重试");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

}



