package com.hotel.purchase.delivery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.integration.llm.LlmDocumentClient;
import com.hotel.integration.llm.LlmProperties;
import com.hotel.integration.llm.RecognizeLine;
import com.hotel.integration.llm.RecognizeRequest;
import com.hotel.integration.llm.RecognizeResult;
import com.hotel.integration.oss.FileStorage;
import com.hotel.purchase.requisition.KitchenEvents;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 送货单识别、人工校对、匹配申报与实收回填。确认实收后只回填 pur_req_entry，不直接改用品库存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final TypeReference<List<Map<String, Object>>> HISTORY =
            new TypeReference<>() {
            };
    private static final String CANDIDATE_SELECT = """
            WITH approved AS (
                SELECT id,biz_date,station_name,category_name,item_name,quantity,unit,person_name,note,submitted_at,
                       COALESCE(recv_qty,0) AS received_qty,
                       SUM(CASE WHEN quantity<0 THEN -quantity ELSE 0 END)
                         OVER (PARTITION BY biz_date,station_name,item_name,unit) AS reductions,
                       COALESCE(SUM(GREATEST(quantity-COALESCE(recv_qty,0),0))
                         OVER (PARTITION BY biz_date,station_name,item_name,unit
                               ORDER BY submitted_at DESC,id DESC ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING),0) AS newer
                FROM pur_req_entry WHERE deleted=0 AND status='approved'
            )
            SELECT id,biz_date,station_name,category_name,item_name,unit,received_qty,person_name,note,submitted_at,
                   quantity - LEAST(GREATEST(quantity-received_qty,0),GREATEST(reductions-newer,0)) AS quantity
            FROM approved WHERE quantity>0
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final FileStorage fileStorage;
    private final LlmDocumentClient llmDocumentClient;
    private final LlmProperties llmProperties;
    private final ApplicationEventPublisher events;

    public DeliveryBoard board() {
        return board(null);
    }

    public List<DeliveryMatchInfo> candidates(String keyword, String date) {
        String wantedDate = text(date);
        String wanted = matchKey(text(keyword));
        List<DeliveryMatchInfo> matches = new ArrayList<>();
        for (DeliveryMatchInfo candidate : approvedCandidates(wantedDate)) {
            if (candidate.getQuantity().signum() == 0) continue;
            if (!wanted.isEmpty() && matchScore(candidate.getItemName(), wanted) < 0) {
                continue;
            }
            matches.add(candidate);
        }
        matches.sort((left, right) -> {
            int score = Integer.compare(
                    wanted.isEmpty() ? 0 : matchScore(left.getItemName(), wanted),
                    wanted.isEmpty() ? 0 : matchScore(right.getItemName(), wanted));
            if (score != 0) {
                return score;
            }
            int day = right.getDate().compareTo(left.getDate());
            if (day != 0) {
                return day;
            }
            int department = text(left.getDepartment()).compareTo(text(right.getDepartment()));
            return department != 0 ? department : text(left.getItemName()).compareTo(text(right.getItemName()));
        });
        return matches.size() > 100 ? new ArrayList<>(matches.subList(0, 100)) : matches;
    }

    @Transactional
    public DeliveryBoard upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw bad("请选择送货单图片");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw bad("送货单图片不能超过 20MB");
        }
        String filename = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "delivery.jpg";
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        String lowerName = filename.toLowerCase(Locale.ROOT);
        boolean image = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp").contains(contentType)
                || lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg")
                || lowerName.endsWith(".png") || lowerName.endsWith(".webp");
        if (!image) {
            throw bad("仅支持 JPG、PNG、WebP 格式的送货单图片");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw bad("读取送货单图片失败");
        }
        if (bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
            throw bad("送货单图片为空或超过 20MB");
        }
        String hash = sha256(bytes);
        List<Map<String, Object>> duplicated = jdbc.queryForList("""
                        SELECT id, delivery_no FROM pur_delivery
                        WHERE deleted = 0 AND file_hash = ? ORDER BY id DESC LIMIT 1
                        """, hash);
        if (!duplicated.isEmpty()) {
            Map<String, Object> old = duplicated.get(0);
            String oldNo = old.get("delivery_no") == null ? "未填单号" : String.valueOf(old.get("delivery_no"));
            throw bad("这张送货单图片已经导入过（记录 #" + old.get("id") + "，单号 " + oldNo + "），请打开原单继续处理");
        }

        String attachUrl = fileStorage.save(bytes, filename);
        RecognizeResult recognized = null;
        List<String> notes = new ArrayList<>();
        try {
            recognized = llmDocumentClient.recognize(new RecognizeRequest(bytes, contentType, "DELIVERY"));
        } catch (RuntimeException exception) {
            log.warn("delivery recognize failed: {}", exception.getMessage());
            notes.add("识别失败，请手工补录明细");
        }
        if (recognized == null) {
            notes.add("未取得识别结果，请手工补录");
        } else {
            if (recognized.lines() == null || recognized.lines().isEmpty()) {
                notes.add("未识别到明细，请手工补录");
            }
        }
        String note = clip(String.join("；", notes), 500);
        Actor actor = actor();
        String supplier = recognized == null ? "" : clip(text(recognized.supplierName()), 128);
        String deliveryNo = recognized == null ? "" : clip(text(recognized.documentNo()), 64);
        String customer = recognized == null ? "度假酒店" : clip(text(recognized.customerName()), 128);
        if (customer.isEmpty()) {
            customer = "度假酒店";
        }
        LocalDate deliveryDate = recognized == null ? LocalDate.now(ZONE)
                : parseRecognizedDate(recognized.documentDate(), LocalDate.now(ZONE));
        List<DeliveryLineRequest> lines = recognizedLines(recognized);
        BigDecimal total = totalOf(lines);
        if (total == null && recognized != null && recognized.totalAmount() != null) {
            total = recognized.totalAmount().setScale(2, RoundingMode.HALF_UP);
        }
        String rawJson = rawJson(recognized, note);
        jdbc.update("""
                        INSERT INTO pur_delivery
                        (delivery_no, delivery_date, supplier_name, customer_name, total_amount, attach_url, raw_json,
                         raw_text, confidence, recognition_note, file_hash, status, remark, create_by)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,'DRAFT','',?)
                        """,
                emptyToNull(deliveryNo), java.sql.Date.valueOf(deliveryDate), supplier, customer, total, attachUrl,
                rawJson, recognized == null ? null : clip(recognized.rawText(), 60000), confidence(recognized),
                emptyToNull(note), hash, actor.name());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (int index = 0; index < lines.size(); index++) {
            insertLine(id, index + 1, lines.get(index));
        }
        ensureSupplier(supplier, actor.name());
        return board(id);
    }

    @Transactional
    public DeliveryBoard createBlank() {
        jdbc.update("""
                        INSERT INTO pur_delivery
                        (delivery_date, supplier_name, customer_name, status, remark, create_by)
                        VALUES (?, '', '度假酒店', 'DRAFT', '', ?)
                        """,
                java.sql.Date.valueOf(LocalDate.now(ZONE)), actor().name());
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return board(id);
    }

    @Transactional
    public DeliveryBoard saveDraft(Long id, DeliverySaveRequest request) {
        DeliveryView existing = requireDraft(id);
        if (request == null) {
            throw bad("请填写送货单内容");
        }
        String supplier = text(request.getSupplierName());
        String deliveryNo = text(request.getDeliveryNo());
        String customer = text(request.getCustomerName());
        String remark = text(request.getRemark());
        if (supplier.length() > 128) {
            throw bad("供应商名称请控制在 128 字以内");
        }
        if (deliveryNo.length() > 64) {
            throw bad("送货单号请控制在 64 字以内");
        }
        if (customer.length() > 128) {
            throw bad("客户名称请控制在 128 字以内");
        }
        if (remark.length() > 255) {
            throw bad("送货单备注请控制在 255 字以内");
        }
        LocalDate deliveryDate = requireDate(request.getDeliveryDate());
        checkDuplicateConfirmed(supplier, deliveryNo, existing.getId());
        List<DeliveryLineRequest> rawLines = request.getLines() == null ? List.of() : request.getLines();
        Set<String> entryIds = new HashSet<>();
        for (DeliveryLineRequest line : rawLines) {
            if (line == null || line.getMatches() == null) continue;
            for (DeliveryLineMatchRequest match : line.getMatches()) {
                if (match != null && StringUtils.hasText(match.getEntryId())) {
                    entryIds.add(text(match.getEntryId()));
                }
            }
        }
        Map<String, DeliveryMatchInfo> candidates = approvedCandidates(entryIds);
        List<UnitFactor> factors = candidates.isEmpty() ? List.of() : loadUnitConversions();
        List<DeliveryLineRequest> lines = new ArrayList<>();
        for (int index = 0; index < rawLines.size(); index++) {
            lines.add(normalizeLine(rawLines.get(index), index + 1, candidates, factors));
        }
        BigDecimal total = totalOf(lines);
        Actor actor = actor();
        jdbc.update("""
                DELETE m FROM pur_delivery_match m
                JOIN pur_delivery_line l ON l.id = m.delivery_line_id
                WHERE l.delivery_id = ?
                """, id);
        jdbc.update("DELETE FROM pur_delivery_line WHERE delivery_id = ?", id);
        for (int index = 0; index < lines.size(); index++) {
            DeliveryLineRequest line = lines.get(index);
            long lineId = insertLine(id, index + 1, line);
            for (DeliveryLineMatchRequest match : line.getMatches()) {
                insertMatch(lineId, match);
            }
        }
        jdbc.update("""
                        UPDATE pur_delivery
                        SET delivery_no = ?, delivery_date = ?, supplier_name = ?, customer_name = ?,
                            total_amount = ?, remark = ?, update_by = ?, update_time = ?
                        WHERE id = ? AND status = 'DRAFT' AND deleted = 0
                        """,
                emptyToNull(deliveryNo), java.sql.Date.valueOf(deliveryDate), supplier, customer, total,
                remark, actor.name(), Timestamp.valueOf(LocalDateTime.now(ZONE)), id);
        ensureSupplier(supplier, actor.name());
        return board(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeliveryBoard confirm(Long id) {
        DeliveryView delivery = requireDraft(id);
        if (delivery.getLines().isEmpty()) {
            throw bad("至少需要一条送货明细才能确认实收");
        }
        requireDate(delivery.getDeliveryDate());
        String supplier = text(delivery.getSupplierName());
        String deliveryNo = text(delivery.getDeliveryNo());
        if (supplier.isEmpty()) {
            throw bad("确认实收前请填写供应商");
        }
        // Serialize confirmations for the same supplier before checking the bill number.
        if (StringUtils.hasText(deliveryNo)) {
            ensureSupplier(supplier, actor().name());
            jdbc.queryForList("""
                    SELECT id FROM md_supplier
                    WHERE supplier_name = ? AND deleted = 0 ORDER BY id FOR UPDATE
                    """, Long.class, supplier);
        }
        checkDuplicateConfirmed(supplier, deliveryNo, id);
        // Use one lock order across bills that match the same requisitions.
        List<String> entryIds = delivery.getLines().stream().flatMap(line -> line.getMatches().stream())
                .map(DeliveryLineMatch::getEntryId).distinct().sorted().toList();
        for (String entryId : entryIds) {
            jdbc.queryForList("SELECT id FROM pur_req_entry WHERE id = ? FOR UPDATE", String.class, entryId);
        }
        Map<String, DeliveryMatchInfo> candidates = approvedCandidates(new HashSet<>(entryIds));
        Map<String, BigDecimal> currentQty = new LinkedHashMap<>();
        Map<String, BigDecimal> currentAmount = new LinkedHashMap<>();
        for (int index = 0; index < delivery.getLines().size(); index++) {
            DeliveryLineView line = delivery.getLines().get(index);
            if (line.getQty() == null || line.getQty().signum() <= 0) {
                throw bad("第 " + (index + 1) + " 行：数量必须大于 0");
            }
            if (line.getAmount() == null) {
                throw bad("第 " + (index + 1) + " 行：缺少金额，请先保存单价或金额");
            }
            if (line.getMatches().isEmpty()) {
                if ("EXTRA".equals(line.getMatchType())) {
                    continue;
                }
                throw bad("第 " + (index + 1) + " 行：请匹配申报，或标记为额外到货");
            }
            for (DeliveryLineMatch match : line.getMatches()) {
                if (match.getReceivedQty() == null || match.getReceivedQty().signum() <= 0) {
                    throw bad("第 " + (index + 1) + " 行：匹配的计收数量必须大于 0");
                }
                if (match.getAmount() == null) {
                    throw bad("第 " + (index + 1) + " 行：匹配的金额分摊缺失，请重新保存送货单");
                }
                DeliveryMatchInfo candidate = candidates.get(match.getEntryId());
                if (candidate == null || candidate.getQuantity().signum() == 0) {
                    throw bad("第 " + (index + 1) + " 行：匹配的申报不可用，请重新核对减量及审核状态");
                }
                if (!candidate.getUnit().equals(match.getReceivedUnit())) {
                    throw bad("第 " + (index + 1) + " 行：申报单位已变化，请重新匹配后保存");
                }
                currentQty.merge(candidate.getId(), match.getReceivedQty(), BigDecimal::add);
                currentAmount.merge(candidate.getId(), match.getAmount(), BigDecimal::add);
            }
        }
        LocalDateTime now = LocalDateTime.now(ZONE);
        Timestamp nowStamp = Timestamp.valueOf(now);
        int changed = jdbc.update("""
                        UPDATE pur_delivery
                        SET status = 'CONFIRMED', confirmed_by = ?, confirmed_at = ?, update_by = ?, update_time = ?,
                            total_amount = ?
                        WHERE id = ? AND status = 'DRAFT' AND deleted = 0
                        """,
                actor().name(), nowStamp, actor().name(), nowStamp, totalOfView(delivery.getLines()), id);
        if (changed != 1) {
            throw bad("送货单状态已变化，请刷新后重试");
        }
        String at = now.format(STAMP);
        for (Map.Entry<String, BigDecimal> entry : currentQty.entrySet()) {
            recalculateEntry(entry.getKey(), actor().name(), at, deliveryNo,
                    entry.getValue(), currentAmount.getOrDefault(entry.getKey(), BigDecimal.ZERO));
        }
        notifyKitchenChanged();
        return board(id);
    }

    @Transactional
    public void deleteDraft(Long id) {
        lockDraft(id, true);
        Timestamp now = Timestamp.valueOf(LocalDateTime.now(ZONE));
        jdbc.update("""
                DELETE m FROM pur_delivery_match m
                JOIN pur_delivery_line l ON l.id = m.delivery_line_id
                WHERE l.delivery_id = ?
                """, id);
        jdbc.update("UPDATE pur_delivery_line SET deleted = 1 WHERE delivery_id = ?", id);
        jdbc.update("""
                        UPDATE pur_delivery
                        SET deleted = 1, update_by = ?, update_time = ?
                        WHERE id = ? AND status = 'DRAFT' AND deleted = 0
                        """,
                actor().name(), now, id);
    }

    private DeliveryBoard board(Long selectedId) {
        DeliveryBoard board = new DeliveryBoard();
        board.setDeliveries(loadDeliveries(null));
        board.setUnitConversions(loadUnitConversions());
        board.setSuppliers(jdbc.query("""
                        SELECT supplier_name FROM md_supplier
                        WHERE deleted = 0 AND status = 1 ORDER BY supplier_name
                        """, (rs, rowNum) -> rs.getString(1)));
        board.setSelectedId(selectedId);
        board.setRecognitionMode(remoteReady() ? "remote" : "mock");
        board.setServerNow(LocalDateTime.now(ZONE).format(STAMP));
        return board;
    }

    private List<DeliveryView> loadDeliveries(Long deliveryId) {
        Object[] params = deliveryId == null ? new Object[0] : new Object[]{deliveryId};
        List<DeliveryView> deliveries = jdbc.query("""
                        SELECT id, delivery_no, delivery_date, supplier_name, customer_name, total_amount,
                               attach_url, raw_text, recognition_note, confidence, status, remark,
                               create_by, create_time, confirmed_by, confirmed_at
                        FROM pur_delivery
                        WHERE deleted = 0
                        """ + (deliveryId == null ? "" : " AND id = ?")
                        + " ORDER BY CASE WHEN status = 'DRAFT' THEN 0 ELSE 1 END, create_time DESC, id DESC",
                (rs, rowNum) -> mapDelivery(rs), params);
        if (deliveries.isEmpty()) {
            return deliveries;
        }
        Map<Long, DeliveryView> byId = new HashMap<>();
        for (DeliveryView delivery : deliveries) {
            byId.put(delivery.getId(), delivery);
        }
        Map<Long, DeliveryLineView> lineById = new HashMap<>();
        jdbc.query("""
                        SELECT id, delivery_id, line_no, product_name, unit, qty, unit_price, amount, remark_line,
                               match_type
                        FROM pur_delivery_line l
                        WHERE l.deleted = 0 AND EXISTS (
                            SELECT 1 FROM pur_delivery d WHERE d.id=l.delivery_id AND d.deleted=0)
                        """ + (deliveryId == null ? "" : " AND l.delivery_id = ?")
                        + " ORDER BY delivery_id, line_no, id", rs -> {
            DeliveryView delivery = byId.get(rs.getLong("delivery_id"));
            if (delivery == null) {
                return;
            }
            DeliveryLineView line = new DeliveryLineView();
            line.setId(rs.getLong("id"));
            int lineNo = rs.getInt("line_no");
            line.setLineNo(rs.wasNull() ? null : lineNo);
            line.setProductName(rs.getString("product_name"));
            line.setUnit(rs.getString("unit"));
            line.setQty(plain(rs.getBigDecimal("qty")));
            line.setUnitPrice(plain(rs.getBigDecimal("unit_price")));
            line.setAmount(plain(rs.getBigDecimal("amount")));
            line.setRemark(rs.getString("remark_line"));
            line.setMatchType(rs.getString("match_type") == null ? "UNMATCHED" : rs.getString("match_type"));
            delivery.getLines().add(line);
            lineById.put(line.getId(), line);
        }, params);
        Set<String> matchedIds = new HashSet<>();
        jdbc.query("""
                        SELECT m.id, m.delivery_line_id, m.entry_id, m.received_qty, m.received_unit, m.amount
                        FROM pur_delivery_match m
                        JOIN pur_delivery_line l ON l.id = m.delivery_line_id
                        JOIN pur_delivery d ON d.id=l.delivery_id AND d.deleted=0
                        WHERE l.deleted = 0
                        """ + (deliveryId == null ? "" : " AND l.delivery_id = ?")
                        + " ORDER BY m.id", rs -> {
            DeliveryLineView line = lineById.get(rs.getLong("delivery_line_id"));
            if (line == null) {
                return;
            }
            DeliveryLineMatch match = new DeliveryLineMatch();
            match.setId(rs.getLong("id"));
            match.setEntryId(rs.getString("entry_id"));
            match.setReceivedQty(plain(rs.getBigDecimal("received_qty")));
            match.setReceivedUnit(rs.getString("received_unit"));
            match.setAmount(plain(rs.getBigDecimal("amount")));
            matchedIds.add(match.getEntryId());
            line.getMatches().add(match);
        }, params);
        Map<String, DeliveryMatchInfo> candidates = approvedCandidates(matchedIds);
        for (DeliveryView delivery : deliveries) {
            for (DeliveryLineView line : delivery.getLines()) {
                if (!line.getMatches().isEmpty()) {
                    line.getMatches().forEach(match -> match.setEntry(candidates.get(match.getEntryId())));
                    line.setMatchType("REQ");
                } else if (!"EXTRA".equals(line.getMatchType())) {
                    line.setMatchType("UNMATCHED");
                }
            }
        }
        return deliveries;
    }

    private DeliveryView mapDelivery(ResultSet rs) throws SQLException {
        DeliveryView delivery = new DeliveryView();
        delivery.setId(rs.getLong("id"));
        delivery.setDeliveryNo(rs.getString("delivery_no"));
        delivery.setDeliveryDate(dateText(rs.getDate("delivery_date")));
        delivery.setSupplierName(rs.getString("supplier_name"));
        delivery.setCustomerName(rs.getString("customer_name"));
        delivery.setTotalAmount(plain(rs.getBigDecimal("total_amount")));
        delivery.setAttachUrl(rs.getString("attach_url"));
        delivery.setRawText(rs.getString("raw_text"));
        delivery.setRecognitionNote(DeliveryRecognitionNote.normalize(rs.getString("recognition_note")));
        delivery.setConfidence(plain(rs.getBigDecimal("confidence")));
        delivery.setStatus(rs.getString("status"));
        delivery.setRemark(rs.getString("remark"));
        delivery.setCreateBy(rs.getString("create_by"));
        delivery.setCreateTime(stamp(rs, "create_time"));
        delivery.setConfirmedBy(rs.getString("confirmed_by"));
        delivery.setConfirmedAt(stamp(rs, "confirmed_at"));
        return delivery;
    }

    private List<DeliveryMatchInfo> approvedCandidates(String date) {
        String select = CANDIDATE_SELECT;
        Object[] params = new Object[0];
        if (!date.isEmpty()) {
            if (!date.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return List.of();
            }
            try {
                params = new Object[]{LocalDate.parse(date)};
            } catch (DateTimeParseException invalid) {
                return List.of();
            }
            select = select.replace("WHERE deleted=0 AND status='approved'",
                    "WHERE deleted=0 AND status='approved' AND biz_date=?");
        }
        return jdbc.query(select + " ORDER BY biz_date DESC, submitted_at DESC, id",
                (rs, rowNum) -> mapCandidate(rs), params);
    }

    private Map<String, DeliveryMatchInfo> approvedCandidates(Set<String> ids) {
        Map<String, DeliveryMatchInfo> candidates = new HashMap<>();
        if (!ids.isEmpty()) {
            String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            jdbc.query(CANDIDATE_SELECT + " AND id IN (" + marks + ")", rs -> {
                DeliveryMatchInfo candidate = mapCandidate(rs);
                candidates.put(candidate.getId(), candidate);
            }, ids.toArray());
        }
        return candidates;
    }

    private DeliveryMatchInfo mapCandidate(ResultSet rs) throws SQLException {
        DeliveryMatchInfo candidate = new DeliveryMatchInfo();
        candidate.setId(rs.getString("id"));
        candidate.setDate(rs.getDate("biz_date").toLocalDate().toString());
        candidate.setDepartment(rs.getString("station_name"));
        candidate.setCategory(rs.getString("category_name"));
        candidate.setItemName(rs.getString("item_name"));
        candidate.setQuantity(plain(rs.getBigDecimal("quantity")));
        candidate.setUnit(rs.getString("unit"));
        BigDecimal received = plain(rs.getBigDecimal("received_qty"));
        candidate.setReceivedQty(received == null ? BigDecimal.ZERO : received);
        candidate.setRemainingQty(plain(candidate.getQuantity().subtract(candidate.getReceivedQty())));
        candidate.setPerson(rs.getString("person_name"));
        candidate.setNote(rs.getString("note"));
        return candidate;
    }

    private List<UnitFactor> loadUnitConversions() {
        return jdbc.query("""
                        SELECT from_unit, to_unit, factor FROM md_unit_convert
                        WHERE deleted = 0 ORDER BY id
                        """,
                (rs, rowNum) -> {
                    UnitFactor unit = new UnitFactor();
                    unit.setFromUnit(rs.getString("from_unit"));
                    unit.setToUnit(rs.getString("to_unit"));
                    unit.setFactor(plain(rs.getBigDecimal("factor")));
                    return unit;
                });
    }

    private List<DeliveryLineRequest> recognizedLines(RecognizeResult recognized) {
        List<DeliveryLineRequest> lines = new ArrayList<>();
        if (recognized == null || recognized.lines() == null) {
            return lines;
        }
        int index = 1;
        for (RecognizeLine source : recognized.lines()) {
            if (source == null) {
                index++;
                continue;
            }
            DeliveryLineRequest line = new DeliveryLineRequest();
            line.setLineNo(source.lineNo() == null ? index : source.lineNo());
            String name = text(source.productName());
            line.setProductName(clip(name.isEmpty() ? "未识别品名" : name, 128));
            line.setUnit(clip(text(source.unit()), 32));
            line.setQty(source.qty() != null && source.qty().signum() > 0
                    ? plain(source.qty().setScale(3, RoundingMode.HALF_UP)) : null);
            line.setUnitPrice(source.unitPrice() == null ? null : plain(source.unitPrice()));
            line.setAmount(source.amount() == null ? null : plain(source.amount()));
            line.setRemark(clip(text(source.remark()), 255));
            line.setMatchType("UNMATCHED");
            normalizeMoney(line);
            lines.add(line);
            index++;
        }
        return lines;
    }

    private DeliveryLineRequest normalizeLine(DeliveryLineRequest raw, int displayedNo,
                                              Map<String, DeliveryMatchInfo> candidates, List<UnitFactor> factors) {
        if (raw == null) {
            throw bad("第 " + displayedNo + " 行明细为空");
        }
        DeliveryLineRequest line = new DeliveryLineRequest();
        line.setLineNo(displayedNo);
        String name = text(raw.getProductName());
        String unit = text(raw.getUnit());
        String remark = text(raw.getRemark());
        if (name.isEmpty() || name.length() > 128) {
            throw bad("第 " + displayedNo + " 行：请填写 1–128 字的商品名称");
        }
        if (unit.isEmpty() || unit.length() > 32) {
            throw bad("第 " + displayedNo + " 行：请填写 1–32 字的单位");
        }
        if (raw.getQty() == null || raw.getQty().signum() <= 0) {
            throw bad("第 " + displayedNo + " 行：数量必须大于 0");
        }
        BigDecimal qty = raw.getQty().setScale(3, RoundingMode.HALF_UP);
        if (qty.signum() <= 0) {
            throw bad("第 " + displayedNo + " 行：数量必须大于 0");
        }
        if (remark.length() > 255) {
            throw bad("第 " + displayedNo + " 行：备注请控制在 255 字以内");
        }
        if (raw.getUnitPrice() != null && raw.getUnitPrice().signum() < 0) {
            throw bad("第 " + displayedNo + " 行：单价不能为负数");
        }
        if (raw.getAmount() != null && raw.getAmount().signum() < 0) {
            throw bad("第 " + displayedNo + " 行：金额不能为负数");
        }
        line.setProductName(name);
        line.setUnit(unit);
        line.setQty(plain(qty));
        line.setUnitPrice(raw.getUnitPrice() == null ? null : raw.getUnitPrice().setScale(2, RoundingMode.HALF_UP));
        line.setAmount(raw.getAmount() == null ? null : raw.getAmount().setScale(2, RoundingMode.HALF_UP));
        line.setRemark(remark);
        normalizeMoney(line);

        String matchType = text(raw.getMatchType()).toUpperCase(Locale.ROOT);
        List<DeliveryLineMatchRequest> rawMatches = raw.getMatches() == null ? List.of() : raw.getMatches();
        if (rawMatches.isEmpty()) {
            if ("EXTRA".equals(matchType)) {
                line.setMatchType("EXTRA");
            } else {
                line.setMatchType("UNMATCHED");
            }
            return line;
        }

        line.setMatchType("REQ");
        Set<String> seen = new HashSet<>();
        List<DeliveryLineMatchRequest> matches = new ArrayList<>();
        List<BigDecimal> weights = new ArrayList<>();
        for (DeliveryLineMatchRequest source : rawMatches) {
            if (source == null) {
                throw bad("第 " + displayedNo + " 行：匹配明细为空");
            }
            String entryId = text(source.getEntryId());
            if (entryId.isEmpty() || !seen.add(entryId)) {
                throw bad("第 " + displayedNo + " 行：同一申报不能重复匹配");
            }
            DeliveryMatchInfo candidate = candidates.get(entryId);
            if (candidate == null) {
                throw bad("第 " + displayedNo + " 行：匹配的申报不可用，请重新核对减量及审核状态");
            }
            BigDecimal received = source.getReceivedQty();
            if (received == null && rawMatches.size() == 1) {
                received = convert(line.getQty(), line.getUnit(), candidate.getUnit(), factors);
            }
            if (received == null || received.signum() <= 0) {
                throw bad("第 " + displayedNo + " 行：请为匹配的申报填写计收数量（" + candidate.getUnit() + "）");
            }
            received = received.setScale(3, RoundingMode.HALF_UP);
            if (received.signum() <= 0) {
                throw bad("第 " + displayedNo + " 行：计收数量必须大于 0");
            }
            DeliveryLineMatchRequest match = new DeliveryLineMatchRequest();
            match.setEntryId(candidate.getId());
            match.setReceivedQty(plain(received));
            match.setReceivedUnit(candidate.getUnit());
            matches.add(match);
            weights.add(convert(received, candidate.getUnit(), line.getUnit(), factors));
        }

        boolean weightsKnown = true;
        BigDecimal totalWeight = BigDecimal.ZERO;
        for (BigDecimal weight : weights) {
            if (weight == null) {
                weightsKnown = false;
            } else {
                totalWeight = totalWeight.add(weight);
            }
        }
        if (totalWeight.compareTo(line.getQty().add(new BigDecimal("0.0005"))) > 0) {
            throw bad("第 " + displayedNo + " 行：各申报的计收数量合计 "
                    + plain(totalWeight).toPlainString() + " " + line.getUnit()
                    + "，不能超过送货数量 " + plain(line.getQty()).toPlainString() + " " + line.getUnit());
        }
        if (line.getAmount() != null) {
            List<BigDecimal> shares = weightsKnown ? weights : matches.stream()
                    .map(DeliveryLineMatchRequest::getReceivedQty).toList();
            BigDecimal denominator = weightsKnown ? line.getQty()
                    : shares.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            // Round the cumulative share so splitting a line never creates extra cents.
            BigDecimal cumulativeWeight = BigDecimal.ZERO;
            BigDecimal previousAmount = BigDecimal.ZERO;
            for (int index = 0; index < matches.size(); index++) {
                cumulativeWeight = cumulativeWeight.add(shares.get(index)).min(denominator);
                BigDecimal cumulativeAmount = line.getAmount().multiply(cumulativeWeight)
                        .divide(denominator, 2, RoundingMode.HALF_UP);
                matches.get(index).setAmount(plain(cumulativeAmount.subtract(previousAmount)));
                previousAmount = cumulativeAmount;
            }
        }
        line.setMatches(matches);
        return line;
    }

    private void normalizeMoney(DeliveryLineRequest line) {
        if (line.getQty() != null && line.getQty().signum() > 0) {
            if (line.getAmount() == null && line.getUnitPrice() != null) {
                line.setAmount(line.getQty().multiply(line.getUnitPrice()).setScale(2, RoundingMode.HALF_UP));
            }
            if (line.getUnitPrice() == null && line.getAmount() != null) {
                line.setUnitPrice(line.getAmount().divide(line.getQty(), 2, RoundingMode.HALF_UP));
            }
        }
        if (line.getAmount() != null) {
            line.setAmount(line.getAmount().setScale(2, RoundingMode.HALF_UP));
        }
        if (line.getUnitPrice() != null) {
            line.setUnitPrice(line.getUnitPrice().setScale(2, RoundingMode.HALF_UP));
        }
    }

    private long insertLine(long deliveryId, int lineNo, DeliveryLineRequest line) {
        jdbc.update("""
                        INSERT INTO pur_delivery_line
                        (delivery_id, line_no, product_name, unit, qty, unit_price, amount, remark_line, match_type)
                        VALUES (?,?,?,?,?,?,?,?,?)
                        """,
                deliveryId, lineNo, line.getProductName(), line.getUnit(), line.getQty(), line.getUnitPrice(),
                line.getAmount(), text(line.getRemark()),
                line.getMatchType() == null ? "UNMATCHED" : line.getMatchType());
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private void insertMatch(long lineId, DeliveryLineMatchRequest match) {
        jdbc.update("""
                        INSERT INTO pur_delivery_match
                        (delivery_line_id, entry_id, received_qty, received_unit, amount)
                        VALUES (?,?,?,?,?)
                        """,
                lineId, match.getEntryId(), match.getReceivedQty(),
                text(match.getReceivedUnit()), match.getAmount());
    }

    private void lockDraft(Long id, boolean failFast) {
        if (id == null) {
            throw bad("缺少送货单编号");
        }
        List<String> statuses;
        try {
            statuses = jdbc.queryForList(
                    "SELECT status FROM pur_delivery WHERE id = ? AND deleted = 0 FOR UPDATE"
                            + (failFast ? " NOWAIT" : ""), String.class, id);
        } catch (DataAccessException ex) {
            // MySQL ER_LOCK_NOWAIT
            if (failFast && ex.getMostSpecificCause() instanceof SQLException sql && sql.getErrorCode() == 3572) {
                throw bad("这张送货单正在处理中，请稍后刷新再试");
            }
            throw ex;
        }
        if (statuses.isEmpty()) {
            throw bad("送货单不存在");
        }
        if (!"DRAFT".equals(statuses.get(0))) {
            throw bad("已实收的送货单不能修改或删除");
        }
    }

    private DeliveryView requireDraft(Long id) {
        lockDraft(id, false);
        DeliveryView delivery = loadDeliveries(id).stream().findFirst().orElse(null);
        if (delivery == null) {
            throw bad("送货单不存在");
        }
        return delivery;
    }

    private void checkDuplicateConfirmed(String supplier, String deliveryNo, Long excludeId) {
        if (!StringUtils.hasText(deliveryNo)) {
            return;
        }
        Integer count = jdbc.queryForObject("""
                        SELECT COUNT(*) FROM pur_delivery
                        WHERE deleted = 0 AND status = 'CONFIRMED' AND supplier_name = ? AND delivery_no = ? AND id <> ?
                        """, Integer.class, supplier, deliveryNo, excludeId);
        if (count != null && count > 0) {
            throw bad("该供应商、该送货单号已有已确认记录，请勿重复实收");
        }
    }

    private void recalculateEntry(String entryId, String actor, String at, String deliveryNo,
                                  BigDecimal currentQty, BigDecimal currentAmount) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT unit FROM pur_req_entry WHERE id = ? AND deleted = 0 FOR UPDATE
                """, entryId);
        if (rows.isEmpty()) {
            throw bad("匹配的申报已不存在");
        }
        String unit = String.valueOf(rows.get(0).get("unit"));
        BigDecimal totalQty = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(m.received_qty), 0)
                        FROM pur_delivery_match m
                        JOIN pur_delivery_line l ON l.id = m.delivery_line_id
                        JOIN pur_delivery d ON d.id = l.delivery_id
                        WHERE l.deleted = 0 AND d.deleted = 0 AND d.status = 'CONFIRMED'
                          AND m.entry_id = ?
                        """, BigDecimal.class, entryId);
        if (totalQty == null) {
            totalQty = BigDecimal.ZERO;
        }
        BigDecimal totalAmount = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(m.amount), 0)
                        FROM pur_delivery_match m
                        JOIN pur_delivery_line l ON l.id = m.delivery_line_id
                        JOIN pur_delivery d ON d.id = l.delivery_id
                        WHERE l.deleted = 0 AND d.deleted = 0 AND d.status = 'CONFIRMED'
                          AND m.entry_id = ?
                        """, BigDecimal.class, entryId);
        if (totalAmount == null) {
            totalAmount = BigDecimal.ZERO;
        }
        BigDecimal unitPrice = totalQty.signum() > 0
                ? totalAmount.divide(totalQty, 6, RoundingMode.HALF_UP) : null;
        java.sql.Timestamp receivedAt = java.sql.Timestamp.valueOf(LocalDateTime.parse(at));
        jdbc.update("""
                        UPDATE pur_req_entry
                        SET recv_unit = ?, recv_qty = ?, unit_price = ?, amount = ?, received_at = ?
                        WHERE id = ?
                        """,
                unit, plain(totalQty), unitPrice == null ? null : plain(unitPrice), plain(totalAmount), receivedAt, entryId);
        String reason = "送货单 " + (deliveryNo.isEmpty() ? "未填单号" : deliveryNo)
                + " 本次实收 " + plain(currentQty).toPlainString() + " " + unit
                + "，累计实收 " + plain(totalQty).toPlainString() + " " + unit
                + "，累计金额 " + plain(totalAmount).toPlainString();
        appendHistory(entryId, "实收回填", actor, at, reason);
    }

    private void appendHistory(String entryId, String action, String actor, String at, String reason) {
        List<String> rows = jdbc.query("SELECT history_json FROM pur_req_entry WHERE id = ?",
                (rs, rowNum) -> rs.getString(1), entryId);
        if (rows.isEmpty()) {
            return;
        }
        try {
            List<Map<String, Object>> history = objectMapper.readValue(rows.get(0), HISTORY);
            if (history == null) {
                history = new ArrayList<>();
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("action", action);
            item.put("actor", actor);
            item.put("at", at);
            item.put("reason", reason);
            history.add(item);
            jdbc.update("UPDATE pur_req_entry SET history_json = ? WHERE id = ?",
                    objectMapper.writeValueAsString(history), entryId);
        } catch (Exception exception) {
            throw bad("申报实收记录没有保存成功");
        }
    }

    private void notifyKitchenChanged() {
        events.publishEvent(new KitchenEvents.Changed());
        jdbc.update("""
                INSERT INTO pur_kitchen_clock (id, updated_at) VALUES (1, NOW(3))
                ON DUPLICATE KEY UPDATE updated_at = NOW(3)
                """);
    }

    private void ensureSupplier(String supplier, String actor) {
        if (!StringUtils.hasText(supplier)) {
            return;
        }
        jdbc.update("""
                        INSERT INTO md_supplier (supplier_name, status, remark, create_by)
                        SELECT ?, 1, '由送货单自动登记', ?
                        WHERE NOT EXISTS (SELECT 1 FROM md_supplier WHERE supplier_name = ? AND deleted = 0)
                        """,
                clip(supplier, 128), actor, clip(supplier, 128));
    }

    private BigDecimal convert(BigDecimal qty, String fromUnit, String toUnit, List<UnitFactor> factors) {
        if (qty == null || fromUnit == null || toUnit == null) {
            return null;
        }
        String from = text(fromUnit);
        String to = text(toUnit);
        if (from.equalsIgnoreCase(to)) {
            return qty;
        }
        for (UnitFactor factor : factors) {
            if (from.equalsIgnoreCase(factor.getFromUnit()) && to.equalsIgnoreCase(factor.getToUnit())) {
                return qty.multiply(factor.getFactor());
            }
            if (to.equalsIgnoreCase(factor.getFromUnit()) && from.equalsIgnoreCase(factor.getToUnit())) {
                return qty.divide(factor.getFactor(), 6, RoundingMode.HALF_UP);
            }
        }
        return null;
    }

    private BigDecimal totalOf(List<DeliveryLineRequest> lines) {
        if (lines.isEmpty()) {
            return null;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (DeliveryLineRequest line : lines) {
            if (line.getAmount() == null) {
                return null;
            }
            total = total.add(line.getAmount());
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal totalOfView(List<DeliveryLineView> lines) {
        if (lines.isEmpty()) {
            return null;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (DeliveryLineView line : lines) {
            if (line.getAmount() == null) {
                return null;
            }
            total = total.add(line.getAmount());
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private String rawJson(RecognizeResult recognized, String note) {
        Map<String, Object> raw = new LinkedHashMap<>();
        if (recognized != null) {
            raw.put("rawText", recognized.rawText());
            raw.put("rawJson", recognized.rawJson());
            raw.put("confidence", recognized.confidence());
            raw.put("documentNo", recognized.documentNo());
            raw.put("documentDate", recognized.documentDate());
            raw.put("supplierName", recognized.supplierName());
            raw.put("customerName", recognized.customerName());
            raw.put("totalAmount", recognized.totalAmount());
            raw.put("lines", recognized.lines());
        }
        if (StringUtils.hasText(note)) {
            raw.put("note", note);
        }
        try {
            return objectMapper.writeValueAsString(raw);
        } catch (Exception exception) {
            return "{\"note\":\"识别结果无法序列化\"}";
        }
    }

    private BigDecimal confidence(RecognizeResult recognized) {
        if (recognized == null || recognized.confidence() == null) {
            return null;
        }
        return BigDecimal.valueOf(recognized.confidence()).setScale(4, RoundingMode.HALF_UP);
    }

    private LocalDate parseRecognizedDate(String value, LocalDate fallback) {
        String raw = text(value).replace('/', '-').replace('.', '-');
        if (raw.length() > 10) {
            raw = raw.substring(0, 10);
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            return fallback;
        }
    }

    private LocalDate requireDate(String value) {
        if (!StringUtils.hasText(value) || !value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw bad("送货日期应为 YYYY-MM-DD");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw bad("送货日期无效");
        }
    }

    private boolean remoteReady() {
        return StringUtils.hasText(llmProperties.getApiKey()) && StringUtils.hasText(llmProperties.getApiUrl());
    }

    private Actor actor() {
        LoginUser user = SecurityUtils.getLoginUser();
        String name = text(user.getRealName());
        if (name.isEmpty()) {
            name = text(user.getUsername());
        }
        return new Actor(user.getUserId(), name);
    }

    private static String matchKey(String raw) {
        String value = text(raw).toLowerCase(Locale.ROOT)
                .replaceAll("[（(][^）)]*[）)]", "")
                .replaceAll("[\\s\\-_/·.]+", "");
        // 供应商内部后缀：白菜SJP / 菜心LS。
        return value.replaceAll("[a-z0-9]+$", "");
    }

    private static int matchScore(String itemName, String wanted) {
        String key = matchKey(itemName);
        if (key.equals(wanted)) {
            return 0;
        }
        if (key.startsWith(wanted) || key.endsWith(wanted)) {
            return 1;
        }
        if (key.contains(wanted) || wanted.contains(key)) {
            return 2;
        }
        return -1;
    }

    private static String emptyToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    private static String clip(String value, int max) {
        String text = text(value);
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String dateText(java.sql.Date date) {
        return date == null ? null : date.toLocalDate().toString();
    }

    private String stamp(ResultSet rs, String column) throws SQLException {
        Timestamp timestamp = rs.getTimestamp(column);
        return timestamp == null ? null : timestamp.toInstant().atZone(ZONE).format(STAMP);
    }

    private static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }

    private record Actor(Long id, String name) {
    }
}
