package com.hotel.purchase.trace;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PreciousBalanceTest {
    private final LocalDate end = LocalDate.of(2026, 12, 18);
    private PreciousBalance.Movement m(String unit, String qty, int day, String type) {
        return new PreciousBalance.Movement("三文鱼", unit, new BigDecimal(qty), LocalDate.of(2026, 12, day), type);
    }
    @Test void accumulatesFromLatestOpeningWithWeightConversionAndInclusiveDates() {
        var rows = PreciousBalance.calculate(List.of(m("公斤", "99", 15, "OPENING"),
                m("公斤", "50", 15, "USAGE"), m("公斤", "5", 16, "OPENING"),
                m("斤", "20", 16, "RECEIPT"), m("公斤", "7", 17, "USAGE"),
                m("克", "1000", 18, "USAGE"), m("公斤", "1", 18, "LOSS"),
                m("公斤", "100", 19, "RECEIPT")), end, false);
        assertEquals(1, rows.size());
        var row = rows.get(0);
        assertEquals("2026-12-16", row.startDate());
        assertEquals(0, new BigDecimal("15").compareTo(row.total()));
        assertEquals(0, new BigDecimal("8").compareTo(row.usage()));
        assertEquals(0, new BigDecimal("6").compareTo(row.remaining()));
        assertEquals(5, row.details().size());
        assertEquals(0, row.details().stream().filter(d -> d.type().equals("USAGE"))
                .map(PreciousBalance.Detail::quantity).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(row.usage()));
        assertEquals(0, row.details().stream().filter(d -> d.type().equals("RECEIPT"))
                .map(PreciousBalance.Detail::quantity).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(row.receipts()));
    }
    @Test void missingOpeningDoesNotInventZeroOrMixUnits() {
        var rows = PreciousBalance.calculate(List.of(m("公斤", "5", 16, "OPENING"),
                m("个", "2", 18, "USAGE"), m("个", "8", 17, "USAGE")), end, false);
        var row = rows.stream().filter(r -> r.unit().equals("个")).findFirst().orElseThrow();
        assertNull(row.opening()); assertNull(row.total()); assertNull(row.remaining());
        assertEquals(0, new BigDecimal("2").compareTo(row.usage()));
    }
    @Test void unresolvedReceiptsBlockRemainingAndNegativeBalanceIsVisible() {
        var data = List.of(m("公斤", "1", 18, "OPENING"), m("公斤", "2", 18, "LOSS"));
        assertNull(PreciousBalance.calculate(data, end, true).get(0).remaining());
        var row = PreciousBalance.calculate(data, end, false).get(0);
        assertEquals(new BigDecimal("-1"), row.remaining());
        assertTrue(row.note().contains("为负"));
    }
    @Test void conflictingOpeningsDoNotDoubleCount() {
        var row = PreciousBalance.calculate(List.of(m("公斤", "1", 18, "OPENING"),
                m("斤", "4", 18, "OPENING")), end, false).get(0);
        assertNull(row.remaining());
    }
    @Test void mappingIssueOnlyBlocksAffectedItemWithinItsOpeningPeriod() {
        var data = List.of(m("公斤", "5", 17, "OPENING"),
                new PreciousBalance.Movement("鲍鱼", "个", new BigDecimal("10"), end.minusDays(1), "OPENING"));
        var issue = new PreciousBalance.Blocker(java.util.Set.of("三文鱼"), end, "单据 X 第2行关联不明");
        var rows = PreciousBalance.calculate(data, end, List.of(issue));
        assertNull(rows.stream().filter(r -> r.itemName().equals("三文鱼")).findFirst().orElseThrow().remaining());
        assertEquals(new BigDecimal("10"), rows.stream().filter(r -> r.itemName().equals("鲍鱼")).findFirst().orElseThrow().remaining());
        var oldIssue = new PreciousBalance.Blocker(java.util.Set.of(), end.minusDays(2), "旧单据问题");
        assertTrue(PreciousBalance.calculate(data, end, List.of(oldIssue)).stream().allMatch(r -> r.remaining() != null));
        assertTrue(rows.get(0).note().contains("单据 X") || rows.get(1).note().contains("单据 X"));
    }

}
