package com.hotel.common.exception;

import com.hotel.common.constant.HttpStatus;
import lombok.Getter;

@Getter
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(HttpStatus.ERROR, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }
}
