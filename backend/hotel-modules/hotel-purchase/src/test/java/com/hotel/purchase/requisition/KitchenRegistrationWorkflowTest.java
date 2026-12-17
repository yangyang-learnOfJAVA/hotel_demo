package com.hotel.purchase.requisition;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.purchase.delivery.DeliveryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "HOTEL_TRACE_DB_VERIFY", matches = "1")
class KitchenRegistrationWorkflowTest {
    @Test
    void usageIsScopedAndReductionMovesThroughBothEmergencyNodes() throws Exception {
        var properties = new Properties();
        try (var reader = Files.newBufferedReader(Path.of("../../../.env"))) {
            properties.load(reader);
        }
        try (var connection = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:3307/hotel_mgmt?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                "hotel", properties.getProperty("MYSQL_PASSWORD"))) {
            var ds = new SingleConnectionDataSource(connection, true);
            var jdbc = new JdbcTemplate(ds);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
            var ddl = Files.readString(Path.of("../../../sql/hotel_mgmt.sql"));
            for (var table : List.of("sys_station","sys_user","sys_user_role","sys_role","pur_catalog_item",
                    "pur_req_entry","pur_food_loss","pur_precious_name","pur_kitchen_clock","pur_collection_config",
                    "pur_emergency_flow","pur_emergency_step","pur_emergency_cc")) {
                int start = ddl.indexOf("CREATE TABLE " + table + " (");
                jdbc.execute(ddl.substring(start, ddl.indexOf(';', start)).replaceFirst("CREATE TABLE", "CREATE TEMPORARY TABLE"));
            }
            jdbc.execute("ALTER TABLE pur_food_loss ADD record_type VARCHAR(12) DEFAULT 'LOSS', ADD demo TINYINT DEFAULT 0");
            jdbc.update("INSERT INTO sys_station (id,station_code,station_name) VALUES (1,'COLD','冷菜'),(2,'HOT','热厨')");
            jdbc.update("INSERT INTO pur_precious_name (item_name) VALUES ('三文鱼')");
            jdbc.update("""
                    INSERT INTO pur_req_entry
                    (id,biz_date,station_name,category_name,item_name,quantity,unit,person_name,account_id,status,submitted_at,history_json)
                    VALUES ('base','2026-12-16','冷菜','蔬菜','白菜',6,'斤','员工',1,'approved','2026-12-15 10:00:00','[]')
                    """);
            var json = new ObjectMapper();
            var kitchen = new KitchenRequisitionService(event -> {}, jdbc, json);
            var emergency = new EmergencyApprovalService(jdbc, json, event -> {});
            var delivery = new DeliveryService(jdbc, json, null, null, null, event -> {});
            String date = "2026-12-16";
            try {
                login("KITCHEN", 1L);
                var usage = new LossRequest();
                usage.setRecordType("USAGE");
                usage.setItemName("三文鱼");
                usage.setUnit("公斤");
                usage.setQuantity(new BigDecimal("0.5"));
                usage.setReason("备餐");
                var registration = tx.execute(s -> kitchen.loss(usage));
                assertEquals("USAGE", registration.getLosses().get(0).getRecordType());
                assertEquals("冷菜", registration.getLosses().get(0).getDepartment());

                var tooMuch = submit(date, "-7");
                assertThrows(BizException.class, () -> tx.execute(s -> kitchen.submit(tooMuch)));
                var board = tx.execute(s -> kitchen.submit(submit(date, "-2")));
                assertEquals(1, board.getUrgentPendingByDate().get(date));
                assertThrows(BizException.class, () -> tx.execute(s -> kitchen.submit(submit(date, "-5"))));
                var adjustment = board.getRequisitions().stream().filter(row -> row.getQuantity().signum() < 0).findFirst().orElseThrow();
                var action = new EmergencyActionRequest();
                action.setFlowId(adjustment.getEmergencyFlowId());

                login("KITCHEN", 2L);
                assertTrue(kitchen.board().getLosses().isEmpty());
                assertTrue(kitchen.board().getUrgentPendingByDate().isEmpty());
                login("BUYER", null);
                assertTrue(kitchen.board().getUrgentPendingByDate().isEmpty());
                assertThrows(BizException.class, () -> tx.execute(s -> kitchen.loss(usage)));

                login("ADMIN", null);
                assertEquals(1, kitchen.board().getUrgentPendingByDate().get(date));
                tx.execute(s -> emergency.approve(action));
                login("BUYER", null);
                assertEquals(1, kitchen.board().getUrgentPendingByDate().get(date));
                assertEquals(1, kitchen.board().getRequisitions().size());
                tx.execute(s -> emergency.approve(action));
                assertTrue(kitchen.board().getUrgentPendingByDate().isEmpty());
                assertEquals(2, kitchen.board().getRequisitions().size());
                var net = delivery.candidates("白菜", date);
                assertEquals(1, net.size());
                assertEquals(0, new BigDecimal("4").compareTo(json.valueToTree(net).get(0).get("quantity").decimalValue()));
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }

    private static SubmitRequest submit(String date, String quantity) {
        var row = new LineRequest();
        row.setCategory("蔬菜");
        row.setItemName("白菜");
        row.setQuantity(new BigDecimal(quantity));
        row.setUnit("斤");
        var request = new SubmitRequest();
        request.setDate(date);
        request.setEmergencyReason("用量调整");
        request.setItems(List.of(row));
        return request;
    }

    private static void login(String role, Long station) {
        var user = new LoginUser();
        user.setUserId(station == null ? ("ADMIN".equals(role) ? 10L : 11L) : station);
        user.setStationId(station);
        user.setUsername("workflow-test");
        user.setRoles(List.of(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
    }
}
