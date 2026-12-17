package com.hotel.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 库存种类：食材/厨房物资 vs 办公用品。同一库存页用此字段筛选。
 */
@Getter
@RequiredArgsConstructor
public enum ItemCategoryKind {

    KITCHEN("KITCHEN", "食材/厨房物资"),
    OFFICE("OFFICE", "办公用品");

    private final String code;
    private final String label;
}
