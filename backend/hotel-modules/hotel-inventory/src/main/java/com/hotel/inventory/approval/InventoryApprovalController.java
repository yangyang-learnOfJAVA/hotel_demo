package com.hotel.inventory.approval;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.R;
import com.hotel.common.exception.BizException;
import com.hotel.inventory.apply.domain.ApplyReviewDecision;
import com.hotel.inventory.apply.service.ApplyService;
import com.hotel.inventory.approval.domain.InventoryApprovalBoard;
import com.hotel.inventory.approval.domain.InventoryApprovalComment;
import com.hotel.inventory.approval.domain.InventoryApprovalFlow;
import com.hotel.inventory.stock.domain.StockChangeDecision;
import com.hotel.inventory.stock.service.StockService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用品申领、贵重用品修改共用的本地模拟飞书审批入口。
 * 本页不调用真实飞书，只在系统内按角色流转节点并留下记录。
 */
@RestController
@RequestMapping("/api/inventory/approvals")
@RequiredArgsConstructor
public class InventoryApprovalController {

    private final InventoryApprovalService approvalService;
    private final ApplyService applyService;
    private final StockService stockService;

    @GetMapping("/board")
    public R<InventoryApprovalBoard> board(@RequestParam(required = false) String businessType) {
        return R.ok(approvalService.board(businessType));
    }

    @PostMapping("/{flowId}/approve")
    public R<InventoryApprovalBoard> approve(
            @PathVariable String flowId,
            @RequestBody(required = false) InventoryApprovalComment request) {
        decide(flowId, "APPROVED", request == null ? null : request.comment());
        return R.ok(approvalService.board(null));
    }

    @PostMapping("/{flowId}/reject")
    public R<InventoryApprovalBoard> reject(
            @PathVariable String flowId,
            @RequestBody(required = false) InventoryApprovalComment request) {
        decide(flowId, "REJECTED", request == null ? null : request.comment());
        return R.ok(approvalService.board(null));
    }

    @PostMapping("/cc/{ccId}/read")
    public R<InventoryApprovalBoard> readCc(@PathVariable Long ccId) {
        return R.ok(approvalService.markCcRead(ccId));
    }

    private void decide(String flowId, String decision, String comment) {
        InventoryApprovalFlow flow = approvalService.findById(flowId);
        if (flow == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "审批流程不存在");
        }
        if (InventoryApprovalService.BUSINESS_APPLY.equals(flow.getBusinessType())) {
            applyService.review(flow.getBusinessId(), new ApplyReviewDecision(decision, comment));
            return;
        }
        if (InventoryApprovalService.BUSINESS_STOCK_EDIT.equals(flow.getBusinessType())) {
            stockService.reviewChange(flow.getBusinessId(), new StockChangeDecision(decision, comment));
            return;
        }
        throw new BizException(HttpStatus.BAD_REQUEST, "未知的审批业务类型");
    }
}
