package com.hotel.purchase.requisition;

import java.util.List;

/** 紧急审批的固定演示节点。真实飞书接入后由流程配置替代。 */
final class EmergencyFlowSpec {
    static final List<Node> NODES = List.of(
            new Node(1, "管理员初审", "ADMIN"),
            new Node(2, "采购复核", "BUYER")
    );

    private EmergencyFlowSpec() {
    }

    record Node(int stepNo, String nodeName, String approverRole) {
    }
}
