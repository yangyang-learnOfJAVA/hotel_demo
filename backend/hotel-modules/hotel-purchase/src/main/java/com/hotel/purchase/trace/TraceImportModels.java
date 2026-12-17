package com.hotel.purchase.trace;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class TraceImportModels {
    private TraceImportModels() { }
    public record CheckedRow(int rowNo, String type, String occurredAt, String itemName,
                             String department, BigDecimal quantity, String unit, String actor,
                             String sourceNo, String sourceLine, String remark, List<String> errors) { }
    public record Preview(String fileHash, int validCount, int errorCount, List<CheckedRow> rows) { }
    public record ImportResult(String batchId, int rowCount) { }
    public record Batch(String id, String fileName, int rowCount, String status, String importedBy,
                        LocalDateTime importedAt, String voidedBy, LocalDateTime voidedAt, String voidReason) { }
    public record VoidRequest(String reason) { }
    public record ManualEvent(String eventId, String type, LocalDateTime occurredAt, String itemName,
                              String department, BigDecimal quantity, String unit, String actor,
                              String sourceNo, String sourceLine, String remark, String batchId,
                              String importedBy, LocalDateTime importedAt) { }
}
