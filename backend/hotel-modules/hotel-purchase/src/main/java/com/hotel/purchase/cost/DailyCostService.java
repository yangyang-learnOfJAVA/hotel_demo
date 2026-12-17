package com.hotel.purchase.cost;

import com.alibaba.excel.EasyExcel;
import com.hotel.purchase.allocation.KitchenAllocationService;
import com.hotel.purchase.allocation.KitchenAllocationService.Line;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DailyCostService {
    private final KitchenAllocationService allocations;

    public record KitchenTotal(long stationId, String kitchen, BigDecimal amount) { }
    public record Report(LocalDate date, BigDecimal storeTotal, BigDecimal assignedTotal,
                         BigDecimal difference, int draftCount, int missingAmounts,
                         List<KitchenTotal> kitchens, List<Line> lines) { }

    public Report report(LocalDate date) {
        return summarize(allocations.board(date));
    }

    static Report summarize(KitchenAllocationService.Board board) {
        BigDecimal store = BigDecimal.ZERO;
        BigDecimal assigned = BigDecimal.ZERO;
        int missing = 0;
        var kitchens = new LinkedHashMap<Long, KitchenTotal>();
        for (Line line : board.lines()) {
            if (line.amount() == null) missing++;
            else store = store.add(line.amount());
            for (var split : line.splits()) {
                assigned = assigned.add(split.amount());
                kitchens.compute(split.stationId(), (id, total) -> new KitchenTotal(id,
                        split.station() == null ? "岗位 #" + id : split.station(),
                        total == null ? split.amount() : total.amount().add(split.amount())));
            }
        }
        return new Report(board.date(), store, assigned, missing == 0 ? store.subtract(assigned) : null,
                board.draftCount(), missing, List.copyOf(kitchens.values()), board.lines());
    }

    public void export(Report report, OutputStream output) {
        try (var writer = EasyExcel.write(output).autoCloseStream(false).build()) {
            List<List<?>> summary = new ArrayList<>();
            summary.add(row("业务日期", report.date().toString()));
            summary.add(row("全店已知采购金额（元）", report.storeTotal()));
            summary.add(row("已分配厨房成本（元）", report.assignedTotal()));
            summary.add(row("送货金额与分配成本差额（元）", report.difference()));
            summary.add(row("未计入的草稿（张）", report.draftCount()));
            summary.add(row("金额缺失（行）", report.missingAmounts()));
            for (var kitchen : report.kitchens()) {
                summary.add(row(kitchen.kitchen(), kitchen.amount()));
            }
            writer.write(summary, EasyExcel.writerSheet(0, "日成本汇总").head(head("项目", "数值")).build());

            List<List<?>> receipts = new ArrayList<>();
            List<List<?>> splits = new ArrayList<>();
            for (var line : report.lines()) {
                var number = line.deliveryNo() == null || line.deliveryNo().isBlank() ? "#" + line.deliveryId() : line.deliveryNo();
                var remaining = line.quantity() == null ? null : line.quantity().subtract(line.allocatedQuantity());
                var difference = line.amount() == null ? null : line.amount().subtract(line.allocatedAmount());
                receipts.add(row(report.date().toString(), number, line.lineNo(), line.supplier(), line.itemName(),
                        line.unit(), line.quantity(), line.unitPrice(), line.amount(), line.allocatedQuantity(),
                        remaining, line.allocatedAmount(), difference));
                for (var split : line.splits()) {
                    splits.add(row(report.date().toString(), split.station() == null ? "#" + split.stationId() : split.station(),
                            number, line.lineNo(), line.itemName(), line.unit(), split.quantity(), line.unitPrice(),
                            split.amount(), split.operator(), split.updatedAt(), split.remark()));
                }
            }
            writer.write(receipts, EasyExcel.writerSheet(1, "到货对账").head(head("送货日期", "送货单号", "行号", "供应商",
                    "食材", "原单位", "实收数量", "单价", "送货金额", "已分数量", "未分数量", "厨房成本", "金额差额")).build());
            writer.write(splits, EasyExcel.writerSheet(2, "厨房分配明细").head(head("送货日期", "厨房", "送货单号", "行号",
                    "食材", "原单位", "分配数量", "单价", "厨房成本", "操作账号", "更新时间", "备注")).build());
        }
    }

    private static List<List<String>> head(String... names) {
        return Arrays.stream(names).map(List::of).toList();
    }

    private static List<?> row(Object... values) {
        return Arrays.asList(values);
    }
}
