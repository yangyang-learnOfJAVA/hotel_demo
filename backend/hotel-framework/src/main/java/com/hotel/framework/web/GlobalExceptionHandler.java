package com.hotel.framework.web;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.R;
import com.hotel.common.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public R<Void> handleBiz(BizException e) {
        return R.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public R<Void> handleValid(BindException e) {
        String message = e.getBindingResult().getAllErrors().stream()
                .findFirst().map(error -> error.getDefaultMessage()).orElse(null);
        return R.fail(HttpStatus.BAD_REQUEST,
                message != null && message.matches("(?s).*\\p{IsHan}.*") ? message : "请检查必填项和填写格式");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public R<Void> handleInvalidRequest(Exception e) {
        return R.fail(HttpStatus.BAD_REQUEST, "请求参数缺失或格式有误，请检查后重试");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public R<Void> handleMissingUpload(MissingServletRequestPartException e) {
        return R.fail(HttpStatus.BAD_REQUEST, "请先选择要上传的文件");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public R<Void> handleLargeUpload(MaxUploadSizeExceededException e) {
        return R.fail(HttpStatus.BAD_REQUEST, "上传文件过大，请压缩文件或拆分后重试");
    }

    @ExceptionHandler(Exception.class)
    public R<Void> handleUnknown(Exception e) {
        log.error("unhandled error", e);
        return R.fail(HttpStatus.ERROR, "系统异常");
    }
}
