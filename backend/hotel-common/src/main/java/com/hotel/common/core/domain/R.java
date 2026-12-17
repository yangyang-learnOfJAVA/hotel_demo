package com.hotel.common.core.domain;

import com.hotel.common.constant.HttpStatus;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统一接口返回。业务 Controller 只返回 R，不要直接写 Map。
 */
@Data
public class R<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private int code;
    private String msg;
    private T data;

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> ok(T data) {
        return of(HttpStatus.SUCCESS, "success", data);
    }

    public static <T> R<T> fail(String msg) {
        return of(HttpStatus.ERROR, msg, null);
    }

    public static <T> R<T> fail(int code, String msg) {
        return of(code, msg, null);
    }

    private static <T> R<T> of(int code, String msg, T data) {
        R<T> r = new R<>();
        r.setCode(code);
        r.setMsg(msg);
        r.setData(data);
        return r;
    }
}
