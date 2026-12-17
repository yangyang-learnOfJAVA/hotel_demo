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

/**
 * 申领备案即扣库存。先锁行再校验，任一用品不够则整单失败。
 */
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
    public InvApply create(ApplyCreateRequest request) {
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

        Map<Long, BigDecimal> needByItem = new LinkedHashMap<>();
        for (ApplyCreateRequest.Line line : request.getLines()) {
            BigDecimal qty = Qtys.positive(line.getApplyQty(), "申领数量");
            needByItem.merge(line.getItemId(), qty, BigDecimal::add);
        }
        for (Map.Entry<Long, BigDecimal> entry : needByItem.entrySet()) {
            InvItem item = locked.get(entry.getKey());
            BigDecimal have = scale(item.getQuantity());
            if (have.compareTo(entry.getValue()) < 0) {
                throw new BizException(HttpStatus.BAD_REQUEST,
                        "库存不足：" + item.getItemName() + " 现有" + plain(have) + " 需要" + plain(entry.getValue()));
            }
        }

        LoginUser user = SecurityUtils.getLoginUser();
        String purpose = text(request.getPurpose(), 255, "用途");
        InvApply apply = new InvApply();
        apply.setApplyNo(BizNos.next("AP"));
        apply.setApplicantId(user.getUserId());
        apply.setApplicantName(applicantName(user));
        apply.setPurpose(purpose);
        apply.setStatus("DONE");
        applyMapper.insert(apply);

        Map<Long, BigDecimal> cursor = new LinkedHashMap<>();
        locked.forEach((id, item) -> cursor.put(id, scale(item.getQuantity())));
        for (ApplyCreateRequest.Line line : request.getLines()) {
            InvItem item = locked.get(line.getItemId());
            BigDecimal qty = Qtys.positive(line.getApplyQty(), "申领数量");
            BigDecimal before = cursor.get(item.getId());
            BigDecimal after = before.subtract(qty);
            cursor.put(item.getId(), after);

            InvApplyLine row = new InvApplyLine();
            row.setApplyId(apply.getId());
            row.setItemId(item.getId());
            row.setItemName(item.getItemName());
            row.setUnit(StringUtils.hasText(item.getUnit()) ? item.getUnit() : "个");
            row.setApplyQty(qty);
            lineMapper.insert(row);

            InvStockTxn txn = new InvStockTxn();
            txn.setItemId(item.getId());
            txn.setTxnType(TXN_OUT);
            txn.setQty(qty);
            txn.setQtyBefore(before);
            txn.setQtyAfter(after);
            txn.setBizId(apply.getId());
            txn.setBizNo(apply.getApplyNo());
            txn.setRemark(purpose);
            txnMapper.insert(txn);
        }
        String operator = SecurityUtils.getUsername();
        LocalDateTime now = LocalDateTime.now();
        for (Map.Entry<Long, BigDecimal> entry : cursor.entrySet()) {
            var uw = Wrappers.<InvItem>lambdaUpdate()
                    .eq(InvItem::getId, entry.getKey())
                    .set(InvItem::getQuantity, entry.getValue())
                    .set(InvItem::getUpdateTime, now);
            if (operator != null) {
                uw.set(InvItem::getUpdateBy, operator);
            }
            itemMapper.update(null, uw);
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
}
