package com.hotel.purchase.trace;

import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.purchase.delivery.DeliveryTraceSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PreciousTraceServiceTest {
    private final DeliveryTraceSource source = mock(DeliveryTraceSource.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PreciousTraceService service = new PreciousTraceService(source, jdbc);

    @AfterEach
    void clearUser() { SecurityContextHolder.clearContext(); }

    private void login(String role) {
        LoginUser user = new LoginUser();
        user.setUserId(1L);
        user.setRoles(List.of(role));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
    }

    private DeliveryTraceSource.Receipt receipt(String name, List<String> matched) {
        return new DeliveryTraceSource.Receipt(12, 25, 1, "TEST-001", "2026-12-17", "测试供应商", name,
                new BigDecimal("8"), "公斤", new BigDecimal("50"), new BigDecimal("400"),
                "测试采购", "2026-12-18 09:00:00", "测试识别提示", matched);
    }

    @Test
    void sharedLineIsCountedOnceInOriginalDeliveryUnit() {
        var event = PreciousTraceService.mapReceipt(receipt("三文鱼SJP", List.of("三文鱼", "三文鱼")), Set.of("三文鱼"));
        assertNotNull(event);
        assertEquals("三文鱼", event.itemName());
        assertEquals(new BigDecimal("8"), event.quantity());
        assertEquals("公斤", event.unit());
        assertEquals(new BigDecimal("400"), event.amount());
        assertEquals("delivery-line:25", event.eventId());
        assertFalse(event.mappingRequired());
        assertEquals("2026-12-17", event.date(), "Filter by physical delivery date, not confirmation or requisition date");
    }

    @Test
    void extraDeliveryUsesExactPreciousNameWithoutGuessing() {
        assertNotNull(PreciousTraceService.mapReceipt(receipt("三文鱼", List.of()), Set.of("三文鱼")));
        assertNull(PreciousTraceService.mapReceipt(receipt("三纹鱼", List.of()), Set.of("三文鱼")));
        assertNull(PreciousTraceService.mapReceipt(receipt("普通西瓜", List.of()), Set.of("麒麟西瓜")));
    }

    @Test
    void ambiguousOrBrokenMappingsStayVisibleAndUnresolved() {
        var mixed = PreciousTraceService.mapReceipt(receipt("鱼", List.of("三文鱼", "鲈鱼")), Set.of("三文鱼"));
        assertNotNull(mixed);
        assertTrue(mixed.mappingRequired());
        assertEquals("鱼", mixed.itemName());
        var broken = PreciousTraceService.mapReceipt(receipt("鱼", Arrays.asList("三文鱼", null)), Set.of("三文鱼"));
        assertNotNull(broken);
        assertTrue(broken.mappingRequired());
        var conflict = PreciousTraceService.mapReceipt(receipt("三文鱼", List.of("鲈鱼")), Set.of("三文鱼"));
        assertTrue(conflict.mappingRequired());
    }

    @Test
    void buyerGetsReceiptsButNoLossDetailsOrBalance() {
        login("BUYER");
        when(jdbc.query(contains("pur_precious_name"), org.mockito.ArgumentMatchers.<RowMapper<String>>any())).thenReturn(List.of("三文鱼"));
        var row = receipt("三文鱼", List.of());
        when(source.read(LocalDate.of(2026, 12, 17))).thenReturn(new DeliveryTraceSource.Snapshot(List.of(row, row), 2));
        var board = service.board("2026-12-17");
        assertEquals(1, board.receipts().size());
        assertEquals(1, board.confirmedLineCount());
        assertEquals(2, board.draftCount());
        assertEquals("CONNECTED", board.receiptStatus());
        assertEquals("MANUAL_IMPORT", board.usageStatus());
        assertFalse(board.balanceAvailable());
        assertFalse(board.lossDetailsVisible());
        assertTrue(board.losses().isEmpty());
        verify(jdbc, never()).query(contains("pur_food_loss"), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
                eq("LOSS"), any(), any());
    }

    @Test
    void adminSeesDatedLossesEvenIfPreciousMarkWasRemoved() {
        login("ADMIN");
        when(jdbc.query(contains("pur_precious_name"), org.mockito.ArgumentMatchers.<RowMapper<String>>any())).thenReturn(List.of());
        when(source.read(any())).thenReturn(new DeliveryTraceSource.Snapshot(List.of(), 0));
        var loss = new PreciousTraceBoard.LossEvent("loss:one", "原贵重食材", "热厨", "员工", BigDecimal.ONE, "斤", "受损", "2026-12-17 09:00:00", false);
        when(jdbc.query(contains("pur_food_loss"), org.mockito.ArgumentMatchers.<RowMapper<PreciousTraceBoard.LossEvent>>any(), eq("LOSS"), any(), any()))
                .thenReturn(List.of(loss));
        var board = service.board("2026-12-17");
        assertTrue(board.lossDetailsVisible());
        assertEquals(List.of(loss), board.losses());
        assertFalse(board.balanceAvailable());
        verify(jdbc).query(contains("pur_food_loss"), org.mockito.ArgumentMatchers.<RowMapper<PreciousTraceBoard.LossEvent>>any(),
                eq("LOSS"), eq(LocalDate.of(2026, 12, 17).atStartOfDay()), eq(LocalDate.of(2026, 12, 18).atStartOfDay()));
    }

    @Test
    void knownOrdinaryExtraArrivalsDoNotBlockPreciousBalances() {
        assertFalse(PreciousTraceService.unclassified(receipt("上海青", List.of()), Set.of("上海青")));
        assertFalse(PreciousTraceService.unclassified(receipt("西兰花", List.of()), Set.of("西兰花")));
        assertTrue(PreciousTraceService.unclassified(receipt("未知食材", List.of()), Set.of("上海青")));
        assertTrue(PreciousTraceService.unclassified(receipt("上海青", Arrays.asList((String) null)), Set.of("上海青")));
    }

    @Test
    void unknownConfirmedNamesAreReportedAsMissingCoverage() {
        login("BUYER");
        when(jdbc.query(contains("pur_precious_name"), org.mockito.ArgumentMatchers.<RowMapper<String>>any())).thenReturn(List.of("三文鱼"));
        when(source.read(any())).thenReturn(new DeliveryTraceSource.Snapshot(List.of(receipt("未知食材", List.of())), 0));
        var board = service.board("2026-12-17");
        assertEquals(1, board.unclassifiedLineCount());
        assertTrue(board.receipts().isEmpty());
    }

    @Test
    void nonManagersCannotReadTraceData() {
        for (String role : List.of("KITCHEN", "APPLICANT", "WAREHOUSE")) {
            login(role);
            assertEquals(403, assertThrows(BizException.class, () -> service.board("2026-12-17")).getCode());
        }
        verifyNoInteractions(source, jdbc);
    }

    @Test
    void invalidDateAndUnauthenticatedUserAreRejected() {
        login("ADMIN");
        for (String date : List.of("2026-02-30", "2026-12-17' OR 1=1", "2026-1-2")) {
            assertThrows(BizException.class, () -> service.board(date));
        }
        SecurityContextHolder.clearContext();
        assertEquals(401, assertThrows(BizException.class, () -> service.board("2026-12-17")).getCode());
        verifyNoInteractions(source, jdbc);
    }
}
