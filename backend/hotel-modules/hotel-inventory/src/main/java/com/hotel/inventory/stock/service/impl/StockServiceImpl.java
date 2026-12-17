package com.hotel.inventory.stock.service.impl;

import com.alibaba.excel.EasyExcel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.inventory.approval.InventoryApprovalService;
import com.hotel.inventory.approval.domain.InventoryApprovalFlow;
import com.hotel.inventory.stock.domain.InboundRequest;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvItemImportRow;
import com.hotel.inventory.stock.domain.InvStockChangeLog;
import com.hotel.inventory.stock.domain.InvStockLedger;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.domain.StockChangeDecision;
import com.hotel.inventory.stock.domain.StockChangeQuery;
import com.hotel.inventory.stock.domain.StockFieldChange;
import com.hotel.inventory.stock.domain.StockLedgerQuery;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.domain.StockSaveRequest;
import com.hotel.inventory.stock.domain.StockSnapshot;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.stock.mapper.InvStockChangeLogMapper;
import com.hotel.inventory.stock.mapper.InvStockLedgerMapper;
import com.hotel.inventory.stock.mapper.InvStockTxnMapper;
import com.hotel.inventory.stock.service.StockService;
import com.hotel.inventory.support.BizNos;
import com.hotel.inventory.support.ItemKinds;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.Qtys;
import com.hotel.inventory.support.StockLedgerExcelReader;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 用品台账。新建和导入可以带初始数量；之后改数量只走入库或申领。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockServiceImpl implements StockService {

    private static final String TXN_IN = "IN";
    private static final String CHANGE_PENDING = "PENDING";
    private static final String CHANGE_APPLIED = "APPLIED";
    private static final String CHANGE_APPROVED = "APPROVED";
    private static final String CHANGE_REJECTED = "REJECTED";

    private final InvItemMapper itemMapper;
    private final InvStockTxnMapper txnMapper;
    private final InvStockLedgerMapper ledgerMapper;
    private final InvStockChangeLogMapper changeLogMapper;
    private final InventoryApprovalService approvalService;
    private final ObjectMapper objectMapper;

    @Override
    public PageResult<InvItem> page(StockQuery query) {
        StockQuery q = query == null ? new StockQuery() : query;
        String name = trimToNull(q.getItemName());
        String kind = StringUtils.hasText(q.getKind()) ? normalizeKind(q.getKind()) : null;
        String kindName = trimToNull(q.getKindName());
        Page<InvItem> page = itemMapper.selectPage(Pages.of(q), Wrappers.<InvItem>lambdaQuery()
                .like(name != null, InvItem::getItemName, name)
                .eq(kind != null, InvItem::getKind, kind)
                .eq(kindName != null, InvItem::getKindName, kindName)
                .eq(q.getPreciousFlag() != null, InvItem::getPreciousFlag, q.getPreciousFlag())
                .apply(Boolean.TRUE.equals(q.getLowStock()), "quantity < safety_qty")
                .orderByDesc(InvItem::getId));
        PageResult<InvItem> result = Pages.result(page);
        fillPending(result.getRows());
        return result;
    }

    @Override
    public InvItem get(Long id) {
        InvItem item = requireItem(id);
        fillPending(List.of(item));
        return item;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvItem create(StockSaveRequest request) {
        requireRequest(request);
        InvItem item = new InvItem();
        fillProfile(item, request, true);
        item.setQuantity(Qtys.zeroIfNull(request.getQuantity(), "库存数量"));
        itemMapper.insert(item);
        return itemMapper.selectById(item.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvItem update(Long id, StockSaveRequest request) {
        requireRequest(request);
        InvItem existing = lockItem(id);
        if (findPendingChange(id) != null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "该用品有修改申请正在审批中，请等待审批完成");
        }
        InvItem planned = new InvItem();
        BeanUtils.copyProperties(existing, planned);
        fillProfile(planned, request, false);

        StockSnapshot before = StockSnapshot.of(existing);
        StockSnapshot after = StockSnapshot.of(planned);
        List<StockFieldChange> changes = diff(before, after);
        if (changes.isEmpty()) {
            existing.setPendingApproval(false);
            return existing;
        }

        LoginUser user = SecurityUtils.getLoginUser();
        String operator = displayName(user);
        String reason = text(request.getChangeReason(), 255, "修改原因");
        boolean precious = Integer.valueOf(1).equals(existing.getPreciousFlag())
                || Integer.valueOf(1).equals(planned.getPreciousFlag());

        InvStockChangeLog log = new InvStockChangeLog();
        log.setChangeNo(BizNos.next("SC"));
        log.setItemId(id);
        log.setItemName(existing.getItemName());
        log.setStatus(precious ? CHANGE_PENDING : CHANGE_APPLIED);
        log.setApplicantId(user.getUserId());
        log.setApplicantName(operator);
        log.setReason(reason);
        log.setBeforeJson(writeSnapshot(before));
        log.setAfterJson(writeSnapshot(after));
        log.setAppliedAt(precious ? null : LocalDateTime.now());
        log.setCreateTime(LocalDateTime.now());
        log.setUpdateTime(LocalDateTime.now());
        changeLogMapper.insert(log);

        if (precious) {
            String flowId = approvalService.start(
                    InventoryApprovalService.BUSINESS_STOCK_EDIT, log.getId(), log.getChangeNo(),
                    "库存修改 · " + existing.getItemName(),
                    StringUtils.hasText(reason) ? reason : "编辑用品资料",
                    changeLines(changes));
            log.setFlowId(flowId);
            log.setUpdateTime(LocalDateTime.now());
            changeLogMapper.updateById(log);
            existing.setPendingApproval(true);
            existing.setPendingFlowId(flowId);
            existing.setPendingChangeNo(log.getChangeNo());
            return existing;
        }

        updateProfile(id, after, SecurityUtils.getUsername());
        InvItem saved = itemMapper.selectById(id);
        saved.setPendingApproval(false);
        return saved;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvItem inbound(Long id, InboundRequest request) {
        if (request == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求不能为空");
        }
        InvItem item = lockItem(id);
        BigDecimal qty = Qtys.positive(request.getQty(), "入库数量");
        BigDecimal before = scale(item.getQuantity());
        BigDecimal after = before.add(qty);
        updateQuantity(id, after);
        InvStockTxn txn = new InvStockTxn();
        txn.setItemId(id);
        txn.setTxnType(TXN_IN);
        txn.setQty(qty);
        txn.setQtyBefore(before);
        txn.setQtyAfter(after);
        txn.setRemark(text(request.getRemark(), 255, "备注"));
        txnMapper.insert(txn);
        return itemMapper.selectById(id);
    }

    @Override
    public PageResult<InvStockTxn> pageTxns(Long itemId, PageQuery page) {
        requireItem(itemId);
        Page<InvStockTxn> result = txnMapper.selectPage(Pages.of(page), Wrappers.<InvStockTxn>lambdaQuery()
                .eq(InvStockTxn::getItemId, itemId)
                .orderByDesc(InvStockTxn::getId));
        return Pages.result(result);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请上传 Excel 文件");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (Exception ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "导入文件无法读取");
        }
        if (StockLedgerExcelReader.isLedgerWorkbook(bytes)) {
            return importLedger(bytes);
        }
        List<InvItemImportRow> rows = readRows(bytes);
        if (rows.isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "导入数据为空");
        }
        int count = 0;
        for (int i = 0; i < rows.size(); i++) {
            InvItemImportRow row = rows.get(i);
            if (row == null || blankRow(row)) {
                continue;
            }
            itemMapper.insert(fromRow(row, i + 2));
            count++;
        }
        if (count == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "导入数据为空");
        }
        return count;
    }

    private int importLedger(byte[] bytes) {
        List<InvStockLedger> rows = StockLedgerExcelReader.read(bytes);
        String period = rows.get(0).getPeriod();
        Set<String> existingKeys = new HashSet<>();
        for (InvStockLedger existing : ledgerMapper.selectList(Wrappers.<InvStockLedger>lambdaQuery()
                .eq(InvStockLedger::getPeriod, period))) {
            existingKeys.add(existing.getSourceKey());
        }
        int count = 0;
        LocalDateTime now = LocalDateTime.now();
        for (InvStockLedger ledger : rows) {
            if (existingKeys.contains(ledger.getSourceKey())) {
                continue;
            }
            InvItem item = new InvItem();
            item.setItemName(ledger.getItemName());
            item.setKind("CUSTOM");
            item.setKindName(cut(StringUtils.hasText(ledger.getCategoryName()) ? ledger.getCategoryName() : "进销存导入", 32));
            item.setUnit(cut(StringUtils.hasText(ledger.getUnit()) ? ledger.getUnit() : "个", 16));
            item.setQuantity(ledger.getClosingQty());
            item.setSafetyQty(BigDecimal.ZERO);
            item.setPreciousFlag(0);
            item.setStatus(1);
            item.setRemark(cut(period + "用品进销存导入（源表第" + ledger.getSourceRow() + "行）", 255));
            itemMapper.insert(item);
            ledger.setItemId(item.getId());
            ledger.setCreateTime(now);
            ledger.setUpdateTime(now);
            ledgerMapper.insert(ledger);
            existingKeys.add(ledger.getSourceKey());
            count++;
        }
        if (count == 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, period + " 的用品进销存数据已导入，无需重复导入");
        }
        return count;
    }

    @Override
    public PageResult<InvStockLedger> pageLedger(StockLedgerQuery query) {
        StockLedgerQuery q = query == null ? new StockLedgerQuery() : query;
        String period = trimToNull(q.getPeriod());
        String name = trimToNull(q.getItemName());
        Page<InvStockLedger> page = ledgerMapper.selectPage(Pages.of(q), Wrappers.<InvStockLedger>lambdaQuery()
                .eq(period != null, InvStockLedger::getPeriod, period)
                .like(name != null, InvStockLedger::getItemName, name)
                .orderByDesc(InvStockLedger::getPeriod)
                .orderByAsc(InvStockLedger::getSourceRow)
                .orderByAsc(InvStockLedger::getId));
        return Pages.result(page);
    }

    @Override
    public PageResult<InvStockChangeLog> pageChangeLogs(StockChangeQuery query) {
        StockChangeQuery q = query == null ? new StockChangeQuery() : query;
        String status = trimToNull(q.getStatus());
        if (status != null) {
            status = status.toUpperCase();
        }
        Page<InvStockChangeLog> page = changeLogMapper.selectPage(Pages.of(q),
                Wrappers.<InvStockChangeLog>lambdaQuery()
                        .eq(q.getItemId() != null, InvStockChangeLog::getItemId, q.getItemId())
                        .eq(status != null, InvStockChangeLog::getStatus, status)
                        .orderByDesc(InvStockChangeLog::getCreateTime)
                        .orderByDesc(InvStockChangeLog::getId));
        List<Long> flowBusinessIds = page.getRecords().stream()
                .filter(log -> StringUtils.hasText(log.getFlowId())).map(InvStockChangeLog::getId).toList();
        Map<Long, InventoryApprovalFlow> flows = approvalService.mapForBusiness(
                InventoryApprovalService.BUSINESS_STOCK_EDIT, flowBusinessIds);
        for (InvStockChangeLog log : page.getRecords()) {
            log.setChanges(diff(readSnapshot(log.getBeforeJson()), readSnapshot(log.getAfterJson())));
            log.setFlow(flows.get(log.getId()));
        }
        return Pages.result(page);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvStockChangeLog reviewChange(Long id, StockChangeDecision decision) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "修改记录不能为空");
        }
        InvStockChangeLog change = changeLogMapper.selectForUpdate(id);
        if (change == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "修改申请不存在");
        }
        if (!CHANGE_PENDING.equals(change.getStatus())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "该修改申请已处理");
        }
        InventoryApprovalFlow flow = approvalService.findForBusiness(
                InventoryApprovalService.BUSINESS_STOCK_EDIT, id);
        if (flow == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "该修改申请缺少审批流程");
        }
        String action = decision == null ? "" : trimToNull(decision.decision());
        String remark = decision == null ? null : decision.remark();
        if ("REJECTED".equals(action)) {
            approvalService.reject(flow.getId(), remark);
            change.setStatus(CHANGE_REJECTED);
            change.setUpdateTime(LocalDateTime.now());
            changeLogMapper.updateById(change);
            enrichChangeLog(change);
            return change;
        }
        if (!"APPROVED".equals(action)) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请选择通过或退回");
        }
        InventoryApprovalFlow updated = approvalService.approve(flow.getId(), remark);
        if (InventoryApprovalService.STATUS_APPROVED.equals(updated.getStatus())) {
            lockItem(change.getItemId());
            StockSnapshot after = readSnapshot(change.getAfterJson());
            updateProfile(change.getItemId(), after, SecurityUtils.getUsername());
            change.setStatus(CHANGE_APPROVED);
            change.setAppliedAt(LocalDateTime.now());
            change.setUpdateTime(LocalDateTime.now());
            changeLogMapper.updateById(change);
        }
        enrichChangeLog(change);
        return change;
    }

    @Override
    public void writeTemplate(HttpServletResponse response) {
        try {
            String filename = URLEncoder.encode("用品台账导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + filename);
            EasyExcel.write(response.getOutputStream(), InvItemImportRow.class)
                    .autoCloseStream(Boolean.FALSE)
                    .sheet("用品台账")
                    .doWrite(List.of());
        } catch (Exception ex) {
            log.warn("stock template write failed", ex);
            throw new BizException("模板下载失败");
        }
    }

    /** 新建带默认状态；修改时状态留空则不动，数量一律不从这里改。 */
    private void fillProfile(InvItem item, StockSaveRequest request, boolean creating) {
        item.setMdItemId(request.getMdItemId());
        item.setItemName(requireText(request.getItemName(), 128, "用品名称"));
        item.setKind(normalizeKind(request.getKind()));
        item.setKindName(kindName(request.getKind(), request.getKindName()));
        item.setSpec(text(request.getSpec(), 128, "规格"));
        if (StringUtils.hasText(request.getUnit())) {
            item.setUnit(requireText(request.getUnit(), 16, "单位"));
        } else if (creating || !StringUtils.hasText(item.getUnit())) {
            item.setUnit("个");
        }
        if (creating || request.getSafetyQty() != null) {
            item.setSafetyQty(Qtys.zeroIfNull(request.getSafetyQty(), "安全库存"));
        }
        item.setPreciousFlag(flag(request.getPreciousFlag(), creating ? 0 : item.getPreciousFlag()));
        item.setAlertMobile(text(request.getAlertMobile(), 20, "告警手机"));
        item.setRemark(text(request.getRemark(), 255, "备注"));
        if (creating || request.getStatus() != null) {
            item.setStatus(status(request.getStatus(), creating ? 1 : item.getStatus()));
        }
    }

    private InvItem fromRow(InvItemImportRow row, int rowNo) {
        InvItem item = new InvItem();
        item.setItemName(requireText(row.getItemName(), 128, rowLabel(rowNo, "用品名称")));
        item.setKind(kindOf(row.getKind(), rowNo));
        item.setKindName(kindName(row.getKind(), row.getKindName()));
        item.setSpec(text(row.getSpec(), 128, rowLabel(rowNo, "规格")));
        item.setUnit(importUnit(row.getUnit(), rowNo));
        item.setQuantity(qtyCell(row.getQuantity(), rowNo, "库存数量"));
        item.setSafetyQty(qtyCell(row.getSafetyQty(), rowNo, "安全库存"));
        item.setPreciousFlag(preciousCell(row.getPreciousFlag(), rowNo));
        item.setAlertMobile(text(row.getAlertMobile(), 20, rowLabel(rowNo, "告警手机")));
        item.setRemark(text(row.getRemark(), 255, rowLabel(rowNo, "备注")));
        item.setStatus(1);
        return item;
    }

    private String kindOf(String raw, int rowNo) {
        try {
            return normalizeKind(raw);
        } catch (BizException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "第" + rowNo + "行" + ex.getMessage());
        }
    }

    private String normalizeKind(String raw) {
        try {
            return ItemKinds.normalize(raw);
        } catch (BizException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
    }

    private String kindName(String kind, String requestedName) {
        String normalized = normalizeKind(kind);
        if ("CUSTOM".equals(normalized)) {
            String name = requireText(requestedName, 32, "自定义分类名称");
            return name;
        }
        return "KITCHEN".equals(normalized) ? "食材厨房" : "办公用品";
    }

    private BigDecimal qtyCell(String raw, int rowNo, String label) {
        if (!StringUtils.hasText(raw)) {
            return Qtys.zeroIfNull(null, label);
        }
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "第" + rowNo + "行" + label + "不是数字");
        }
        try {
            return Qtys.notNegative(parsed, label);
        } catch (BizException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "第" + rowNo + "行" + ex.getMessage());
        }
    }

    /** 贵重：是 / 1 / true；空白当否。 */
    private int preciousCell(String raw, int rowNo) {
        if (!StringUtils.hasText(raw)) {
            return 0;
        }
        String value = raw.trim();
        if ("是".equals(value) || "1".equals(value) || "1.0".equals(value) || "true".equalsIgnoreCase(value)) {
            return 1;
        }
        if ("否".equals(value) || "0".equals(value) || "0.0".equals(value) || "false".equalsIgnoreCase(value)) {
            return 0;
        }
        throw new BizException(HttpStatus.BAD_REQUEST, "第" + rowNo + "行是否贵重仅支持 是/1/true 或 否/0/false");
    }

    private boolean blankRow(InvItemImportRow row) {
        return !StringUtils.hasText(row.getItemName())
                && !StringUtils.hasText(row.getKind())
                && !StringUtils.hasText(row.getSpec())
                && !StringUtils.hasText(row.getUnit())
                && !StringUtils.hasText(row.getQuantity())
                && !StringUtils.hasText(row.getSafetyQty())
                && !StringUtils.hasText(row.getPreciousFlag())
                && !StringUtils.hasText(row.getAlertMobile())
                && !StringUtils.hasText(row.getRemark());
    }

    private List<InvItemImportRow> readRows(byte[] bytes) {
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            List<InvItemImportRow> rows = EasyExcel.read(in)
                    .head(InvItemImportRow.class)
                    .sheet()
                    .doReadSync();
            return rows == null ? List.of() : rows;
        } catch (Exception ex) {
            log.warn("stock excel read failed", ex);
            throw new BizException(HttpStatus.BAD_REQUEST, "导入文件无法读取");
        }
    }

    private void fillPending(List<InvItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Map<Long, InvStockChangeLog> pendingByItem = new LinkedHashMap<>();
        for (InvStockChangeLog log : changeLogMapper.selectList(Wrappers.<InvStockChangeLog>lambdaQuery()
                .in(InvStockChangeLog::getItemId, items.stream().map(InvItem::getId).toList())
                .eq(InvStockChangeLog::getStatus, CHANGE_PENDING)
                .orderByDesc(InvStockChangeLog::getId))) {
            pendingByItem.putIfAbsent(log.getItemId(), log);
        }
        for (InvItem item : items) {
            InvStockChangeLog pending = pendingByItem.get(item.getId());
            item.setPendingApproval(pending != null);
            item.setPendingFlowId(pending == null ? null : pending.getFlowId());
            item.setPendingChangeNo(pending == null ? null : pending.getChangeNo());
        }
    }

    private InvStockChangeLog findPendingChange(Long itemId) {
        List<InvStockChangeLog> rows = changeLogMapper.selectList(Wrappers.<InvStockChangeLog>lambdaQuery()
                .eq(InvStockChangeLog::getItemId, itemId)
                .eq(InvStockChangeLog::getStatus, CHANGE_PENDING)
                .orderByDesc(InvStockChangeLog::getId)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void enrichChangeLog(InvStockChangeLog log) {
        log.setChanges(diff(readSnapshot(log.getBeforeJson()), readSnapshot(log.getAfterJson())));
        if (StringUtils.hasText(log.getFlowId())) {
            log.setFlow(approvalService.findForBusiness(
                    InventoryApprovalService.BUSINESS_STOCK_EDIT, log.getId()));
        }
    }

    private void updateProfile(Long id, StockSnapshot snapshot, String operator) {
        var uw = Wrappers.<InvItem>lambdaUpdate()
                .eq(InvItem::getId, id)
                .set(InvItem::getMdItemId, snapshot.getMdItemId())
                .set(InvItem::getItemName, snapshot.getItemName())
                .set(InvItem::getKind, snapshot.getKind())
                .set(InvItem::getKindName, snapshot.getKindName())
                .set(InvItem::getSpec, snapshot.getSpec())
                .set(InvItem::getUnit, snapshot.getUnit())
                .set(InvItem::getSafetyQty, snapshot.getSafetyQty())
                .set(InvItem::getPreciousFlag, snapshot.getPreciousFlag())
                .set(InvItem::getAlertMobile, snapshot.getAlertMobile())
                .set(InvItem::getStatus, snapshot.getStatus())
                .set(InvItem::getRemark, snapshot.getRemark())
                .set(InvItem::getUpdateTime, LocalDateTime.now());
        if (operator != null) {
            uw.set(InvItem::getUpdateBy, operator);
        }
        itemMapper.update(null, uw);
    }

    private List<StockFieldChange> diff(StockSnapshot before, StockSnapshot after) {
        List<StockFieldChange> changes = new ArrayList<>();
        addChange(changes, "mdItemId", "主数据ID", before.getMdItemId(), after.getMdItemId());
        addChange(changes, "itemName", "名称", before.getItemName(), after.getItemName());
        addChange(changes, "kind", "种类", kindText(before.getKind()), kindText(after.getKind()));
        addChange(changes, "kindName", "分类名称", before.getKindName(), after.getKindName());
        addChange(changes, "spec", "规格", before.getSpec(), after.getSpec());
        addChange(changes, "unit", "单位", before.getUnit(), after.getUnit());
        addChange(changes, "safetyQty", "安全库存", qtyText(before.getSafetyQty()), qtyText(after.getSafetyQty()));
        addChange(changes, "preciousFlag", "是否贵重", yesNo(before.getPreciousFlag()), yesNo(after.getPreciousFlag()));
        addChange(changes, "alertMobile", "告警手机", before.getAlertMobile(), after.getAlertMobile());
        addChange(changes, "status", "状态", enableText(before.getStatus()), enableText(after.getStatus()));
        addChange(changes, "remark", "备注", before.getRemark(), after.getRemark());
        return changes;
    }

    private void addChange(List<StockFieldChange> changes, String field, String label, Object before, Object after) {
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

    private String qtyText(BigDecimal value) {
        return value == null ? "—" : value.stripTrailingZeros().toPlainString();
    }

    private String yesNo(Integer value) {
        return value == null ? "—" : (value == 1 ? "是" : "否");
    }

    private String enableText(Integer value) {
        return value == null ? "—" : (value == 1 ? "启用" : "停用");
    }

    private String kindText(String kind) {
        if ("KITCHEN".equals(kind)) {
            return "食材厨房";
        }
        if ("OFFICE".equals(kind)) {
            return "办公用品";
        }
        if ("CUSTOM".equals(kind)) {
            return "自定义分类";
        }
        return kind;
    }

    private List<String> changeLines(List<StockFieldChange> changes) {
        return changes.stream().map(change -> change.getLabel() + "：" + change.getBefore() + " → " + change.getAfter()).toList();
    }

    private String writeSnapshot(StockSnapshot snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException exception) {
            throw new BizException("修改内容无法保存");
        }
    }

    private StockSnapshot readSnapshot(String json) {
        if (!StringUtils.hasText(json)) {
            return new StockSnapshot();
        }
        try {
            return objectMapper.readValue(json, StockSnapshot.class);
        } catch (Exception exception) {
            log.warn("stock change snapshot read failed");
            return new StockSnapshot();
        }
    }

    private String displayName(LoginUser user) {
        if (StringUtils.hasText(user.getRealName())) {
            return user.getRealName().trim();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return String.valueOf(user.getUserId());
    }

    private String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private void updateQuantity(Long id, BigDecimal quantity) {
        var uw = Wrappers.<InvItem>lambdaUpdate()
                .eq(InvItem::getId, id)
                .set(InvItem::getQuantity, quantity)
                .set(InvItem::getUpdateTime, LocalDateTime.now());
        String user = SecurityUtils.getUsername();
        if (user != null) {
            uw.set(InvItem::getUpdateBy, user);
        }
        itemMapper.update(null, uw);
    }

    private InvItem lockItem(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用品不能为空");
        }
        InvItem item = itemMapper.selectForUpdate(id);
        if (item == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "用品不存在");
        }
        return item;
    }

    private InvItem requireItem(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用品不能为空");
        }
        InvItem item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "用品不存在");
        }
        return item;
    }

    private void requireRequest(StockSaveRequest request) {
        if (request == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请求不能为空");
        }
    }

    private Integer flag(Integer raw, Integer fallback) {
        if (raw == null) {
            if (fallback == null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "是否贵重不能为空");
            }
            return fallback;
        }
        if (raw != 0 && raw != 1) {
            throw new BizException(HttpStatus.BAD_REQUEST, "是否贵重只能是 0 或 1");
        }
        return raw;
    }

    private Integer status(Integer raw, Integer fallback) {
        if (raw == null) {
            return fallback;
        }
        if (raw != 0 && raw != 1) {
            throw new BizException(HttpStatus.BAD_REQUEST, "状态只能是 0 或 1");
        }
        return raw;
    }

    private String importUnit(String raw, int rowNo) {
        if (!StringUtils.hasText(raw)) {
            return "个";
        }
        return requireText(raw, 16, rowLabel(rowNo, "单位"));
    }

    private String requireText(String raw, int max, String label) {
        String value = text(raw, max, label);
        if (value == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, label + "不能为空");
        }
        return value;
    }

    private String text(String raw, int max, String label) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > max) {
            throw new BizException(HttpStatus.BAD_REQUEST, label + "不能超过" + max + "个字");
        }
        return value;
    }

    private String trimToNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }

    private String rowLabel(int rowNo, String label) {
        return "第" + rowNo + "行" + label;
    }

    private BigDecimal scale(BigDecimal raw) {
        return Qtys.zero(raw).setScale(3, RoundingMode.HALF_UP);
    }
}
