package com.hotel.purchase.allocation;

import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.purchase.cost.DailyCostService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "HOTEL_TRACE_DB_VERIFY", matches = "1")
class AllocationCostDatabaseTest {
    @Test
    void confirmedReceiptCanBeSplitEditedClearedAndExported() throws Exception {
        var props = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("../../../.env"))) {
            props.load(reader);
        }
        try (var connection = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:3307/hotel_mgmt?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                "hotel", props.getProperty("MYSQL_PASSWORD"))) {
            var ds = new SingleConnectionDataSource(connection, true);
            var jdbc = new JdbcTemplate(ds);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
            var ddl = Files.readString(Path.of("../../../sql/hotel_mgmt.sql"));
            for (var table : List.of("pur_delivery", "pur_delivery_line", "pur_kitchen_alloc", "sys_station")) {
                int start = ddl.indexOf("CREATE TABLE " + table + " (");
                jdbc.execute(ddl.substring(start, ddl.indexOf(';', start)).replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            jdbc.update("""
                    INSERT INTO pur_delivery (id,delivery_no,delivery_date,supplier_name,status)
                    VALUES (1,'CONFIRMED-1','2026-12-17','供应商','CONFIRMED'),
                           (2,'DRAFT-1','2026-12-17','供应商','DRAFT'),
                           (3,'OTHER-DATE','2026-12-16','供应商','CONFIRMED')
                    """);
            jdbc.update("""
                    INSERT INTO pur_delivery_line (id,delivery_id,line_no,product_name,unit,qty,unit_price,amount)
                    VALUES (11,1,1,'胡萝卜','公斤',8,10,79.95),(21,2,1,'白菜','斤',50,10,500),
                           (31,3,1,'胡萝卜','公斤',20,10,200)
                    """);
            jdbc.update("""
                    INSERT INTO sys_station (id,station_code,station_name,status)
                    VALUES (1,'HOT','热厨',1),(2,'STAFF','员工餐',1),(3,'OFF','停用岗位',0)
                    """);
            var day = LocalDate.of(2026, 12, 17);
            var service = new KitchenAllocationService(jdbc);
            var costs = new DailyCostService(service);
            try {
                login("KITCHEN");
                assertEquals(403, assertThrows(BizException.class, () -> service.board(day)).getCode());
                assertEquals(403, assertThrows(BizException.class,
                        () -> service.save(day, 11, save("", split(1, "1")))).getCode());

                login("BUYER");
                assertEquals(1, service.board(day).draftCount());
                assertEquals(1, service.board(day).lines().size());
                assertEquals(2, service.board(day).stations().size());
                assertThrows(BizException.class, () -> tx.executeWithoutResult(s -> service.save(day, 21, save("", split(1, "1")))));
                assertThrows(BizException.class, () -> tx.executeWithoutResult(s -> service.save(day, 31, save("", split(1, "1")))));
                assertThrows(BizException.class, () -> tx.executeWithoutResult(s -> service.save(day, 11, save("", split(3, "1")))));
                assertThrows(BizException.class, () -> tx.executeWithoutResult(s -> service.save(day, 11, save("", split(1, "6"), split(2, "3")))));
                tx.executeWithoutResult(s -> service.save(day, 11, save("", split(1, "4"), split(2, "2.5"))));
                var report = costs.report(day);
                assertEquals(new BigDecimal("79.95"), report.storeTotal());
                assertEquals(new BigDecimal("65.00"), report.assignedTotal());
                assertEquals(new BigDecimal("14.95"), report.difference());
                assertEquals(2, report.kitchens().size());
                assertEquals(0, new BigDecimal("1.5").compareTo(report.lines().get(0).quantity().subtract(report.lines().get(0).allocatedQuantity())));
                assertThrows(BizException.class, () -> tx.executeWithoutResult(s -> service.save(day, 11, save("", split(1, "1")))));

                var output = new ByteArrayOutputStream();
                costs.export(report, output);
                try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
                    assertEquals(3, workbook.getNumberOfSheets());
                    assertEquals("到货对账", workbook.getSheetName(1));
                    assertEquals(79.95, workbook.getSheetAt(1).getRow(1).getCell(8).getNumericCellValue());
                    assertEquals(40, workbook.getSheetAt(2).getRow(1).getCell(8).getNumericCellValue());
                }

                login("ADMIN");
                tx.executeWithoutResult(s -> service.save(day, 11, save(report.lines().get(0).version())));
                assertEquals(0, costs.report(day).assignedTotal().signum());
                assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM pur_kitchen_alloc WHERE deleted=1", Integer.class));
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }

    private static KitchenAllocationService.Input split(long station, String quantity) {
        return new KitchenAllocationService.Input(station, new BigDecimal(quantity), "核对");
    }

    private static KitchenAllocationService.SaveRequest save(String version, KitchenAllocationService.Input... rows) {
        return new KitchenAllocationService.SaveRequest(version, List.of(rows));
    }

    private static void login(String role) {
        var user = new LoginUser();
        user.setRoles(List.of(role));
        user.setUsername("allocation-test");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
    }
}
