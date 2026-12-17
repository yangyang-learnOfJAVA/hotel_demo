package com.hotel.inventory.apply.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.inventory.apply.domain.ApplyCreateRequest;
import com.hotel.inventory.apply.domain.ApplyQuery;
import com.hotel.inventory.apply.domain.ApplyReviewDecision;
import com.hotel.inventory.apply.domain.InvApply;
import com.hotel.inventory.apply.domain.InvApplyLine;
import com.hotel.inventory.apply.mapper.InvApplyLineMapper;
import com.hotel.inventory.apply.mapper.InvApplyMapper;
import com.hotel.inventory.apply.service.ApplyService;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.domain.InvStockTxn;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.stock.mapper.InvStockTxnMapper;
import com.hotel.inventory.support.BizNos;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.Qtys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Local mock approval: applications reserve no stock; approval locks and deducts as one transaction. */
@Service
@RequiredArgsConstructor
public class ApplyServiceImpl implements ApplyService {

    private static final String TXN_OUT = "OUT_APPLY";

    private final InvApplyMapper applyMapper;
    private final InvApplyLineMapper lineMapper;
    private final InvItemMapper itemMapper;
    private final InvStockTxnMapper txnMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvApply review(Long id, ApplyReviewDecision decision) {
        requireReviewer();
        InvApply apply = applyMapper.selectForUpdate(id);
        if (apply == null) throw new BizException(HttpStatus.NOT_FOUND, "申领单不存在");
        if (!"PENDING".equals(apply.getApprovalStatus())) throw new BizException(HttpStatus.BAD_REQUEST, "该申领单已处理");
        String remark = text(decision == null ? null : decision.remark(), 255, "审批意见");
        String action = decision == null ? "" : trimToNull(decision.decision());
        String reviewer = applicantName(SecurityUtils.getLoginUser());
        if ("REJECTED".equals(action)) {
            if (!StringUtils.hasText(remark)) throw new BizException(HttpStatus.BAD_REQUEST, "退回必须填写原因");
            apply.setApprovalStatus("REJECTED");
            apply.setStatus("REJECTED");
            apply.setApprovedBy(reviewer);
            apply.setApprovedAt(LocalDateTime.now());
            apply.setReviewRemark(remark);
            applyMapper.updateById(apply);
            return detail(id);
        }
        if (!"APPROVED".equals(action)) throw new BizException(HttpStatus.BAD_REQUEST, "请选择通过或退回");
        var applyLines = lineMapper.selectList(Wrappers.<InvApplyLine>lambdaQuery().eq(InvApplyLine::getApplyId, id));
        if (applyLines.isEmpty()) throw new BizException(HttpStatus.BAD_REQUEST, "申领明细为空");
        List<Long> itemIds = applyLines.stream().map(InvApplyLine::getItemId).distinct().sorted().toList();
        Map<Long, InvItem> locked = new LinkedHashMap<>();
        for (Long itemId : itemIds) {
            InvItem item = itemMapper.selectForUpdate(itemId);
            if (item == null || Integer.valueOf(0).equals(item.getStatus())) throw new BizException(HttpStatus.BAD_REQUEST, "申领用品不存在或已停用");
            locked.put(itemId, item);
        }
        Map<Long, BigDecimal> need = new LinkedHashMap<>();
        for (InvApplyLine line : applyLines) need.merge(line.getItemId(), Qtys.positive(line.getApplyQty(), "申领数量"), BigDecimal::add);
        for (var entry : need.entrySet()) {
            InvItem item = locked.get(entry.getKey());
            BigDecimal have = scale(item.getQuantity());
            if (have.compareTo(entry.getValue()) < 0) throw new BizException(HttpStatus.BAD_REQUEST,
                    "审批失败，库存不足：" + item.getItemName() + " 现有" + plain(have) + " 需要" + plain(entry.getValue()));
        }
        Map<Long, BigDecimal> cursor = new LinkedHashMap<>();
        locked.forEach((itemId, item) -> cursor.put(itemId, scale(item.getQuantity())));
        for (InvApplyLine line : applyLines) {
            InvItem item = locked.get(line.getItemId());
            BigDecimal before = cursor.get(line.getItemId());
            BigDecimal after = before.subtract(scale(line.getApplyQty()));
            cursor.put(line.getItemId(), after);
            InvStockTxn txn = new InvStockTxn();
            txn.setItemId(item.getId()); txn.setTxnType(TXN_OUT); txn.setQty(line.getApplyQty());
            txn.setQtyBefore(before); txn.setQtyAfter(after); txn.setBizId(id); txn.setBizNo(apply.getApplyNo());
            txn.setRemark(apply.getPurpose()); txnMapper.insert(txn);
        }
        String operator = SecurityUtils.getUsername();
        for (var entry : cursor.entrySet()) {
            var uw = Wrappers.<InvItem>lambdaUpdate().eq(InvItem::getId, entry.getKey())
                    .set(InvItem::getQuantity, entry.getValue()).set(InvItem::getUpdateTime, LocalDateTime.now());
            if (operator != null) uw.set(InvItem::getUpdateBy, operator);
            itemMapper.update(null, uw);
        }
        apply.setApprovalStatus("APPROVED"); apply.setStatus("DONE"); apply.setApprovedBy(reviewer);
        apply.setApprovedAt(LocalDateTime.now()); apply.setReviewRemark(remark); applyMapper.updateById(apply);
        return detail(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvApply create(ApplyCreateRequest request) {
        requireApplicant();
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "申领明细不能为空");
        }
        List<Long> lockIds = request.getLines().stream()
                .map(line -> {
                    if (line == null || line.getItemId() == null) {
                        throw new BizException(HttpStatus.BAD_REQUEST, "用品不能为空");
                    }
                    return line.getItemId();
                })
                .distinct()
                .sorted()
                .toList();
        Map<Long, InvItem> locked = new LinkedHashMap<>();
        for (Long itemId : lockIds) {
            InvItem item = itemMapper.selectForUpdate(itemId);
            if (item == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "用品不存在");
            }
            locked.put(itemId, item);
        }

