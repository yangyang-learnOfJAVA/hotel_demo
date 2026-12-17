package com.hotel.inventory.support;

import com.hotel.common.exception.BizException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 数量统一保留 3 位小数，与台账 DECIMAL(18,3) 一致。
 */
public final class Qtys {

    private static final int SCALE = 3;

    private Qtys() {
    }

    public static BigDecimal positive(BigDecimal raw, String label) {
        BigDecimal value = required(raw, label);
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(label + "必须大于 0");
        }
        return value;
    }

    /** 允许 0，不允许空和负数。 */
    public static BigDecimal notNegative(BigDecimal raw, String label) {
        BigDecimal value = required(raw, label);
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException(label + "不能为负");
        }
        return value;
    }

    /** 空视为 0。 */
    public static BigDecimal zeroIfNull(BigDecimal raw, String label) {
        if (raw == null) {
            return BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        }
        return notNegative(raw, label);
    }

    public static BigDecimal zero(BigDecimal raw) {
        return raw == null ? BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP) : raw;
    }

    private static BigDecimal required(BigDecimal raw, String label) {
        if (raw == null) {
            throw new BizException(label + "不能为空");
        }
        return raw.setScale(SCALE, RoundingMode.HALF_UP);
    }
}
