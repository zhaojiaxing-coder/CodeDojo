package com.codedojo.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBiz(BizException e) {
        return ResponseEntity.status(e.httpStatus)
                .body(Result.error(e.code, e.getMessage()));
    }

    /**
     * 方法级安全（{@code @PreAuthorize}）拒绝时抛的是 Spring Security 的
     * {@code AccessDeniedException}，它不经过 {@code BizException} 那条路——
     * 没有这个 handler 会掉进下面的兜底变成 500「服务器内部错误」，
     * 把「你没这个权限」谎报成平台故障。这里回成与 {@code SecurityUtil} 时代一致的
     * 403 + FORBIDDEN 业务码，前端契约不变。
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDenied(AccessDeniedException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(ErrorCode.FORBIDDEN.code, ErrorCode.FORBIDDEN.message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidation(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError == null ? "参数校验失败" : fieldError.getDefaultMessage();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.error(ErrorCode.INVALID_PARAM.code, message));
    }

    /**
     * 路由不存在要如实回 404，不能被下面那个兜底 handler 吞成 500
     * （NoResourceFoundException 也是 Exception）。
     */
    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<Result<Void>> handleNotFound(Exception e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(ErrorCode.NOT_FOUND.code, ErrorCode.NOT_FOUND.message));
    }

    /**
     * 未预期异常：细节（SQL、文件路径、内网地址）只写日志，回给客户端固定文案，
     * 避免把内部实现暴露给调用方。
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleOther(Exception e) {
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(ErrorCode.SYSTEM_ERROR.code, ErrorCode.SYSTEM_ERROR.message));
    }
}
