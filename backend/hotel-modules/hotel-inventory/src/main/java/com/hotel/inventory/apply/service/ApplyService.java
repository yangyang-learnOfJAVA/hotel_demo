package com.hotel.inventory.apply.service;

import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.apply.domain.ApplyCreateRequest;
import com.hotel.inventory.apply.domain.ApplyQuery;
import com.hotel.inventory.apply.domain.ApplyReviewDecision;
import com.hotel.inventory.apply.domain.InvApply;

public interface ApplyService {

    /** 整单校验库存，任一不足则全部回滚。 */
    InvApply create(ApplyCreateRequest request);

    InvApply review(Long id, ApplyReviewDecision decision);

    PageResult<InvApply> page(ApplyQuery query);

    InvApply detail(Long id);
}
