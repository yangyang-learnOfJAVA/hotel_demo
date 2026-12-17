package com.hotel.common.constant;

/**
 * 跨模块常量。业务枚举放到各业务模块，不要堆在这里。
 */
public final class Constants {

    private Constants() {
    }

    public static final String UTF8 = "UTF-8";
    public static final String API_PREFIX = "/api";
    /** 斤与公斤：1 公斤 = 2 斤（需求已确认） */
    public static final int JIN_PER_KILOGRAM = 2;
}
