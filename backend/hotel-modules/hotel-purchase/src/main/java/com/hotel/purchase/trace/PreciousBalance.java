package com.hotel.purchase.trace;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Read-only ledger calculation; the result is not a physical stock count. */
public final class PreciousBalance {
    record Movement(String item, String unit, BigDecimal quantity, LocalDate date, String type, Detail detail) {
        Movement(String item, String unit, BigDecimal quantity, LocalDate date, String type) {
            this(item, unit, quantity, date, type, null);
        }
    }
    public record Detail(String eventId, String type, String occurredAt, String department,
                         BigDecimal originalQuantity, String originalUnit, BigDecimal quantity,
                         String unit, String person, String reason, String source, Long deliveryId) { }
    public record Row(String itemName, String unit, String startDate, BigDecimal opening,
               BigDecimal receipts, BigDecimal total, BigDecimal usage, BigDecimal losses,
               BigDecimal remaining, String note, List<Detail> details) { }

    static String unit(String value) {
        return switch (value == null ? "" : value.trim().toLowerCase(Locale.ROOT)) {
            case "公斤", "千克", "kg", "斤", "克", "g" -> "公斤";
            default -> value == null ? "" : value.trim();
        };
    }

    static BigDecimal quantity(Movement m) {
        return switch (m.unit().trim().toLowerCase(Locale.ROOT)) {
            case "斤" -> m.quantity().multiply(new BigDecimal("0.5"));
            case "克", "g" -> m.quantity().multiply(new BigDecimal("0.001"));
            default -> m.quantity();
        };
    }

    record Blocker(Set<String> items, LocalDate date, String reason) { }

    static List<Row> calculate(List<Movement> movements, LocalDate end, boolean unresolved) {
        return calculate(movements, end, unresolved
                ? List.of(new Blocker(Set.of(), end, "存在尚未核对的到货")) : List.of());
    }

    static List<Row> calculate(List<Movement> movements, LocalDate end, List<Blocker> blockers) {
        Map<String, List<Movement>> groups = new TreeMap<>();
        movements.stream().filter(m -> !m.date().isAfter(end)).forEach(m ->
                groups.computeIfAbsent(m.item() + "\u0000" + unit(m.unit()), k -> new ArrayList<>()).add(m));
        List<Row> rows = new ArrayList<>();
        for (var group : groups.values()) {
            var first = group.get(0);
            var openings = group.stream().filter(m -> "OPENING".equals(m.type())).toList();
            LocalDate start = openings.stream().map(Movement::date).max(LocalDate::compareTo).orElse(end);
            var latest = openings.stream().filter(m -> m.date().equals(start)).toList();
            BigDecimal opening = latest.size() == 1 ? quantity(latest.get(0)) : null;
            BigDecimal receipt = BigDecimal.ZERO, usage = BigDecimal.ZERO, loss = BigDecimal.ZERO;
            List<Detail> details = new ArrayList<>();
            for (var m : group) {
                if (m.date().isBefore(start)) continue;
                if ("OPENING".equals(m.type()) && !m.date().equals(start)) continue;
                Detail d = m.detail();
                details.add(new Detail(d == null ? "" : d.eventId(), m.type(),
                        d == null ? m.date().toString() : d.occurredAt(), d == null ? "" : d.department(),
                        m.quantity(), m.unit(), quantity(m), unit(m.unit()), d == null ? "" : d.person(),
                        d == null ? "" : d.reason(), d == null ? "" : d.source(), d == null ? null : d.deliveryId()));
                switch (m.type()) {
                    case "RECEIPT" -> receipt = receipt.add(quantity(m));
                    case "USAGE" -> usage = usage.add(quantity(m));
                    case "LOSS" -> loss = loss.add(quantity(m));
                    default -> { }
                }
            }
            var relevant = blockers.stream().filter(b -> !b.date().isBefore(start) && !b.date().isAfter(end)
                    && (b.items().isEmpty() || b.items().contains(first.item()))).toList();
            boolean unresolved = !relevant.isEmpty();
            BigDecimal total = opening == null ? null : opening.add(receipt);
            BigDecimal remaining = total == null || unresolved ? null : total.subtract(usage).subtract(loss);
            String note = opening == null ? "请导入该食材及单位的全店期初；当前消耗展示所选日" : unresolved
                    ? "待核对：" + relevant.stream().map(Blocker::reason).distinct().collect(java.util.stream.Collectors.joining("；")) : remaining.signum() < 0
                    ? "账面剩余为负，请核查期初及到货、使用、报损是否漏记或重复" : "按已登记流水推算，非实盘；请确认期间流水完整";
            rows.add(new Row(first.item(), unit(first.unit()), start.toString(), opening, receipt, total, usage, loss, remaining, note, details.stream().sorted(Comparator.comparing(Detail::occurredAt).reversed()).toList()));
        }
        return rows;
    }
}
