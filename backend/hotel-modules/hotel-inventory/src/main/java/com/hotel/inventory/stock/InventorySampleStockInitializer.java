package com.hotel.inventory.stock;

import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.mapper.InvStockTxnMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/** Keeps the empty precious-check screen understandable in a new local database. */
@Component
@Order(35)
@Profile("dev")
@ConditionalOnProperty(name = "hotel.demo.enabled", havingValue = "true")
@RequiredArgsConstructor
class InventorySampleStockInitializer implements ApplicationRunner {
    private final InvItemMapper items;
    private final InvStockTxnMapper transactions;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        add("功能示例·贵重酒具", "套", "6", "8", 0);
        add("功能示例·高级咖啡豆", "袋", "3", "5", 1);
    }

    private void add(String name, String unit, String quantity, String safety, int offset) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM inv_item WHERE item_name=? AND remark='功能示例，可删除；非实际库存' AND deleted=0", Integer.class, name);
        if (count != null && count > 0) return;
        InvItem item = new InvItem();
        item.setItemName(name); item.setKind("OFFICE"); item.setKindName("贵重用品"); item.setUnit(unit);
        item.setQuantity(new BigDecimal(quantity)); item.setSafetyQty(new BigDecimal(safety)); item.setPreciousFlag(1);
        item.setStatus(1); item.setRemark("功能示例，可删除；非实际库存"); item.setCreateBy("system-sample"); item.setUpdateBy("system-sample");
        items.insert(item);
        InvStockTxn txn = new InvStockTxn();
        txn.setItemId(item.getId()); txn.setTxnType("IN"); txn.setQty(item.getQuantity()); txn.setQtyBefore(BigDecimal.ZERO);
        txn.setQtyAfter(item.getQuantity()); txn.setBizNo("SAMPLE-CHECK-" + (offset + 1)); txn.setRemark("功能示例初始库存，可删除");
        transactions.insert(txn);
    }
}
