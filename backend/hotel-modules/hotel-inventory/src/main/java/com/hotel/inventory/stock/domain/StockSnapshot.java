package com.hotel.inventory.stock.domain;

import lombok.Data;

import java.math.BigDecimal;

/** 用品资料的可编辑字段快照，用于修改前后对比和审批通过后回放。 */
@Data
public class StockSnapshot {

    private Long mdItemId;
    private String itemName;
    private String kind;
    private String kindName;
    private String spec;
    private String unit;
    private BigDecimal safetyQty;
    private Integer preciousFlag;
    private String alertMobile;
    private Integer status;
    private String remark;

    public static StockSnapshot of(InvItem item) {
        StockSnapshot snapshot = new StockSnapshot();
        snapshot.setMdItemId(item.getMdItemId());
        snapshot.setItemName(item.getItemName());
        snapshot.setKind(item.getKind());
        snapshot.setKindName(item.getKindName());
        snapshot.setSpec(item.getSpec());
        snapshot.setUnit(item.getUnit());
        snapshot.setSafetyQty(item.getSafetyQty());
        snapshot.setPreciousFlag(item.getPreciousFlag());
        snapshot.setAlertMobile(item.getAlertMobile());
        snapshot.setStatus(item.getStatus());
        snapshot.setRemark(item.getRemark());
        return snapshot;
    }
}
