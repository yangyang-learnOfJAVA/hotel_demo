package com.hotel.inventory.support;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;

/**
 * 分页参数与统一 PageResult 的转换。
 */
public final class Pages {

    private static final int MAX_SIZE = 200;

    private Pages() {
    }

    public static <T> Page<T> of(PageQuery query) {
        int num = query == null || query.getPageNum() == null || query.getPageNum() < 1 ? 1 : query.getPageNum();
        int size = query == null || query.getPageSize() == null || query.getPageSize() < 1
                ? 20 : Math.min(query.getPageSize(), MAX_SIZE);
        return new Page<>(num, size);
    }

    public static <T> PageResult<T> result(IPage<T> page) {
        return new PageResult<>(page.getTotal(), page.getRecords());
    }
}
