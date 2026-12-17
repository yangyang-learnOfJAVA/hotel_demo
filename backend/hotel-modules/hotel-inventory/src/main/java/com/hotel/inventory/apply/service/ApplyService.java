package com.hotel.inventory.apply.service;

import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.apply.domain.ApplyCreateRequest;
import com.hotel.inventory.apply.domain.ApplyQuery;
import com.hotel.inventory.apply.domain.ApplyReviewDecision;
import com.hotel.inventory.apply.domain.InvApply;

public interface ApplyService {

    /** 所有登录员工可提交；进入管理员初审，终审通过时再整单校验库存并扣减。 */
    InvApply create(ApplyCreateRequest request);

    InvApply review(Long id, ApplyReviewDecision decision);

    PageResult<InvApply> page(ApplyQuery query);

    InvApply detail(Long id);
}
