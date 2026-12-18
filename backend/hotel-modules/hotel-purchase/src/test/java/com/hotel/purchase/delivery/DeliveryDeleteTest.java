package com.hotel.purchase.delivery;

import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeliveryDeleteTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DeliveryService service = new DeliveryService(jdbc, null, null, null, null, null);

    @Test
    void compactDeleteOnlyLocksHeaderAndWritesThreeChanges() {
        when(jdbc.queryForList(endsWith("FOR UPDATE NOWAIT"), eq(String.class), eq(1L)))
                .thenReturn(List.of("DRAFT"));
        LoginUser user = new LoginUser();
        user.setUserId(2L);
        user.setRealName("采购");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
        try {
            new DeliveryNoteController(service).deleteDraftCompact(1L);
            verify(jdbc).queryForList(endsWith("FOR UPDATE NOWAIT"), eq(String.class), eq(1L));
            verify(jdbc).update(contains("DELETE m"), eq(1L));
            verify(jdbc).update(contains("UPDATE pur_delivery_line"), eq(1L));
            verify(jdbc).update(contains("status = 'DRAFT'"), eq("采购"), any(), eq(1L));
            verifyNoMoreInteractions(jdbc);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void lockedConfirmedAndMissingRowsRejectBeforeWriting() {
        when(jdbc.queryForList(endsWith("FOR UPDATE NOWAIT"), eq(String.class), eq(1L)))
                .thenThrow(new UncategorizedSQLException("lock", "select", new SQLException("busy", "HY000", 3572)))
                .thenReturn(List.of("CONFIRMED")).thenReturn(List.of());
        for (String msg : List.of("正在处理中", "已实收", "不存在")) {
            assertTrue(assertThrows(BizException.class, () -> service.deleteDraft(1L)).getMessage().contains(msg));
        }
        verify(jdbc, times(3)).queryForList(endsWith("FOR UPDATE NOWAIT"), eq(String.class), eq(1L));
        verifyNoMoreInteractions(jdbc);
    }
}
