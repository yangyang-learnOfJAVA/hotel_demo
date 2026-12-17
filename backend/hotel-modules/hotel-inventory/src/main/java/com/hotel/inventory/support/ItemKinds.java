package com.hotel.inventory.support;

import com.hotel.common.enums.ItemCategoryKind;
import com.hotel.common.exception.BizException;
import org.springframework.util.StringUtils;

/**
 * 种类只接受食材厨房 / KITCHEN、办公 / OFFICE。
 */
public final class ItemKinds {

    private ItemKinds() {
    }

    public static String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BizException("种类不能为空");
        }
        String value = raw.trim();
        if ("KITCHEN".equalsIgnoreCase(value) || value.contains("食材") || value.contains("厨房")) {
            return ItemCategoryKind.KITCHEN.getCode();
        }
        if ("OFFICE".equalsIgnoreCase(value) || value.contains("办公")) {
            return ItemCategoryKind.OFFICE.getCode();
        }
        throw new BizException("种类仅支持食材厨房/KITCHEN 或 办公/OFFICE");
    }
}