        for (ApplyCreateRequest.Line line : request.getLines()) {
            Qtys.positive(line.getApplyQty(), "申领数量");
        }
        LoginUser user = SecurityUtils.getLoginUser();
        String purpose = text(request.getPurpose(), 255, "用途");
        InvApply apply = new InvApply();
        apply.setApplyNo(BizNos.next("AP"));
        apply.setApplicantId(user.getUserId());
        apply.setApplicantName(applicantName(user));
        apply.setPurpose(purpose);
        apply.setStatus("PENDING");
        apply.setApprovalStatus("PENDING");
        applyMapper.insert(apply);
        for (ApplyCreateRequest.Line line : request.getLines()) {
            InvItem item = locked.get(line.getItemId());
            BigDecimal qty = Qtys.positive(line.getApplyQty(), "申领数量");

            InvApplyLine row = new InvApplyLine();
            row.setApplyId(apply.getId());
            row.setItemId(item.getId());
            row.setItemName(item.getItemName());
            row.setUnit(StringUtils.hasText(item.getUnit()) ? item.getUnit() : "个");
            row.setApplyQty(qty);
            lineMapper.insert(row);
        }
        return detail(apply.getId());
    }

    @Override
    public PageResult<InvApply> page(ApplyQuery query) {
        ApplyQuery q = query == null ? new ApplyQuery() : query;
        if (q.getBeginTime() != null && q.getEndTime() != null && q.getBeginTime().isAfter(q.getEndTime())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "开始时间不能晚于结束时间");
        }
        String applicant = trimToNull(q.getApplicantName());
        String itemName = trimToNull(q.getItemName());
        Page<InvApply> page = applyMapper.selectPage(Pages.of(q), Wrappers.<InvApply>lambdaQuery()
                .eq(SecurityUtils.getLoginUser().getRoles().contains("APPLICANT"),
                        InvApply::getApplicantId, SecurityUtils.getUserId())
                .like(applicant != null, InvApply::getApplicantName, applicant)
                .ge(q.getBeginTime() != null, InvApply::getCreateTime, q.getBeginTime())
                .le(q.getEndTime() != null, InvApply::getCreateTime, q.getEndTime())
                .apply(itemName != null,
                        "EXISTS (SELECT 1 FROM inv_apply_line l WHERE l.apply_id = inv_apply.id AND l.deleted = 0 AND l.item_name LIKE {0})",
                        "%" + itemName + "%")
                .orderByDesc(InvApply::getCreateTime)
                .orderByDesc(InvApply::getId));
        fillLines(page.getRecords());
        return Pages.result(page);
    }

    @Override
    public InvApply detail(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "申领单不能为空");
        }
        InvApply apply = applyMapper.selectById(id);
        if (apply == null || (SecurityUtils.getLoginUser().getRoles().contains("APPLICANT")
                && !SecurityUtils.getUserId().equals(apply.getApplicantId()))) {
            throw new BizException(HttpStatus.NOT_FOUND, "申领单不存在");
        }
        fillLines(List.of(apply));
        return apply;
    }

    private void fillLines(List<InvApply> applies) {
        if (applies == null || applies.isEmpty()) {
            return;
        }
        List<Long> ids = applies.stream().map(InvApply::getId).toList();
        Map<Long, List<InvApplyLine>> grouped = lineMapper.selectList(Wrappers.<InvApplyLine>lambdaQuery()
                        .in(InvApplyLine::getApplyId, ids)
                        .orderByAsc(InvApplyLine::getId))
                .stream()
                .collect(Collectors.groupingBy(InvApplyLine::getApplyId));
        for (InvApply apply : applies) {
            apply.setLines(grouped.getOrDefault(apply.getId(), List.of()));
        }
    }

    private String applicantName(LoginUser user) {
        if (StringUtils.hasText(user.getRealName())) {
            return user.getRealName().trim();
        }
        if (StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return String.valueOf(user.getUserId());
    }

    private BigDecimal scale(BigDecimal raw) {
        return Qtys.zero(raw).setScale(3, RoundingMode.HALF_UP);
    }

    private String plain(BigDecimal value) {
        return scale(value).stripTrailingZeros().toPlainString();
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

    private void requireReviewer() {
        var roles = SecurityUtils.getLoginUser().getRoles();
        if (roles == null || roles.size() != 1 || !(roles.contains("ADMIN") || roles.contains("WAREHOUSE")))
            throw new BizException(HttpStatus.FORBIDDEN, "仅管理员或仓管可审批用品申领");
    }

    private void requireApplicant() {
        var roles = SecurityUtils.getLoginUser().getRoles();
        if (roles == null || roles.size() != 1 || !roles.contains("APPLICANT"))
            throw new BizException(HttpStatus.FORBIDDEN, "仅用品申领人可发起申领");
    }
}
