package com.hotel.inventory.inbound.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.inventory.inbound.domain.InvStockInbound;
import com.hotel.inventory.inbound.domain.InvStockInboundChangeLog;
import com.hotel.inventory.inbound.domain.StockInboundQuery;
import com.hotel.inventory.inbound.domain.StockInboundUpdateRequest;
import com.hotel.inventory.inbound.mapper.InvStockInboundChangeLogMapper;
import com.hotel.inventory.inbound.mapper.InvStockInboundMapper;
import com.hotel.inventory.stock.domain.StockFieldChange;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.SupplierInboundExcelReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 供应商入库明细：列表、修改、审计与日/月金额汇总。
 * 与库存台账的月度快照不同，本表是一张供应商入库原始明细表，金额按每条原料记录保存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockInboundService {

    private static final Pattern PERCENT = Pattern.compile("(\\d+(?:\\.\\d+)?)%");
    private static final TypeReference<List<StockFieldChange>> CHANGES = new TypeReference<>() {
    };
    private static final List<String> DEFAULT_TAX_RATES = List.of("普票", "1%专票", "3%专票", "13%专票");

    private final InvStockInboundMapper inboundMapper;
    private final InvStockInboundChangeLogMapper logMapper;
    private final ObjectMapper objectMapper;

    public record SummaryRow(String period, long lineCount, long supplierCount,
                             BigDecimal receiptAmount, BigDecimal taxExcludedAmount, BigDecimal taxAmount) {
    }

    public record SummaryTotal(long lineCount, long supplierCount,
                               BigDecimal receiptAmount, BigDecimal taxExcludedAmount, BigDecimal taxAmount) {
    }

    public record InboundSummary(String groupBy, List<SummaryRow> rows, SummaryTotal total) {
    }

    public record InboundOptions(List<String> suppliers, List<String> categories, List<String> taxRates) {
    }

    public PageResult<InvStockInbound> page(StockInboundQuery query) {
        StockInboundQuery q = query == null ? new StockInboundQuery() : query;
        validateRange(q);
        Page<InvStockInbound> page = inboundMapper.selectPage(Pages.of(q), filter(q)
                .orderByDesc(InvStockInbound::getInboundDate)
                .orderByDesc(InvStockInbound::getId));
        return Pages.result(page);
    }

    public InboundSummary summary(StockInboundQuery query, String groupBy) {
        StockInboundQuery q = query == null ? new StockInboundQuery() : query;
        validateRange(q);
        String group = "month".equalsIgnoreCase(groupBy) ? "month" : "day";
        List<InvStockInbound> rows = inboundMapper.selectList(filter(q));
        Map<String, List<InvStockInbound>> grouped = new TreeMap<>(Comparator.reverseOrder());
        for (InvStockInbound row : rows) {
            grouped.computeIfAbsent("month".equals(group) ? row.getPeriod() : row.getInboundDate().toString(),
                    key -> new ArrayList<>()).add(row);
        }
        List<SummaryRow> summaries = grouped.entrySet().stream()
                .map(entry -> summarize(entry.getKey(), entry.getValue()))
                .toList();
        return new InboundSummary(group, summaries, total(rows));
    }

    public InboundOptions options() {
        List<InvStockInbound> rows = inboundMapper.selectList(null);
        List<String> suppliers = rows.stream().map(InvStockInbound::getSupplierName)
                .filter(StringUtils::hasText).distinct().sorted().toList();
        List<String> categories = rows.stream().map(InvStockInbound::getCategoryName)
                .filter(StringUtils::hasText).distinct().sorted().toList();
        Set<String> rates = new java.util.LinkedHashSet<>(DEFAULT_TAX_RATES);
        rows.stream().map(InvStockInbound::getTaxRate).filter(StringUtils::hasText)
                .sorted().forEach(rates::add);
        return new InboundOptions(suppliers, categories, new ArrayList<>(rates));
    }

    @Transactional(rollbackFor = Exception.class)
    public int importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请上传供应商入库明细 Excel 文件");
        }
        try {
            return importWorkbook(file.getBytes());
        } catch (BizException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("supplier inbound excel read failed", exception);
            throw new BizException(HttpStatus.BAD_REQUEST, "供应商入库明细文件无法读取");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public int importWorkbook(byte[] bytes) {
        List<InvStockInbound> rows = SupplierInboundExcelReader.read(bytes);
        Set<String> existing = inboundMapper.selectList(Wrappers.<InvStockInbound>lambdaQuery()
                        .select(InvStockInbound::getSourceKey))
                .stream().map(InvStockInbound::getSourceKey).collect(Collectors.toCollection(HashSet::new));
        String operator = operatorName();
        LocalDateTime now = LocalDateTime.now();
        int count = 0;
        for (InvStockInbound row : rows) {
            if (!existing.add(row.getSourceKey())) {
                continue;
            }
            row.setUpdateBy(operator);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            inboundMapper.insert(row);
            count++;
        }
        if (count == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "供应商入库明细已经导入，无需重复导入");
        }
        return count;
    }

    @Transactional(rollbackFor = Exception.class)
    public InvStockInbound update(Long id, StockInboundUpdateRequest request) {
        if (id == null) {
            throw bad("入库明细不能为空");
        }
        if (request == null) {
            throw bad("请填写入库明细");
        }
        InvStockInbound current = inboundMapper.selectById(id);
        if (current == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "入库明细不存在");
        }
        InvStockInbound edited = new InvStockInbound();
        BeanUtils.copyProperties(current, edited);
        applyEditable(edited, request);
        boolean priceChanged = !sameNumber(current.getQuantity(), edited.getQuantity())
                || !sameNumber(current.getReceiptUnitPrice(), edited.getReceiptUnitPrice())
                || !Objects.equals(current.getTaxRate(), edited.getTaxRate());
        if (priceChanged) {
            recalculate(edited);
        } else {
            edited.setTaxExcludedUnitPrice(current.getTaxExcludedUnitPrice());
            edited.setTaxExcludedAmount(current.getTaxExcludedAmount());
            edited.setTaxAmount(current.getTaxAmount());
            edited.setReceiptAmount(current.getReceiptAmount());
        }
        List<StockFieldChange> changes = diff(current, edited);
        if (changes.isEmpty()) {
            return current;
        }
        String operator = operatorName();
        edited.setUpdateBy(operator);
        edited.setUpdateTime(LocalDateTime.now());
        inboundMapper.updateById(edited);

        InvStockInboundChangeLog entry = new InvStockInboundChangeLog();
        entry.setInboundId(id);
        entry.setMaterialName(edited.getMaterialName());
        entry.setOperator(operator);
        entry.setCreateTime(LocalDateTime.now());
        try {
            entry.setChangesJson(objectMapper.writeValueAsString(changes));
        } catch (Exception exception) {
            throw bad("修改记录无法保存");
        }
        logMapper.insert(entry);
        return inboundMapper.selectById(id);
    }

    public List<InvStockInboundChangeLog> logs(Long inboundId) {
        if (inboundId == null || inboundMapper.selectById(inboundId) == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "入库明细不存在");
        }
        List<InvStockInboundChangeLog> entries = logMapper.selectList(
                Wrappers.<InvStockInboundChangeLog>lambdaQuery()
                        .eq(InvStockInboundChangeLog::getInboundId, inboundId)
                        .orderByDesc(InvStockInboundChangeLog::getId));
        for (InvStockInboundChangeLog entry : entries) {
            entry.setChanges(readChanges(entry.getChangesJson()));
        }
        return entries;
    }

    private void applyEditable(InvStockInbound edited, StockInboundUpdateRequest request) {
        edited.setCategoryName(text(request.getCategoryName(), 64, "原料类别"));
        edited.setEstimateLabel(text(request.getEstimateLabel(), 64, "暂估"));
        edited.setSupplierName(required(request.getSupplierName(), 255, "供应商"));
        if (request.getInboundDate() == null) {
            throw bad("日期不能为空");
        }
        edited.setInboundDate(request.getInboundDate());
        edited.setPeriod(request.getInboundDate().toString().substring(0, 7));
        edited.setDepartmentName(text(request.getDepartmentName(), 64, "部门"));
        edited.setMaterialName(required(request.getMaterialName(), 128, "原料名称"));
        edited.setSpec(text(request.getSpec(), 128, "规格"));
        edited.setUnit(required(request.getUnit(), 32, "单位"));
        if (request.getQuantity() == null || request.getQuantity().signum() <= 0
                || request.getQuantity().stripTrailingZeros().scale() > 3) {
            throw bad("数量必须大于 0，最多三位小数");
        }
        edited.setQuantity(request.getQuantity());
        edited.setChecker(text(request.getChecker(), 64, "检查人"));
        edited.setReceiver(text(request.getReceiver(), 64, "签收人"));
        edited.setTaxRate(required(request.getTaxRate(), 32, "税率"));
        taxPercent(edited.getTaxRate());
        if (request.getReceiptUnitPrice() == null || request.getReceiptUnitPrice().signum() < 0
                || request.getReceiptUnitPrice().stripTrailingZeros().scale() > 4) {
            throw bad("送货单单价不能为负，最多四位小数");
        }
        edited.setReceiptUnitPrice(request.getReceiptUnitPrice());
        edited.setInboundNo(text(request.getInboundNo(), 64, "入库单编号"));
        edited.setInvoiceType(text(request.getInvoiceType(), 64, "发票联"));
        edited.setPlanNo(text(request.getPlanNo(), 64, "计划单号"));
        edited.setRemark(text(request.getRemark(), 255, "备注"));
        if (edited.getQuantity().multiply(edited.getReceiptUnitPrice()).precision() > 18) {
            throw bad("送货单金额超出可保存范围");
        }
    }

    private void recalculate(InvStockInbound row) {
        BigDecimal receipt = row.getQuantity().multiply(row.getReceiptUnitPrice())
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = taxPercent(row.getTaxRate());
        BigDecimal tax = receipt.multiply(rate)
                .divide(BigDecimal.valueOf(100).add(rate), 2, RoundingMode.HALF_UP);
        BigDecimal excluded = receipt.subtract(tax).setScale(2, RoundingMode.HALF_UP);
        BigDecimal excludedPrice = excluded.divide(row.getQuantity(), 2, RoundingMode.HALF_UP);
        row.setReceiptAmount(receipt);
        row.setTaxAmount(tax);
        row.setTaxExcludedAmount(excluded);
        row.setTaxExcludedUnitPrice(excludedPrice);
    }

    private BigDecimal taxPercent(String taxRate) {
        String value = text(taxRate, 32, "税率");
        if ("普票".equals(value) || "免税".equals(value)) {
            return BigDecimal.ZERO;
        }
        Matcher matcher = PERCENT.matcher(value);
        if (!matcher.find()) {
            throw bad("税率应为“普票”或含百分比的专票，例如“13%专票”");
        }
        BigDecimal rate = new BigDecimal(matcher.group(1));
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw bad("税率必须在 0% 到 100% 之间");
        }
        return rate;
    }

    private List<StockFieldChange> diff(InvStockInbound before, InvStockInbound after) {
        List<StockFieldChange> changes = new ArrayList<>();
        add(changes, "categoryName", "原料类别", before.getCategoryName(), after.getCategoryName());
        add(changes, "estimateLabel", "暂估", before.getEstimateLabel(), after.getEstimateLabel());
        add(changes, "supplierName", "供应商", before.getSupplierName(), after.getSupplierName());
        add(changes, "inboundDate", "日期", before.getInboundDate(), after.getInboundDate());
        add(changes, "departmentName", "部门", before.getDepartmentName(), after.getDepartmentName());
        add(changes, "materialName", "原料名称", before.getMaterialName(), after.getMaterialName());
        add(changes, "spec", "规格", before.getSpec(), after.getSpec());
        add(changes, "unit", "单位", before.getUnit(), after.getUnit());
        add(changes, "quantity", "数量", before.getQuantity(), after.getQuantity());
        add(changes, "taxExcludedUnitPrice", "送货单价/抵扣税单价", before.getTaxExcludedUnitPrice(), after.getTaxExcludedUnitPrice());
        add(changes, "taxExcludedAmount", "抵扣税金额", before.getTaxExcludedAmount(), after.getTaxExcludedAmount());
        add(changes, "checker", "检查人", before.getChecker(), after.getChecker());
        add(changes, "receiver", "签收人", before.getReceiver(), after.getReceiver());
        add(changes, "taxRate", "税率", before.getTaxRate(), after.getTaxRate());
        add(changes, "receiptUnitPrice", "送货单单价", before.getReceiptUnitPrice(), after.getReceiptUnitPrice());
        add(changes, "taxAmount", "税额", before.getTaxAmount(), after.getTaxAmount());
        add(changes, "receiptAmount", "送货单金额", before.getReceiptAmount(), after.getReceiptAmount());
        add(changes, "inboundNo", "入库单编号", before.getInboundNo(), after.getInboundNo());
        add(changes, "invoiceType", "发票联", before.getInvoiceType(), after.getInvoiceType());
        add(changes, "planNo", "计划单号", before.getPlanNo(), after.getPlanNo());
        add(changes, "remark", "备注", before.getRemark(), after.getRemark());
        return changes;
    }

    private void add(List<StockFieldChange> changes, String field, String label, Object before, Object after) {
        String oldValue = displayValue(before);
        String newValue = displayValue(after);
        if (!Objects.equals(oldValue, newValue)) {
            changes.add(new StockFieldChange(field, label, oldValue, newValue));
        }
    }

    private String displayValue(Object value) {
        if (value == null) {
            return "—";
        }
        if (value instanceof BigDecimal number) {
            return number.stripTrailingZeros().toPlainString();
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? "—" : text;
    }

    private boolean sameNumber(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }

    private SummaryRow summarize(String period, List<InvStockInbound> rows) {
        SummaryTotal total = total(rows);
        return new SummaryRow(period, total.lineCount(), total.supplierCount(),
                total.receiptAmount(), total.taxExcludedAmount(), total.taxAmount());
    }

    private SummaryTotal total(List<InvStockInbound> rows) {
        BigDecimal receipt = BigDecimal.ZERO;
        BigDecimal excluded = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        long suppliers = rows.stream().map(InvStockInbound::getSupplierName)
                .filter(StringUtils::hasText).distinct().count();
        for (InvStockInbound row : rows) {
            if (row.getReceiptAmount() != null) receipt = receipt.add(row.getReceiptAmount());
            if (row.getTaxExcludedAmount() != null) excluded = excluded.add(row.getTaxExcludedAmount());
            if (row.getTaxAmount() != null) tax = tax.add(row.getTaxAmount());
        }
        return new SummaryTotal(rows.size(), suppliers, receipt, excluded, tax);
    }

    private com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<InvStockInbound> filter(StockInboundQuery q) {
        String keyword = clean(q.getKeyword());
        String supplier = clean(q.getSupplierName());
        String category = clean(q.getCategoryName());
        return Wrappers.<InvStockInbound>lambdaQuery()
                .ge(q.getBeginDate() != null, InvStockInbound::getInboundDate, q.getBeginDate())
                .le(q.getEndDate() != null, InvStockInbound::getInboundDate, q.getEndDate())
                .eq(supplier != null, InvStockInbound::getSupplierName, supplier)
                .eq(category != null, InvStockInbound::getCategoryName, category)
                .and(keyword != null, wrapper -> wrapper
                        .like(InvStockInbound::getMaterialName, keyword).or()
                        .like(InvStockInbound::getSupplierName, keyword).or()
                        .like(InvStockInbound::getInboundNo, keyword).or()
                        .like(InvStockInbound::getPlanNo, keyword).or()
                        .like(InvStockInbound::getChecker, keyword).or()
                        .like(InvStockInbound::getReceiver, keyword).or()
                        .like(InvStockInbound::getRemark, keyword));
    }

    private void validateRange(StockInboundQuery q) {
        if (q.getBeginDate() != null && q.getEndDate() != null
                && q.getBeginDate().isAfter(q.getEndDate())) {
            throw bad("开始日期不能晚于结束日期");
        }
    }

    private List<StockFieldChange> readChanges(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, CHANGES);
        } catch (Exception exception) {
            log.warn("supplier inbound change log read failed");
            return List.of();
        }
    }

    private String text(String raw, int max, String label) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String value = raw.trim();
        if (value.length() > max) {
            throw bad(label + "不能超过" + max + "个字");
        }
        return value;
    }

    private String required(String raw, int max, String label) {
        String value = text(raw, max, label);
        if (value.isEmpty()) {
            throw bad(label + "不能为空");
        }
        return value;
    }

    private String clean(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    private String operatorName() {
        LoginUser user = SecurityUtils.getLoginUser();
        if (StringUtils.hasText(user.getRealName())) {
            return user.getRealName().trim();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return String.valueOf(user.getUserId());
    }

    private BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }
}
