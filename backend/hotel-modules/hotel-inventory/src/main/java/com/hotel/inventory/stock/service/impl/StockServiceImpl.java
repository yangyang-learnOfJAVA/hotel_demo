package com.hotel.inventory.stock.service.impl;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.page.PageQuery;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.inventory.stock.domain.InboundRequest;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvItemImportRow;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.domain.StockQuery;
import com.hotel.inventory.stock.domain.StockSaveRequest;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.stock.mapper.InvStockTxnMapper;
import com.hotel.inventory.stock.service.StockService;
import com.hotel.inventory.support.ItemKinds;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.Qtys;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 用品台账。新建和导入可以带初始数量；之后改数量只走入库或申领。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StockServiceImpl implements StockService {

    private static final String TXN_IN = "IN";

    private final InvItemMapper itemMapper;
    private final InvStockTxnMapper txnMapper;

    @Override
    public PageResult<InvItem> page(StockQuery query) {
        StockQuery q = query == null ? new StockQuery() : query;
        String name = trimToNull(q.getItemName());
        String kind = StringUtils.hasText(q.getKind()) ? normalizeKind(q.getKind()) : null;
        Page<InvItem> page = itemMapper.selectPage(Pages.of(q), Wrappers.<InvItem>lambdaQuery()
                .like(name != null, InvItem::getItemName, name)
                .eq(kind != null, InvItem::getKind, kind)
                .eq(StringUtils.hasText(q.getKindName()), InvItem::getKindName, q.getKindName().trim())
                .eq(q.getPreciousFlag() != null, InvItem::getPreciousFlag, q.getPreciousFlag())
                .apply(Boolean.TRUE.equals(q.getLowStock()), "quantity < safety_qty")
                .orderByDesc(InvItem::getId));
        return Pages.result(page);
    }

    @Override
    public InvItem get(Long id) {
        return requireItem(id);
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
        InvItem existing = requireItem(id);
        fillProfile(existing, request, false);
        var uw = Wrappers.<InvItem>lambdaUpdate()
                .eq(InvItem::getId, id)
                .set(InvItem::getMdItemId, existing.getMdItemId())
                .set(InvItem::getItemName, existing.getItemName())
                .set(InvItem::getKind, existing.getKind())
                .set(InvItem::getKindName, existing.getKindName())
                .set(InvItem::getSpec, existing.getSpec())
                .set(InvItem::getUnit, existing.getUnit())
                .set(InvItem::getSafetyQty, existing.getSafetyQty())
                .set(InvItem::getPreciousFlag, existing.getPreciousFlag())
                .set(InvItem::getAlertMobile, existing.getAlertMobile())
                .set(InvItem::getStatus, existing.getStatus())
                .set(InvItem::getRemark, existing.getRemark())
                .set(InvItem::getUpdateTime, LocalDateTime.now());
        String user = SecurityUtils.getUsername();
        if (user != null) {
            uw.set(InvItem::getUpdateBy, user);
        }
        itemMapper.update(null, uw);
        return itemMapper.selectById(id);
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
        List<InvItemImportRow> rows = readRows(file);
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

    private List<InvItemImportRow> readRows(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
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
