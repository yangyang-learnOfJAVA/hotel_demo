package com.hotel.inventory.apply;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.apply.domain.ApplyCreateRequest;
import com.hotel.inventory.apply.domain.ApplyQuery;
import com.hotel.inventory.apply.domain.ApplyReviewDecision;
import com.hotel.inventory.apply.domain.InvApply;
import com.hotel.inventory.apply.service.ApplyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用品申领备案与审批入口。所有已登录员工可发起，
 * 管理员初审 → 采购复核，终审通过后才扣库存。
 */
@RestController
@RequestMapping("/api/inventory/applies")
@RequiredArgsConstructor
public class StockApplyController {

    private final ApplyService applyService;

    @GetMapping
    public R<PageResult<InvApply>> page(ApplyQuery query) {
        return R.ok(applyService.page(query));
    }

    @GetMapping("/{id}")
    public R<InvApply> detail(@PathVariable Long id) {
        return R.ok(applyService.detail(id));
    }

    @PostMapping
    public R<InvApply> create(@Valid @RequestBody ApplyCreateRequest request) {
        return R.ok(applyService.create(request));
    }

    @PatchMapping("/{id}/approval")
    public R<InvApply> review(@PathVariable Long id, @RequestBody ApplyReviewDecision request) {
        return R.ok(applyService.review(id, request));
    }
}
