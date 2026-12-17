package com.hotel.inventory.support;

import com.hotel.common.enums.ItemCategoryKind;
import com.hotel.common.exception.BizException;
import org.springframework.util.StringUtils;

/**
 * Built-in item categories plus normalized custom categories.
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
        if (value.length() > 32 || value.contains("/") || value.contains("\\")) {
            throw new BizException("自定义分类最多 32 字，不能包含斜线");
        }
        return "CUSTOM";
    }

    public static String displayName(String kind, String customName) {
        if ("KITCHEN".equals(kind)) return "食材厨房";
        if ("OFFICE".equals(kind)) return "办公用品";
        if ("CUSTOM".equals(kind)) return customName;
        return customName == null || customName.isBlank() ? kind : customName;
    }
}
