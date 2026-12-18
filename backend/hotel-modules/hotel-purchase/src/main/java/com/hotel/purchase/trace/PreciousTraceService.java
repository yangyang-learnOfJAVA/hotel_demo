package com.hotel.purchase.trace;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.purchase.delivery.DeliveryTraceSource;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PreciousTraceService {
    private final DeliveryTraceSource deliverySource;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public PreciousTraceBoard board(String requestedDate) {
        var roles = SecurityUtils.getLoginUser().getRoles();
        if (roles == null || roles.size() != 1 || !(roles.contains("ADMIN") || roles.contains("BUYER"))) {
            throw new BizException(HttpStatus.FORBIDDEN, "仅管理员和采购可查看贵重食材追溯");
        }
        LocalDate date = parseDate(requestedDate);
        boolean admin = roles.contains("ADMIN");
        Set<String> precious = new HashSet<>(jdbc.query(
                "SELECT item_name FROM pur_precious_name", (rs, row) -> rs.getString(1)));
        Set<String> knownNames = new HashSet<>(jdbc.query(
                "SELECT item_name FROM pur_catalog_item", (rs, row) -> rs.getString(1)));
        knownNames.addAll(precious);
        var source = deliverySource.read(date);
        List<PreciousTraceBoard.ReceiptEvent> receipts = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int unclassified = 0;
        for (var receipt : source.receipts()) {
            if (!seen.add(receipt.lineId())) continue;
            var event = mapReceipt(receipt, precious);
            if (event != null) receipts.add(event);
            else if (unclassified(receipt, knownNames)) unclassified++;
        }
        // Preserve the existing rule: buyers do not receive employees' loss details.
        var losses = admin ? registrations(date, "LOSS") : List.<PreciousTraceBoard.LossEvent>of();
        var usage = registrations(date, "USAGE");
        List<String> missing = new ArrayList<>();
        List<TraceImportModels.ManualEvent> manual = jdbc.query("""
                SELECT e.*,b.imported_by,b.imported_at
                FROM pur_trace_manual_event e JOIN pur_trace_import_batch b ON b.id=e.batch_id AND b.status='ACTIVE'
                WHERE e.occurred_at >= ? AND e.occurred_at < ? ORDER BY e.occurred_at DESC,e.id
                """, (rs, n) -> new TraceImportModels.ManualEvent("manual:" + rs.getString("id"),
                rs.getString("event_type"), rs.getObject("occurred_at", LocalDateTime.class), rs.getString("item_name"),
                rs.getString("department"), rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getString("actor"),
                rs.getString("source_no"), rs.getString("source_line"), rs.getString("remark"), rs.getString("batch_id"),
                rs.getString("imported_by"), rs.getObject("imported_at", LocalDateTime.class)),
                date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        Integer openings = jdbc.queryForObject("""
                SELECT COUNT(*) FROM pur_trace_manual_event e
                JOIN pur_trace_import_batch b ON b.id=e.batch_id AND b.status='ACTIVE'
                WHERE e.event_type='OPENING' AND e.occurred_at < ?
                """, Integer.class, date.plusDays(1).atStartOfDay());
        missing.add("实际使用来自员工登记和手工导入。同一笔使用只登记一次，使用数量不含另行登记的报损。");
        missing.add("总量与消耗按最近全店期初累计至所选日期；剩余为已登记流水的账面推算，需核实期间流水完整。");
        if (source.draftCount() > 0) missing.add("当日有 " + source.draftCount() + " 张送货草稿，未确认实收，不计入到货流水。");
        if (unclassified > 0) missing.add("当日有 " + unclassified + " 条已确认送货明细未确定标准品名，尚不能判断是否属于贵重食材，请在送货单核对。");
        var balances = admin ? balances(date, precious, knownNames) : List.<PreciousBalance.Row>of();
        return new PreciousTraceBoard(date.toString(), LocalDateTime.now(ZoneId.of("Asia/Shanghai")).toString(),
                "CONNECTED", "MANUAL_IMPORT", balances.stream().anyMatch(row -> row.remaining() != null), admin, source.draftCount(), seen.size(),
                unclassified, receipts, losses, missing, manual, openings == null ? 0 : openings, usage, balances);
    }

    private List<PreciousBalance.Row> balances(LocalDate date, Set<String> precious, Set<String> knownNames) {
        List<PreciousBalance.Movement> movements = new ArrayList<>(jdbc.query("""
                SELECT e.*
                FROM pur_trace_manual_event e JOIN pur_trace_import_batch b ON b.id=e.batch_id AND b.status='ACTIVE'
                WHERE e.occurred_at < ? AND (e.event_type='USAGE' OR e.department='全店')
                """, (rs, n) -> new PreciousBalance.Movement(rs.getString("item_name"), rs.getString("unit"),
                rs.getBigDecimal("quantity"), rs.getObject("occurred_at", LocalDateTime.class).toLocalDate(),
                rs.getString("event_type"), new PreciousBalance.Detail("manual:" + rs.getString("id"),
                rs.getString("event_type"), rs.getString("occurred_at"), rs.getString("department"),
                null, null, null, null, rs.getString("actor"), rs.getString("remark"),
                "手工导入 · " + rs.getString("source_no") + " · 行 " + rs.getString("source_line"), null)), date.plusDays(1).atStartOfDay()));
        LocalDate start = movements.stream().filter(m -> "OPENING".equals(m.type()))
                .map(PreciousBalance.Movement::date).min(LocalDate::compareTo).orElse(date);
        movements.addAll(jdbc.query("""
                SELECT * FROM pur_food_loss
                WHERE demo=0 AND created_at >= ? AND created_at < ?
                """, (rs, n) -> new PreciousBalance.Movement(rs.getString("item_name"), rs.getString("unit"),
                rs.getBigDecimal("quantity"), rs.getObject("created_at", LocalDateTime.class).toLocalDate(),
                rs.getString("record_type"), new PreciousBalance.Detail("registration:" + rs.getString("id"),
                rs.getString("record_type"), rs.getString("created_at"), rs.getString("station_name"),
                null, null, null, null, rs.getString("person_name"), rs.getString("reason"), "员工登记", null)),
                start.atStartOfDay(), date.plusDays(1).atStartOfDay()));
        var snapshot = deliverySource.read(start, date);
        List<PreciousBalance.Blocker> blockers = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        if (snapshot != null) for (var receipt : snapshot.receipts()) {
            if (!seen.add(receipt.lineId())) continue;
            var event = mapReceipt(receipt, precious);
            if (event != null && !event.mappingRequired()) {
                movements.add(new PreciousBalance.Movement(event.itemName(), event.unit(), event.quantity(),
                        LocalDate.parse(event.date()), "RECEIPT", new PreciousBalance.Detail(event.eventId(), "RECEIPT",
                        event.date(), "全店", null, null, null, null, event.actor(), event.mappingNote(),
                        event.supplier() + " · " + event.deliveryNo() + " · 行 " + event.lineNo(), event.deliveryId())));
            } else if (event != null || unclassified(receipt, knownNames)) {
                Set<String> affected = new HashSet<>();
                if (event != null) {
                    if (precious.contains(receipt.originalName())) affected.add(receipt.originalName());
                    receipt.matchedNames().stream().filter(precious::contains).forEach(affected::add);
                }
                String reason = "送货单 " + (receipt.deliveryNo() == null ? receipt.deliveryId() : receipt.deliveryNo())
                        + " 第" + receipt.lineNo() + "行（" + receipt.originalName() + "）："
                        + (event == null ? "标准品名未确定" : event.mappingNote());
                blockers.add(new PreciousBalance.Blocker(affected, LocalDate.parse(receipt.date()), reason));
            }
        }
        return PreciousBalance.calculate(movements, date, blockers);
    }

    static boolean unclassified(DeliveryTraceSource.Receipt receipt, Set<String> knownNames) {
        // Exact catalog matches are classified even for extra arrivals without requisition matches.
        // Broken requisition references still require review; do not silently ignore them.
        return receipt.matchedNames().stream().anyMatch(java.util.Objects::isNull)
                || (receipt.matchedNames().isEmpty() && !knownNames.contains(receipt.originalName()));
    }

    private List<PreciousTraceBoard.LossEvent> registrations(LocalDate date, String type) {
        return jdbc.query("""
                SELECT id,item_name,station_name,person_name,quantity,unit,reason,created_at,demo
                FROM pur_food_loss
                WHERE record_type=? AND created_at >= ? AND created_at < ?
                ORDER BY created_at DESC,id DESC
                """, (rs, row) -> new PreciousTraceBoard.LossEvent("registration:" + rs.getString("id"),
                rs.getString("item_name"), rs.getString("station_name"), rs.getString("person_name"),
                rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getString("reason"),
                rs.getString("created_at"), rs.getBoolean("demo")),
                type, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    static PreciousTraceBoard.ReceiptEvent mapReceipt(DeliveryTraceSource.Receipt source, Set<String> precious) {
        Set<String> names = new LinkedHashSet<>(source.matchedNames());
        boolean broken = names.remove(null);
        boolean rawPrecious = precious.contains(source.originalName());
        boolean matchedPrecious = names.stream().anyMatch(precious::contains);
        if (!rawPrecious && !matchedPrecious) return null;
        boolean conflict = broken || names.size() > 1 ||
                (rawPrecious && !names.isEmpty() && !names.contains(source.originalName()));
        boolean invalidQuantity = source.quantity() == null || source.quantity().signum() <= 0 ||
                source.unit() == null || source.unit().isBlank();
        String canonical = conflict || names.isEmpty() ? source.originalName() : names.iterator().next();
        String note = conflict ? "同一送货行的品名关联有歧义或缺失，请核对：" + String.join("、", names)
                : invalidQuantity ? "原单数量或单位不完整，请核对来源送货单"
                : "按送货原行计量；一行匹配多条申报只展示一次，数量与单位保留原单";
        return new PreciousTraceBoard.ReceiptEvent("delivery-line:" + source.lineId(), source.deliveryId(),
                source.deliveryNo(), source.lineNo(), source.date(), canonical, source.originalName(),
                source.quantity(), source.unit(), source.unitPrice(), source.amount(),
                source.supplier(), source.actor(), source.confirmedAt(),
                conflict || invalidQuantity, note, source.recognitionNote());
    }

    private static LocalDate parseDate(String value) {
        try {
            if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) throw new DateTimeParseException("date", "", 0);
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BizException("请选择有效的业务日期");
        }
    }
}
