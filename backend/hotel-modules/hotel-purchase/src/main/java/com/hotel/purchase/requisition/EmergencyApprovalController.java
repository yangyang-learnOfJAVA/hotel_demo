package com.hotel.purchase.requisition;

import com.hotel.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 截止后紧急食材的内置两级审批：流程、节点处理与抄送均在系统内落库。
 */
@RestController
@RequestMapping("/api/purchase/emergency")
@RequiredArgsConstructor
public class EmergencyApprovalController {

    private final EmergencyApprovalService emergencyApprovalService;

    @GetMapping("/board")
    public R<EmergencyBoard> board() {
        return R.ok(emergencyApprovalService.board());
    }

    @PostMapping("/approve")
    public R<EmergencyBoard> approve(@RequestBody EmergencyActionRequest request) {
        return R.ok(emergencyApprovalService.approve(request));
    }

    @PostMapping("/reject")
    public R<EmergencyBoard> reject(@RequestBody EmergencyActionRequest request) {
        return R.ok(emergencyApprovalService.reject(request));
    }

    @PostMapping("/cc/{id}/read")
    public R<EmergencyBoard> readCc(@PathVariable("id") Long id) {
        return R.ok(emergencyApprovalService.markCcRead(id));
    }
}
