package com.hotel.inventory.support;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 业务单号：前缀 + yyyyMMddHHmmss + 4 位随机数。
 */
public final class BizNos {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private BizNos() {
    }

    public static String next(String prefix) {
        int rand = ThreadLocalRandom.current().nextInt(1000, 10000);
        return prefix + LocalDateTime.now().format(FMT) + rand;
    }
}
