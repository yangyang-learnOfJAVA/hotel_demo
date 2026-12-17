package com.hotel.inventory.check.service;

import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.check.domain.CheckCreateRequest;
import com.hotel.inventory.check.domain.CheckQuery;
import com.hotel.inventory.check.domain.InvCheck;
import com.hotel.inventory.check.domain.InvCheckLine;

import java.util.List;

public interface CheckService {

    /** 只接受贵重品。账面取当前库存，差额 = 实盘 - 账面，不回写库存。 */
    InvCheck create(CheckCreateRequest request);

    PageResult<InvCheck> page(CheckQuery query);

    InvCheck detail(Long id);

    /** checkId 为空时取最近一次盘点单。 */
    List<InvCheckLine> listDiff(Long checkId);
}
