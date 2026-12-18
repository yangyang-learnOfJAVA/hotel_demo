package com.hotel.purchase.delivery;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/** Session-local temporary tables shadow production names; no business table is written. */
@EnabledIfEnvironmentVariable(named = "HOTEL_TRACE_DB_VERIFY", matches = "1")
class DeliveryTraceSourceDatabaseTest {
    @Test
    void confirmedLinesExcludeDraftsDeletedRowsAndOtherDatesWithoutMultiplyingMatches() throws Exception {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("../../../.env"))) { properties.load(reader); }
        try (var connection = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:3307/hotel_mgmt?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                "hotel", properties.getProperty("MYSQL_PASSWORD"))) {
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            jdbc.execute("CREATE TEMPORARY TABLE pur_delivery (id BIGINT,delivery_no VARCHAR(64),delivery_date DATE,supplier_name VARCHAR(64),status VARCHAR(16),confirmed_by VARCHAR(64),confirmed_at DATETIME,recognition_note VARCHAR(255),deleted INT)");
            jdbc.execute("CREATE TEMPORARY TABLE pur_delivery_line (id BIGINT,delivery_id BIGINT,line_no INT,product_name VARCHAR(128),qty DECIMAL(18,3),unit VARCHAR(32),unit_price DECIMAL(12,2),amount DECIMAL(14,2),deleted INT)");
            jdbc.execute("CREATE TEMPORARY TABLE pur_delivery_match (id BIGINT,delivery_line_id BIGINT,entry_id VARCHAR(128))");
            jdbc.execute("CREATE TEMPORARY TABLE pur_req_entry (id VARCHAR(128),item_name VARCHAR(128),deleted INT)");
            jdbc.update("INSERT INTO pur_delivery VALUES (1,'A','2026-12-17','供应商','CONFIRMED','采购','2026-12-18 09:00:00',NULL,0),(2,'B','2026-12-17','供应商','DRAFT',NULL,NULL,NULL,0),(3,'C','2026-12-17','供应商','CONFIRMED','采购',NOW(),NULL,1),(4,'D','2026-12-16','供应商','CONFIRMED','采购',NOW(),NULL,0)");
            jdbc.update("INSERT INTO pur_delivery_line VALUES (11,1,1,'三文鱼SJP',8,'公斤',50,400,0),(12,1,2,'三文鱼',100,'公斤',50,5000,1),(21,2,1,'三文鱼',100,'公斤',50,5000,0),(31,3,1,'三文鱼',100,'公斤',50,5000,0),(41,4,1,'三文鱼',100,'公斤',50,5000,0)");
            jdbc.update("INSERT INTO pur_req_entry VALUES ('a','三文鱼',0),('b','三文鱼',0)");
            jdbc.update("INSERT INTO pur_delivery_match VALUES (1,11,'a'),(2,11,'b')");
            var source = new DeliveryTraceSource(jdbc);
            var snapshot = source.read(LocalDate.of(2026, 12, 17));
            assertEquals(1, snapshot.draftCount());
            assertEquals(1, snapshot.receipts().size());
            var row = snapshot.receipts().get(0);
            assertEquals(11, row.lineId());
            assertEquals(0, new BigDecimal("8").compareTo(row.quantity()));
            assertEquals(List.of("三文鱼", "三文鱼"), row.matchedNames());
            assertEquals("2026-12-17", row.date());
            assertEquals(snapshot, source.read(LocalDate.of(2026, 12, 17)), "Repeated reads must not create duplicate events");
            assertTrue(source.read(LocalDate.of(2026, 12, 19)).receipts().isEmpty());
            var range = source.read(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 18));
            assertEquals(2, range.receipts().size());
            assertEquals(1, range.draftCount());
            // Missing referenced entries must remain visible as an unresolved mapping.
            jdbc.update("INSERT INTO pur_delivery_match VALUES (3,11,'missing')");
            assertTrue(source.read(LocalDate.of(2026, 12, 17)).receipts().get(0).matchedNames().contains(null));
        }
    }
}
