package com.hotel.integration.llm;

import java.math.BigDecimal;
import java.util.List;

/**
 * 识别结果。解析失败时仍返回 rawText / rawJson，lines 可能为空，避免静默丢原文。
 */
public record RecognizeResult(
        String rawText,
        String rawJson,
        List<RecognizeLine> lines,
        Double confidence,
        String documentNo,
        String documentDate,
        String supplierName,
        String customerName,
        BigDecimal totalAmount
) {
}
