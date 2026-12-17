package com.hotel.inventory.check;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hotel.inventory.check.domain.InvCheck;
import com.hotel.inventory.check.domain.InvCheckLine;
import com.hotel.inventory.check.mapper.InvCheckLineMapper;
import com.hotel.inventory.check.mapper.InvCheckMapper;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.support.BizNos;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/** Adds a small, clearly labeled walkthrough only to a database with no check history. */
@Component
@Order(45)
@Profile("dev")
@ConditionalOnProperty(name = "hotel.demo.enabled", havingValue = "true")
@RequiredArgsConstructor
class PreciousCheckSampleInitializer implements ApplicationRunner {
    private final InvCheckMapper checks;
    private final InvCheckLineMapper lines;
    private final InvItemMapper items;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (checks.selectCount(null) > 0) return;
        List<InvItem> precious = items.selectList(Wrappers.<InvItem>lambdaQuery()
                .eq(InvItem::getPreciousFlag, 1)
                .eq(InvItem::getStatus, 1)
                .eq(InvItem::getRemark, "功能示例，可删除；非实际库存")
                .eq(InvItem::getDeleted, 0)
                .orderByAsc(InvItem::getId)
                .last("LIMIT 2"));
        if (precious.isEmpty()) return;

        InvCheck check = new InvCheck();
        check.setCheckNo(BizNos.next("CK"));
        check.setCheckDate(LocalDate.now());
        check.setStatus("DONE");
        check.setRemark("功能示例，可撤销：用于说明贵重品账实差异；不是实际盘点结果");
        checks.insert(check);

        for (int index = 0; index < precious.size(); index++) {
            InvItem item = precious.get(index);
            BigDecimal book = item.getQuantity() == null ? BigDecimal.ZERO : item.getQuantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal variance = index == 0 ? new BigDecimal("-0.500") : index == 1 ? new BigDecimal("0.250") : BigDecimal.ZERO;
            BigDecimal actual = book.add(variance).max(BigDecimal.ZERO).setScale(3, RoundingMode.HALF_UP);
            InvCheckLine line = new InvCheckLine();
            line.setCheckId(check.getId());
            line.setItemId(item.getId());
            line.setItemName(item.getItemName());
            line.setUnit(item.getUnit() == null || item.getUnit().isBlank() ? "个" : item.getUnit());
            line.setBookQty(book);
            line.setActualQty(actual);
            line.setDiffQty(actual.subtract(book));
            line.setRemark("功能示例差额；不会自动修改库存");
            lines.insert(line);
        }
    }
}
