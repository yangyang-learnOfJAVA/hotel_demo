package com.hotel.purchase.trace;

import java.math.BigDecimal;
import java.util.List;

public record PreciousTraceBoard(String date, String fetchedAt, String receiptStatus,
                                 String usageStatus, boolean balanceAvailable,
                                 boolean lossDetailsVisible, int draftCount, int confirmedLineCount,
                                 int unclassifiedLineCount, List<ReceiptEvent> receipts,
                                 List<LossEvent> losses, List<String> missingReasons,
                                 List<TraceImportModels.ManualEvent> manualEvents, int openingCount, List<LossEvent> usageRecords, List<PreciousBalance.Row> balances) {
    public record ReceiptEvent(String eventId, long deliveryId, String deliveryNo, Integer lineNo,
                               String date, String itemName, String originalName, BigDecimal quantity,
                               String unit, BigDecimal unitPrice, BigDecimal amount,
                               String supplier, String actor, String confirmedAt,
                               boolean mappingRequired, String mappingNote, String recognitionNote) { }

    public record LossEvent(String eventId, String itemName, String department, String person,
                            BigDecimal quantity, String unit, String reason, String occurredAt, boolean demo) { }
}
