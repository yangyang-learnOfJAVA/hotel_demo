package com.hotel.inventory.alert.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.core.page.PageResult;
import com.hotel.integration.sms.SmsClient;
import com.hotel.inventory.alert.domain.AlertQuery;
import com.hotel.inventory.alert.domain.InvAlertLog;
import com.hotel.inventory.alert.mapper.InvAlertLogMapper;
import com.hotel.inventory.alert.service.AlertService;
import com.hotel.inventory.stock.domain.InvItem;
import com.hotel.inventory.stock.mapper.InvItemMapper;
import com.hotel.inventory.support.Pages;
import com.hotel.inventory.support.Qtys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 低于安全库存才发短信。发送不论成败都记日志并进入 24 小时冷却，避免每 10 分钟重发。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertServiceImpl implements AlertService {

    private static final String SUCCESS = "SUCCESS";
    private static final String FAIL = "FAIL";

    private final InvItemMapper itemMapper;
    private final InvAlertLogMapper alertLogMapper;
    private final SmsClient smsClient;

    @Override
    public void scanAndAlert() {
        int cleared = itemMapper.clearRecoveredAlert();
        LocalDateTime now = LocalDateTime.now();
        List<InvItem> lows = itemMapper.selectList(Wrappers.<InvItem>lambdaQuery()
                .eq(InvItem::getStatus, 1)
                .apply("alert_mobile IS NOT NULL AND CHAR_LENGTH(TRIM(alert_mobile)) > 0")
                .apply("quantity < safety_qty"));
        int sent = 0;
        for (InvItem item : lows) {
            try {
                if (alertOne(item, now)) {
                    sent++;
                }
            } catch (Exception ex) {
                log.error("safety stock alert failed itemId={}", item.getId(), ex);
            }
        }
        log.info("safety stock scan cleared={} low={} alerted={}", cleared, lows.size(), sent);
    }

    @Override
    public PageResult<InvAlertLog> page(AlertQuery query) {
        AlertQuery q = query == null ? new AlertQuery() : query;
        String name = trimToNull(q.getItemName());
        String mobile = trimToNull(q.getMobile());
        String status = trimToNull(q.getSendStatus());
        Page<InvAlertLog> page = alertLogMapper.selectPage(Pages.of(q), Wrappers.<InvAlertLog>lambdaQuery()
                .like(name != null, InvAlertLog::getItemName, name)
                .like(mobile != null, InvAlertLog::getMobile, mobile)
                .eq(status != null, InvAlertLog::getSendStatus, status)
                .orderByDesc(InvAlertLog::getId));
        return Pages.result(page);
    }

    /** @return 本次是否发出（含发送失败但已记日志） */
    private boolean alertOne(InvItem item, LocalDateTime now) {
        if (!StringUtils.hasText(item.getAlertMobile()) || !due(item.getLastAlertTime(), now)) {
            return false;
        }
        String content = clip(buildContent(item), 512);
        String sendStatus = SUCCESS;
        String error = null;
        try {
            smsClient.send(item.getAlertMobile().trim(), content);
        } catch (Exception ex) {
            sendStatus = FAIL;
            error = clip(ex.getMessage(), 512);
            log.warn("safety stock sms failed itemId={}", item.getId(), ex);
        }
        InvAlertLog row = new InvAlertLog();
        row.setItemId(item.getId());
        row.setItemName(item.getItemName());
        row.setQuantity(Qtys.zero(item.getQuantity()));
        row.setSafetyQty(Qtys.zero(item.getSafetyQty()));
        row.setMobile(item.getAlertMobile().trim());
        row.setContent(content);
        row.setSendStatus(sendStatus);
        row.setErrorMsg(error);
        alertLogMapper.insert(row);
        itemMapper.update(null, Wrappers.<InvItem>lambdaUpdate()
                .eq(InvItem::getId, item.getId())
                .set(InvItem::getLastAlertTime, now));
        return true;
    }

    private boolean due(LocalDateTime last, LocalDateTime now) {
        return last == null || !last.isAfter(now.minusHours(24));
    }

    private String buildContent(InvItem item) {
        return "用品" + item.getItemName()
                + "当前库存" + plain(item.getQuantity())
                + "，低于安全库存" + plain(item.getSafetyQty())
                + "，请及时补货";
    }

    private String plain(BigDecimal value) {
        return Qtys.zero(value).stripTrailingZeros().toPlainString();
    }

    private String clip(String text, int max) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String value = text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String trimToNull(String raw) {
        return StringUtils.hasText(raw) ? raw.trim() : null;
    }
}
