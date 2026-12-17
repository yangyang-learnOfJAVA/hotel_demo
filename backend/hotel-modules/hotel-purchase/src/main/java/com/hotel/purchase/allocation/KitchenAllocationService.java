package com.hotel.purchase.allocation;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class KitchenAllocationService {
    private final JdbcTemplate jdbc;

    public record Station(long id, String name) { }
    public record Split(String id, long stationId, String station, BigDecimal quantity, BigDecimal amount,
                        String remark, String operator, String updatedAt) { }
    public record Line(String id, String deliveryId, String deliveryNo, String supplier, Integer lineNo,
                       String itemName, String unit, BigDecimal quantity, BigDecimal unitPrice,
                       BigDecimal amount, List<Split> splits) {
        public BigDecimal allocatedQuantity() {
            return splits.stream().map(Split::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public BigDecimal allocatedAmount() {
            return splits.stream().map(Split::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public String version() {
            return splits.stream().map(Split::id).collect(Collectors.joining(","));
        }
    }
    public record Board(LocalDate date, int draftCount, List<Station> stations, List<Line> lines) { }
    public record PageBoard(LocalDate date, int draftCount, List<Station> stations, List<Line> lines,
                            long total, int pageNum, int pageSize, List<String> suppliers,
                            BigDecimal receiptAmount, BigDecimal allocatedAmount, int missingAmounts) { }
    public record Input(Long stationId, BigDecimal quantity, String remark) { }
    public record SaveRequest(String version, List<Input> splits) { }

    private static final String SOURCE = """
            SELECT l.id,d.id AS delivery_id,d.delivery_no,d.supplier_name,d.delivery_date,
                   l.line_no,l.product_name,l.unit,l.qty,l.unit_price,l.amount
            FROM pur_delivery_line l JOIN pur_delivery d ON d.id=l.delivery_id
            WHERE l.deleted=0 AND d.deleted=0 AND d.status='CONFIRMED'
            """;

    private static RowMapper<Line> sourceMapper() {
        return (rs, row) -> {
            var quantity = rs.getBigDecimal("qty");
            var amount = rs.getBigDecimal("amount");
            var price = rs.getBigDecimal("unit_price");
            if (price == null && amount != null && quantity != null && quantity.signum() > 0) {
                price = amount.divide(quantity, 2, RoundingMode.HALF_UP);
            }
            return new Line(rs.getString("id"), rs.getString("delivery_id"), rs.getString("delivery_no"),
                    rs.getString("supplier_name"), rs.getObject("line_no", Integer.class),
                    rs.getString("product_name"), rs.getString("unit"), quantity, price, amount, List.of());
        };
    }

    @Transactional(readOnly = true)
    public Board board(LocalDate date) {
        requireOperator();
        var sources = jdbc.query(SOURCE + " AND d.delivery_date=? ORDER BY d.id,l.line_no,l.id", sourceMapper(), date);
        var splits = readSplits(" AND d.delivery_date=?", date);
        var lines = sources.stream().map(line -> new Line(line.id(), line.deliveryId(), line.deliveryNo(),
                line.supplier(), line.lineNo(), line.itemName(), line.unit(), line.quantity(), line.unitPrice(),
                line.amount(), splits.getOrDefault(line.id(), List.of()))).toList();
        Integer drafts = jdbc.queryForObject("""
                SELECT COUNT(*) FROM pur_delivery WHERE deleted=0 AND status='DRAFT' AND delivery_date=?
                """, Integer.class, date);
        return new Board(date, drafts == null ? 0 : drafts, activeStations(), lines);
    }

    @Transactional(readOnly = true)
    public PageBoard page(LocalDate date, int pageNum, int pageSize, String keyword,
                          boolean remainingOnly, Long stationId, String supplier, String allocationStatus) {
        Board full = board(date);
        String term = clean(keyword).toLowerCase(Locale.ROOT);
        String wantedSupplier = clean(supplier);
        String status = clean(allocationStatus).toUpperCase(Locale.ROOT);
        List<Line> filtered = full.lines().stream()
                .filter(line -> term.isEmpty() || contains(line, term))
                .filter(line -> wantedSupplier.isEmpty() || Objects.equals(line.supplier(), wantedSupplier))
                .filter(line -> stationId == null || line.splits().stream().anyMatch(
                        split -> Objects.equals(split.stationId(), stationId)))
                .filter(line -> !remainingOnly || remainingOf(line).signum() > 0)
                .filter(line -> matchesStatus(line, status))
                .toList();
        int size = Math.min(Math.max(pageSize, 1), 100);
        int number = Math.max(pageNum, 1);
        long total = filtered.size();
        int from = (int) Math.min((long) (number - 1) * size, total);
        int to = (int) Math.min((long) from + size, total);
        List<Line> rows = from >= to ? List.of() : filtered.subList(from, to);
        BigDecimal receiptAmount = BigDecimal.ZERO;
        BigDecimal allocatedAmount = BigDecimal.ZERO;
        int missingAmounts = 0;
        for (Line line : filtered) {
            if (line.amount() == null) {
                missingAmounts++;
            } else {
                receiptAmount = receiptAmount.add(line.amount());
            }
            allocatedAmount = allocatedAmount.add(line.allocatedAmount());
        }
        List<String> suppliers = full.lines().stream()
                .map(Line::supplier)
                .filter(Objects::nonNull)
                .filter(value -> !value.isBlank())
                .distinct()
                .sorted()
                .toList();
        return new PageBoard(date, full.draftCount(), full.stations(), rows, total, number, size,
                suppliers, receiptAmount, allocatedAmount, missingAmounts);
    }

    private static boolean contains(Line line, String term) {
        return java.util.stream.Stream.of(line.itemName(), line.supplier(), line.deliveryNo(),
                        line.deliveryId(), line.unit())
                .filter(Objects::nonNull)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .anyMatch(value -> value.contains(term));
    }

    private static BigDecimal remainingOf(Line line) {
        if (line.quantity() == null) {
            return BigDecimal.ZERO;
        }
        return line.quantity().subtract(line.allocatedQuantity());
    }

    private static boolean matchesStatus(Line line, String status) {
        if (status.isEmpty() || "ALL".equals(status)) {
            return true;
        }
        BigDecimal allocated = line.allocatedQuantity();
        if ("UNASSIGNED".equals(status)) {
            return allocated.signum() == 0;
        }
        if ("REMAINING".equals(status)) {
            return remainingOf(line).signum() > 0;
        }
        if ("PARTIAL".equals(status)) {
            return allocated.signum() > 0 && remainingOf(line).signum() > 0;
        }
        if ("FULL".equals(status)) {
            return line.quantity() != null && remainingOf(line).signum() <= 0;
        }
        return true;
    }

    @Transactional
    public void save(LocalDate date, long lineId, SaveRequest request) {
        var operator = requireOperator();
        var matches = jdbc.query(SOURCE + " AND l.id=? AND d.delivery_date=? FOR UPDATE", sourceMapper(), lineId, date);
        if (matches.isEmpty()) throw bad("该日期没有这条已确认送货明细，请刷新");
        Line line = matches.get(0);
        var current = readSplits(" AND l.id=?", lineId).getOrDefault(line.id(), List.of());
        String version = current.stream().map(Split::id).collect(Collectors.joining(","));
        if (request == null || !Objects.equals(version, request.version())) {
            throw bad("分配已更新，请刷新后重新核对");
        }
        var stationIds = activeStations().stream().map(Station::id).collect(Collectors.toSet());
        // A disabled station can still retain an existing allocation when another split is edited.
        current.forEach(split -> stationIds.add(split.stationId()));
        validate(line, request.splits(), stationIds);
        jdbc.update("""
                UPDATE pur_kitchen_alloc SET deleted=1,update_by=?,update_time=CURRENT_TIMESTAMP
                WHERE delivery_line_id=? AND deleted=0
                """, operator, lineId);
        for (Input split : request.splits()) {
            jdbc.update("""
                    INSERT INTO pur_kitchen_alloc
                    (biz_date,delivery_line_id,station_id,item_name,unit,alloc_qty,unit_price,amount,remark,create_by,update_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?)
                    """, date, lineId, split.stationId(), line.itemName(), line.unit(), split.quantity(),
                    line.unitPrice(), cost(split.quantity(), line.unitPrice()), clean(split.remark()), operator, operator);
        }
    }

    static BigDecimal cost(BigDecimal quantity, BigDecimal price) {
        return quantity.multiply(price).setScale(2, RoundingMode.HALF_UP);
    }

    static void validate(Line line, List<Input> splits, java.util.Set<Long> stations) {
        if (splits == null || splits.size() > 100) throw bad("请提供有效的厨房分配清单");
        if (splits.isEmpty()) return;
        if (line.quantity() == null || line.quantity().signum() <= 0 || line.unitPrice() == null
                || line.unitPrice().signum() < 0 || clean(line.unit()).isEmpty()) {
            throw bad("送货明细缺少有效数量、单位或单价，请核对原单");
        }
        BigDecimal total = BigDecimal.ZERO;
        var seen = new HashSet<Long>();
        for (Input split : splits) {
            if (split == null || !stations.contains(split.stationId()) || !seen.add(split.stationId())) {
                throw bad("请选择有效厨房，每个厨房只填一次");
            }
            var quantity = split.quantity();
            if (quantity == null || quantity.signum() <= 0 || quantity.stripTrailingZeros().scale() > 3
                    || quantity.compareTo(line.quantity()) > 0) {
                throw bad("分配数量必须大于零、最多三位小数，且不得超过实收数量");
            }
            if (clean(split.remark()).length() > 255) throw bad("备注最多 255 字");
            total = total.add(quantity);
            if (cost(quantity, line.unitPrice()).precision() > 14) throw bad("分配金额超出可保存范围");
        }
        if (total.compareTo(line.quantity()) > 0) throw bad("分配合计不得超过实收数量");
    }

    private List<Station> activeStations() {
        return jdbc.query("""
                SELECT id,station_name FROM sys_station WHERE deleted=0 AND status=1 ORDER BY sort_no,id
                """, (rs, n) -> new Station(rs.getLong(1), rs.getString(2)));
    }

    private Map<String, List<Split>> readSplits(String filter, Object value) {
        record Entry(String lineId, Split split) { }
        return jdbc.query("""
                SELECT a.id,a.delivery_line_id,a.station_id,s.station_name,a.alloc_qty,a.amount,a.remark,a.update_by,a.update_time
                FROM pur_kitchen_alloc a JOIN pur_delivery_line l ON l.id=a.delivery_line_id AND l.deleted=0
                JOIN pur_delivery d ON d.id=l.delivery_id AND d.deleted=0 AND d.status='CONFIRMED'
                LEFT JOIN sys_station s ON s.id=a.station_id
                WHERE a.deleted=0
                """ + filter + " ORDER BY a.id",
                (rs, n) -> new Entry(rs.getString("delivery_line_id"), new Split(rs.getString("id"),
                        rs.getLong("station_id"), rs.getString("station_name"), rs.getBigDecimal("alloc_qty"),
                        rs.getBigDecimal("amount"), rs.getString("remark"), rs.getString("update_by"),
                        rs.getString("update_time"))), value).stream()
                .collect(Collectors.groupingBy(Entry::lineId, Collectors.mapping(Entry::split, Collectors.toList())));
    }

    private static String requireOperator() {
        var user = SecurityUtils.getLoginUser();
        if (!List.of("ADMIN").equals(user.getRoles()) && !List.of("BUYER").equals(user.getRoles())) {
            throw new BizException(HttpStatus.FORBIDDEN, "仅管理员和采购可管理厨房分配及查看日成本");
        }
        return user.getUsername();
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }
}
