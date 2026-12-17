package com.hotel.purchase.trace;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.purchase.requisition.KitchenEvents;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static com.hotel.purchase.trace.TraceImportModels.*;

@Service
@RequiredArgsConstructor
public class TraceImportService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> WEIGHT_UNITS = Set.of("斤", "公斤", "千克", "kg", "克", "g");
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    static LoginUser requireAdmin() {
        var user = SecurityUtils.getLoginUser();
        if (user.getRoles() == null || !user.getRoles().equals(List.of("ADMIN"))) {
            throw new BizException(HttpStatus.FORBIDDEN, "仅管理员可以导入或撤销追溯数据");
        }
        return user;
    }

    public void template(HttpServletResponse response) {
        requireAdmin();
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=precious-trace-import.xlsx");
        try {
            EasyExcel.write(response.getOutputStream(), TraceImportRow.class).sheet("期初与使用").doWrite(List.of());
        } catch (java.io.IOException exception) { throw bad("模板生成失败，请重试"); }
    }

    @Transactional(readOnly = true)
    public Preview preview(MultipartFile file) {
        requireAdmin();
        return validate(readFile(file));
    }

    @Transactional
    public ImportResult confirm(MultipartFile file, String fileHash, boolean usageExcludesLosses) {
        var user = requireAdmin();
        byte[] bytes = readFile(file);
        if (!hash(bytes).equals(fileHash)) throw bad("文件与预览不一致，请重新校验预览");
        Preview preview = validate(bytes);
        if (preview.errorCount() > 0) throw bad("文件仍有错误或重复行，请修正后重新预览；本次未导入任何记录");
        if (preview.rows().stream().anyMatch(row -> row.type().equals("USAGE")) && !usageExcludesLosses) {
            throw bad("请确认使用数量不包含另行登记的报损");
        }
        String batch = UUID.randomUUID().toString();
        String actor = text(user.getRealName()).isEmpty() ? user.getUsername() : user.getRealName();
        try {
            jdbc.update("""
                    INSERT INTO pur_trace_import_batch
                    (id,file_name,file_hash,row_count,usage_excludes_losses,status,imported_by,imported_account_id,imported_at)
                    VALUES (?,?,?,?,?,'ACTIVE',?,?,?)
                    """, batch, fileName(file), preview.fileHash(), preview.rows().size(), usageExcludesLosses,
                    actor, user.getUserId(), LocalDateTime.now(ZONE));
            for (var row : preview.rows()) {
                jdbc.update("""
                        INSERT INTO pur_trace_manual_event
                        (id,batch_id,event_type,occurred_at,item_name,department,quantity,unit,actor,source_no,source_line,remark,active_key,opening_key)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """, UUID.randomUUID().toString(), batch, row.type(), LocalDateTime.parse(row.occurredAt(), TIME),
                        row.itemName(), row.department(), row.quantity(), row.unit(), row.actor(), row.sourceNo(), row.sourceLine(), row.remark(),
                        sourceKey(row), openingKey(row));
            }
        } catch (DuplicateKeyException exception) {
            throw bad("这些来源行或期初已被其他操作导入，请重新预览；本次未导入任何记录");
        }
        signal();
        return new ImportResult(batch, preview.rows().size());
    }

    @Transactional(readOnly = true)
    public List<Batch> batches() {
        requireAdmin();
        return jdbc.query("""
                SELECT id,file_name,row_count,status,imported_by,imported_at,voided_by,voided_at,void_reason
                FROM pur_trace_import_batch ORDER BY imported_at DESC,id DESC LIMIT 50
                """, (rs, n) -> new Batch(rs.getString("id"), rs.getString("file_name"), rs.getInt("row_count"),
                rs.getString("status"), rs.getString("imported_by"), rs.getObject("imported_at", LocalDateTime.class),
                rs.getString("voided_by"), rs.getObject("voided_at", LocalDateTime.class), rs.getString("void_reason")));
    }

    @Transactional
    public void voidBatch(String id, String reason) {
        var user = requireAdmin();
        String why = text(reason);
        if (why.isEmpty() || why.length() > 500) throw bad("请填写 1 至 500 字的撤销原因");
        int changed = jdbc.update("""
                UPDATE pur_trace_import_batch SET status='VOID',voided_by=?,voided_at=?,void_reason=?
                WHERE id=? AND status='ACTIVE'
                """, user.getUsername(), LocalDateTime.now(ZONE), why, id);
        if (changed != 1) throw bad("批次不存在或已经撤销，请刷新列表");
        jdbc.update("UPDATE pur_trace_manual_event SET active_key=NULL,opening_key=NULL WHERE batch_id=?", id);
        signal();
    }

    private void signal() {
        jdbc.update("UPDATE pur_kitchen_clock SET updated_at=? WHERE id=1", LocalDateTime.now(ZONE));
        events.publishEvent(new KitchenEvents.Changed());
    }

    Preview validate(byte[] bytes) {
        List<CheckedRow> checked = new ArrayList<>();
        Set<String> precious = new HashSet<>(jdbc.query("SELECT item_name FROM pur_precious_name", (rs, n) -> rs.getString(1)));
        Set<String> departments = new HashSet<>(jdbc.query("SELECT station_name FROM sys_station WHERE deleted=0 AND status=1", (rs, n) -> rs.getString(1)));
        Set<String> knownUnits = new HashSet<>(jdbc.query("SELECT DISTINCT item_name,unit FROM pur_catalog_item", (rs, n) -> rs.getString(1) + "\u0000" + rs.getString(2)));
        Set<String> localSources = new HashSet<>(), localOpenings = new HashSet<>();
        try {
            EasyExcel.read(new ByteArrayInputStream(bytes), TraceImportRow.class, new AnalysisEventListener<TraceImportRow>() {
                @Override public void invoke(TraceImportRow row, AnalysisContext context) {
                    if (checked.size() >= 500) throw bad("每次最多导入 500 条，请拆分文件");
                    int line = context.readRowHolder().getRowIndex() + 1;
                    var result = checkRow(row, line, precious, departments, knownUnits);
                    var errors = new ArrayList<>(result.errors());
                    if (errors.isEmpty()) {
                        String source = sourceKey(result), opening = openingKey(result);
                        if (!localSources.add(source)) errors.add("文件内来源单号及行号重复");
                        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event WHERE active_key=?", Integer.class, source);
                        if (count != null && count > 0) errors.add("来源行已导入，请勿重复提交");
                        if (opening != null) {
                            if (!localOpenings.add(opening)) errors.add("文件内同一食材、部门、单位及日期的期初重复");
                            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event WHERE opening_key=?", Integer.class, opening);
                            if (exists != null && exists > 0) errors.add("该日期同一食材、部门及单位已有有效期初");
                        }
                    }
                    checked.add(new CheckedRow(result.rowNo(), result.type(), result.occurredAt(), result.itemName(), result.department(),
                            result.quantity(), result.unit(), result.actor(), result.sourceNo(), result.sourceLine(), result.remark(), errors));
                }
                @Override public void doAfterAllAnalysed(AnalysisContext context) { }
            }).sheet().doRead();
        } catch (Exception exception) {
            if (exception instanceof BizException business) throw business;
            throw bad("文件无法读取，请使用下载的 .xlsx 模板，业务时间列请设为文本；每次最多 500 条");
        }
        if (checked.isEmpty()) throw bad("文件没有数据，请在模板第一张工作表填写记录");
        int errors = (int) checked.stream().filter(row -> !row.errors().isEmpty()).count();
        return new Preview(hash(bytes), checked.size() - errors, errors, checked);
    }

    static CheckedRow checkRow(TraceImportRow row, int line, Set<String> precious, Set<String> departments, Set<String> units) {
        var errors = new ArrayList<String>();
        String type = switch (text(row.getType())) { case "期初", "OPENING" -> "OPENING"; case "使用", "USAGE" -> "USAGE"; default -> ""; };
        if (type.isEmpty()) errors.add("记录类型只能是期初或使用");
        String at = text(row.getOccurredAt());
        try {
            LocalDateTime parsed = LocalDateTime.parse(at, TIME);
            if (!parsed.format(TIME).equals(at)) throw new IllegalArgumentException();
            if (parsed.isAfter(LocalDateTime.now(ZONE))) errors.add("业务时间不能晚于当前北京时间");
            if (type.equals("OPENING") && !parsed.toLocalTime().equals(LocalTime.MIDNIGHT)) errors.add("期初业务时间须为当日 00:00:00");
        } catch (Exception exception) { errors.add("业务时间须为 yyyy-MM-dd HH:mm:ss 的有效北京时间"); }
        String item = text(row.getItemName()), department = text(row.getDepartment()), unit = text(row.getUnit());
        if (!precious.contains(item)) errors.add("食材名称须与贵重食材目录完全一致");
        if (!(departments.contains(department) || (type.equals("OPENING") && department.equals("全店")))) errors.add("部门须为有效出品岗位；仅期初可填全店");
        if (!WEIGHT_UNITS.contains(unit) && !units.contains(item + "\u0000" + unit)) errors.add("单位不在食材目录中，请核对单位");
        BigDecimal qty = null;
        try {
            qty = new BigDecimal(text(row.getQuantity()));
            if (qty.signum() < 0 || (type.equals("USAGE") && qty.signum() == 0) || qty.stripTrailingZeros().scale() > 3 || (long) qty.precision() - qty.scale() > 15) throw new IllegalArgumentException();
        } catch (Exception exception) { errors.add("数量须为非负数，使用量必须大于 0，最多 3 位小数、15 位整数"); }
        String actor = text(row.getActor()), no = text(row.getSourceNo()), sourceLine = text(row.getSourceLine()), remark = text(row.getRemark());
        length(actor, 64, "经办人", errors); length(no, 64, "来源单号", errors); length(sourceLine, 32, "来源行号", errors);
        if (!sourceLine.matches("\\d{1,9}") || sourceLine.chars().allMatch(c -> c == '0')) errors.add("来源行号须为最多 9 位的正整数");
        else sourceLine = String.valueOf(Integer.parseInt(sourceLine));
        if (remark.length() > 500) errors.add("备注最多 500 字");
        if (item.length() > 128 || department.length() > 64 || unit.length() > 32) errors.add("品名、部门或单位过长");
        return new CheckedRow(line, type, at, item, department, qty, unit, actor, no, sourceLine, remark, errors);
    }

    static String sourceKey(CheckedRow row) { return hash((row.type() + "\u0000" + row.sourceNo() + "\u0000" + row.sourceLine()).getBytes(StandardCharsets.UTF_8)); }
    static String openingKey(CheckedRow row) { return row.type().equals("OPENING") ? hash((row.occurredAt() + "\u0000" + row.itemName() + "\u0000" + row.department() + "\u0000" + row.unit()).getBytes(StandardCharsets.UTF_8)) : null; }
    private static void length(String value, int max, String label, List<String> errors) { if (value.isEmpty() || value.length() > max) errors.add(label + "必填且最多 " + max + " 字"); }
    private static String text(String value) { return value == null ? "" : value.trim(); }
    private static String fileName(MultipartFile file) { String value = text(file.getOriginalFilename()).replace('\\', '/'); return value.substring(value.lastIndexOf('/') + 1); }
    private static byte[] readFile(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() > 2 * 1024 * 1024 || !fileName(file).toLowerCase(Locale.ROOT).endsWith(".xlsx") || fileName(file).length() > 255) throw bad("请上传不超过 2 MB 的 .xlsx 文件");
        try { return file.getBytes(); } catch (java.io.IOException exception) { throw bad("读取文件失败，请重试"); }
    }
    private static String hash(byte[] bytes) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); } catch (java.security.NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); } }
    private static BizException bad(String message) { return new BizException(HttpStatus.BAD_REQUEST, message); }
}
