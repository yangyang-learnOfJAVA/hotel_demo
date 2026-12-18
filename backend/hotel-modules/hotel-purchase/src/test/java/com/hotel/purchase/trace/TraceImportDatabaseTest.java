package com.hotel.purchase.trace;

import com.alibaba.excel.EasyExcel;
import com.hotel.common.exception.BizException;
import com.hotel.purchase.delivery.DeliveryTraceSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "HOTEL_TRACE_DB_VERIFY", matches = "1")
class TraceImportDatabaseTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private MockMultipartFile file(List<TraceImportRow> rows) {
        var output = new ByteArrayOutputStream();
        EasyExcel.write(output, TraceImportRow.class).sheet("测试数据").doWrite(rows);
        return new MockMultipartFile("file", "test.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
    }

    @Test void previewConfirmDedupeVoidAndReimportUseTemporaryTablesOnly() throws Exception {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("../../../.env"))) { properties.load(reader); }
        try (var connection = DriverManager.getConnection("jdbc:mysql://127.0.0.1:3307/hotel_mgmt?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai", "hotel", properties.getProperty("MYSQL_PASSWORD"))) {
            var ds = new SingleConnectionDataSource(connection, true);
            var jdbc = new JdbcTemplate(ds);
            var sql = new ClassPathResource("db/20261217_trace_manual_import.sql").getContentAsString(StandardCharsets.UTF_8)
                    .replace("CREATE TABLE IF NOT EXISTS", "CREATE TEMPORARY TABLE");
            ScriptUtils.executeSqlScript(connection, new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)));
            jdbc.execute("CREATE TEMPORARY TABLE pur_precious_name (item_name VARCHAR(128))");
            jdbc.execute("CREATE TEMPORARY TABLE sys_station (station_name VARCHAR(64),deleted INT,status INT)");
            jdbc.execute("CREATE TEMPORARY TABLE pur_catalog_item (item_name VARCHAR(128),unit VARCHAR(32))");
            jdbc.execute("CREATE TEMPORARY TABLE pur_kitchen_clock (id INT,updated_at DATETIME)");
            jdbc.execute("CREATE TEMPORARY TABLE pur_food_loss (id VARCHAR(64),item_name VARCHAR(128),station_name VARCHAR(64),person_name VARCHAR(64),quantity DECIMAL(18,3),unit VARCHAR(32),reason VARCHAR(500),created_at DATETIME,record_type VARCHAR(12),demo TINYINT)");
            jdbc.update("INSERT INTO pur_precious_name VALUES ('三文鱼')");
            jdbc.update("INSERT INTO sys_station VALUES ('热厨',0,1),('停用岗位',0,0)");
            jdbc.update("INSERT INTO pur_catalog_item VALUES ('三文鱼','斤')");
            jdbc.update("INSERT INTO pur_kitchen_clock VALUES (1,NOW())");
            var service = new TraceImportService(jdbc, event -> { });
            var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
            TraceImportServiceTest.login("ADMIN");
            var upload = file(List.of(TraceImportServiceTest.row("期初", "0"), TraceImportServiceTest.row("使用", "3.5")));
            var preview = service.preview(upload);
            assertEquals(2, preview.validCount()); assertEquals(0, preview.errorCount());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event", Integer.class));
            var disabled = TraceImportServiceTest.row("使用", "1"); disabled.setDepartment("停用岗位");
            assertEquals(1, service.preview(file(List.of(disabled))).errorCount());
            assertThrows(BizException.class, () -> tx.execute(status -> service.confirm(upload, preview.fileHash(), false)));
            assertThrows(BizException.class, () -> tx.execute(status -> service.confirm(upload, "changed-file", true)));
            var result = tx.execute(status -> service.confirm(upload, preview.fileHash(), true));
            assertNotNull(result); assertEquals(2, result.rowCount());
            assertEquals(2, service.preview(upload).errorCount());
            assertThrows(BizException.class, () -> tx.execute(status -> service.confirm(upload, preview.fileHash(), true)));
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event", Integer.class));
            assertEquals(1, service.batches().size());
            assertThrows(BizException.class, () -> service.voidBatch(result.batchId(), ""));
            tx.executeWithoutResult(status -> service.voidBatch(result.batchId(), "测试撤销"));
            assertEquals("VOID", service.batches().get(0).status());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event WHERE active_key IS NOT NULL", Integer.class));
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event", Integer.class), "Voiding preserves history");
            assertEquals(0, service.preview(upload).errorCount());
            tx.execute(status -> service.confirm(upload, preview.fileHash(), true));
            assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event", Integer.class));
            // Manual records are immediately visible in trace; voided batch is excluded.
            var deliveries = mock(DeliveryTraceSource.class);
            when(deliveries.read(any())).thenReturn(new DeliveryTraceSource.Snapshot(List.of(), 0));
            var board = new PreciousTraceService(deliveries, jdbc).board("2026-01-01");
            assertEquals(2, board.manualEvents().size()); assertEquals(1, board.openingCount());
            assertFalse(board.balanceAvailable());
            assertEquals(0, new PreciousTraceService(deliveries, jdbc).board("2025-12-31").manualEvents().size());
            // Full-store opening and cross-day registered consumption; demo rows are excluded.
            jdbc.update("UPDATE pur_trace_manual_event SET department='全店',quantity=10 WHERE event_type='OPENING'");
            jdbc.update("INSERT INTO pur_food_loss VALUES ('u','三文鱼','热厨','员工',2,'斤','使用','2026-01-02 10:00:00','USAGE',0),('l','三文鱼','热厨','员工',1,'斤','损耗','2026-01-02 11:00:00','LOSS',0),('d','三文鱼','热厨','员工',99,'斤','演示','2026-01-02 12:00:00','USAGE',1)");
            when(deliveries.read(any(), any())).thenReturn(new DeliveryTraceSource.Snapshot(List.of(), 0));
            var cumulative = new PreciousTraceService(deliveries, jdbc).board("2026-01-02");
            assertTrue(cumulative.balanceAvailable());
            var balance = cumulative.balances().get(0);
            assertEquals(0, new java.math.BigDecimal("5").compareTo(balance.total()));
            assertEquals(0, new java.math.BigDecimal("2.75").compareTo(balance.usage()));
            assertEquals(0, new java.math.BigDecimal("1.75").compareTo(balance.remaining()));
            assertEquals("2026-01-01", balance.startDate());
            assertEquals(4, balance.details().size());
            assertTrue(balance.details().stream().anyMatch(d -> d.source().equals("员工登记") && d.person().equals("员工")));
            assertEquals(0, balance.details().stream().filter(d -> d.type().equals("USAGE"))
                    .map(PreciousBalance.Detail::quantity).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add).compareTo(balance.usage()));
            var json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().writeValueAsString(cumulative);
            assertTrue(json.contains("\"remaining\":1.75"));
            TraceImportServiceTest.login("BUYER");
            var buyerBoard = new PreciousTraceService(deliveries, jdbc).board("2026-01-01");
            assertEquals(2, buyerBoard.manualEvents().size());
            assertTrue(buyerBoard.balances().isEmpty());
            assertThrows(BizException.class, service::batches);
            TraceImportServiceTest.login("ADMIN");
            var duplicateInFile = file(List.of(TraceImportServiceTest.row("使用", "1"), TraceImportServiceTest.row("使用", "2")));
            assertTrue(service.preview(duplicateInFile).errorCount() > 0);
            var invalidRow = TraceImportServiceTest.row("使用", "-1"); invalidRow.setSourceNo("NEW");
            var mixed = file(List.of(TraceImportServiceTest.row("使用", "1"), invalidRow));
            var mixedPreview = service.preview(mixed);
            assertTrue(mixedPreview.errorCount() > 0);
            assertThrows(BizException.class, () -> tx.execute(status -> service.confirm(mixed, mixedPreview.fileHash(), true)));
            assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM pur_trace_manual_event", Integer.class));
        }
    }
}
