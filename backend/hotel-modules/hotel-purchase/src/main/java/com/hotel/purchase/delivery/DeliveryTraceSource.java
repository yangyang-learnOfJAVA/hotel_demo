package com.hotel.purchase.delivery;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only application query: physical delivery lines, not duplicated match allocations. */
@Service
@RequiredArgsConstructor
public class DeliveryTraceSource {
    private final JdbcTemplate jdbc;

    public record Receipt(long deliveryId, long lineId, Integer lineNo, String deliveryNo,
                          String date, String supplier, String originalName, BigDecimal quantity,
                          String unit, BigDecimal unitPrice, BigDecimal amount,
                          String actor, String confirmedAt, String recognitionNote,
                          List<String> matchedNames) { }

    public record Snapshot(List<Receipt> receipts, int draftCount) { }

    @Transactional(readOnly = true)
    public Snapshot read(LocalDate date) {
        return read(date, date);
    }

    @Transactional(readOnly = true)
    public Snapshot read(LocalDate start, LocalDate end) {
        // A LEFT JOIN retains broken references as null so the consumer cannot silently
        // resolve a partially missing mapping to a different material.
        Map<Long, List<String>> names = new LinkedHashMap<>();
        jdbc.query("""
                SELECT m.delivery_line_id, e.item_name
                FROM pur_delivery_match m
                JOIN pur_delivery_line l ON l.id = m.delivery_line_id AND l.deleted = 0
                JOIN pur_delivery d ON d.id = l.delivery_id AND d.deleted = 0
                LEFT JOIN pur_req_entry e ON e.id = m.entry_id AND e.deleted = 0
                WHERE d.status = 'CONFIRMED' AND d.delivery_date >= ? AND d.delivery_date <= ?
                ORDER BY m.id
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs ->
                names.computeIfAbsent(rs.getLong("delivery_line_id"), key -> new ArrayList<>())
                        .add(rs.getString("item_name")), start, end);
        List<Receipt> receipts = jdbc.query("""
                SELECT d.id AS delivery_id, l.id AS line_id, l.line_no, d.delivery_no,
                       d.delivery_date, d.supplier_name, l.product_name, l.qty, l.unit, l.unit_price, l.amount,
                       d.confirmed_by, d.confirmed_at, d.recognition_note
                FROM pur_delivery d
                JOIN pur_delivery_line l ON l.delivery_id = d.id AND l.deleted = 0
                WHERE d.deleted = 0 AND d.status = 'CONFIRMED' AND d.delivery_date >= ? AND d.delivery_date <= ?
                ORDER BY d.id, l.line_no, l.id
                """, (rs, row) -> new Receipt(rs.getLong("delivery_id"), rs.getLong("line_id"),
                rs.getObject("line_no", Integer.class), rs.getString("delivery_no"),
                rs.getString("delivery_date"), rs.getString("supplier_name"),
                rs.getString("product_name"), rs.getBigDecimal("qty"), rs.getString("unit"),
                rs.getBigDecimal("unit_price"), rs.getBigDecimal("amount"),
                rs.getString("confirmed_by"), rs.getString("confirmed_at"),
                DeliveryRecognitionNote.normalize(rs.getString("recognition_note")),
                names.getOrDefault(rs.getLong("line_id"), List.of())), start, end);
        Integer drafts = jdbc.queryForObject("""
                SELECT COUNT(*) FROM pur_delivery
                WHERE deleted = 0 AND status = 'DRAFT' AND delivery_date >= ? AND delivery_date <= ?
                """, Integer.class, start, end);
        return new Snapshot(receipts, drafts == null ? 0 : drafts);
    }
}
