package com.hotel.inventory.check.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.inventory.check.domain.CheckCreateRequest;
import com.hotel.inventory.check.domain.CheckQuery;
import com.hotel.inventory.check.domain.InvCheck;
import com.hotel.inventory.check.domain.InvCheckLine;
import com.hotel.inventory.check.mapper.InvCheckLineMapper;
import com.hotel.inventory.check.mapper.InvCheckMapper;
import com.hotel.inventory.check.service.CheckService;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.support.BizNos;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.Qtys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 贵重品账实。只记账面和实盘的差，不把差额写回库存。
 */
@Service
@RequiredArgsConstructor
public class CheckServiceImpl implements CheckService {

    private final InvCheckMapper checkMapper;
    private final InvCheckLineMapper lineMapper;
    private final InvItemMapper itemMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public InvCheck create(CheckCreateRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BizException(HttpStatus.BAD_REQUEST, "盘点明细不能为空");
        }
        List<InvItem> items = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (CheckCreateRequest.Line line : request.getLines()) {
            if (line == null || line.getItemId() == null) {
                throw new BizException(HttpStatus.BAD_REQUEST, "用品不能为空");
            }
            InvItem item = itemMapper.selectById(line.getItemId());
            if (item == null) {
                throw new BizException(HttpStatus.NOT_FOUND, "用品不存在");
            }
            if (!seen.add(item.getId())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "用品重复：" + item.getItemName());
            }
            if (!Integer.valueOf(1).equals(item.getPreciousFlag())) {
                throw new BizException(HttpStatus.BAD_REQUEST, "仅贵重品可盘点：" + item.getItemName());
            }
            Qtys.notNegative(line.getActualQty(), "实盘数量");
            items.add(item);
        }

        InvCheck check = new InvCheck();
        check.setCheckNo(BizNos.next("CK"));
        check.setCheckDate(request.getCheckDate() == null ? LocalDate.now() : request.getCheckDate());
        check.setStatus("DONE");
        check.setRemark(text(request.getRemark(), 255, "备注"));
        checkMapper.insert(check);

        for (int i = 0; i < request.getLines().size(); i++) {
            CheckCreateRequest.Line line = request.getLines().get(i);
            InvItem item = items.get(i);
            BigDecimal book = scale(item.getQuantity());
            BigDecimal actual = Qtys.notNegative(line.getActualQty(), "实盘数量");
            InvCheckLine row = new InvCheckLine();
            row.setCheckId(check.getId());
            row.setItemId(item.getId());
            row.setItemName(item.getItemName());
            row.setUnit(StringUtils.hasText(item.getUnit()) ? item.getUnit() : "个");
            row.setBookQty(book);
            row.setActualQty(actual);
            row.setDiffQty(actual.subtract(book));
            row.setRemark(text(line.getRemark(), 255, "备注"));
            lineMapper.insert(row);
        }
        return detail(check.getId());
    }

    @Override
    public PageResult<InvCheck> page(CheckQuery query) {
        CheckQuery q = query == null ? new CheckQuery() : query;
        if (q.getBeginDate() != null && q.getEndDate() != null && q.getBeginDate().isAfter(q.getEndDate())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        Page<InvCheck> page = checkMapper.selectPage(Pages.of(q), Wrappers.<InvCheck>lambdaQuery()
                .ge(q.getBeginDate() != null, InvCheck::getCheckDate, q.getBeginDate())
                .le(q.getEndDate() != null, InvCheck::getCheckDate, q.getEndDate())
                .orderByDesc(InvCheck::getCheckDate)
                .orderByDesc(InvCheck::getId));
        PageResult<InvCheck> result = Pages.result(page);
        if (!result.getRows().isEmpty()) {
            List<Long> ids = result.getRows().stream().map(InvCheck::getId).toList();
            Map<Long, List<InvCheckLine>> lines = new LinkedHashMap<>();
            for (InvCheckLine line : lineMapper.selectList(Wrappers.<InvCheckLine>lambdaQuery()
                    .in(InvCheckLine::getCheckId, ids)
                    .orderByAsc(InvCheckLine::getId))) {
                lines.computeIfAbsent(line.getCheckId(), key -> new ArrayList<>()).add(line);
            }
            result.getRows().forEach(check -> check.setLines(lines.getOrDefault(check.getId(), List.of())));
        }
        return result;
    }

    @Override
    public InvCheck detail(Long id) {
        InvCheck check = requireCheck(id);
        check.setLines(lineMapper.selectList(Wrappers.<InvCheckLine>lambdaQuery()
                .eq(InvCheckLine::getCheckId, id)
                .orderByAsc(InvCheckLine::getId)));
        return check;
    }

    @Override
    public List<InvCheckLine> listDiff(Long checkId) {
        Long id = checkId;
        if (id == null) {
            InvCheck latest = checkMapper.selectOne(Wrappers.<InvCheck>lambdaQuery()
                    .orderByDesc(InvCheck::getId)
                    .last("LIMIT 1"));
            if (latest == null) {
                return List.of();
            }
            id = latest.getId();
        } else {
            requireCheck(id);
        }
        return lineMapper.selectList(Wrappers.<InvCheckLine>lambdaQuery()
                .eq(InvCheckLine::getCheckId, id)
                .apply("diff_qty <> 0")
                .orderByAsc(InvCheckLine::getId));
    }

    private InvCheck requireCheck(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "盘点单不能为空");
        }
        InvCheck check = checkMapper.selectById(id);
        if (check == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "盘点单不存在");
        }
        return check;
    }

    private BigDecimal scale(BigDecimal raw) {
        return Qtys.zero(raw).setScale(3, RoundingMode.HALF_UP);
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
}
