package com.hotel.integration.llm;

import java.math.BigDecimal;

/**
 * 识别出的一行明细。金额、单价识别不到时为空，由调用方人工校对。
 */
public record RecognizeLine(
        String productName,
        String unit,
        BigDecimal qty,
        BigDecimal unitPrice,
        BigDecimal amount,
        String remark,
        Integer lineNo
) {
}
