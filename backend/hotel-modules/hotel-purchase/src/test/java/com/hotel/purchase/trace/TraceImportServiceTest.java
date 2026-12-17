package com.hotel.purchase.trace;

import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TraceImportServiceTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    static void login(String role) {
        var user = new LoginUser(); user.setRoles(List.of(role)); user.setUserId(1L); user.setUsername("trace-test");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null));
    }

    static TraceImportRow row(String type, String quantity) {
        var row = new TraceImportRow(); row.setType(type); row.setOccurredAt("2026-01-01 00:00:00");
        row.setItemName("三文鱼"); row.setDepartment("热厨"); row.setQuantity(quantity); row.setUnit("斤");
        row.setActor("测试经办人"); row.setSourceNo("TEST-SOURCE-001"); row.setSourceLine("1");
        return row;
    }

    private TraceImportModels.CheckedRow check(TraceImportRow row) {
        return TraceImportService.checkRow(row, 2, Set.of("三文鱼"), Set.of("热厨"), Set.of("三文鱼\u0000斤"));
    }

    @Test void zeroIsValidOpeningButNotActualUsage() {
        assertTrue(check(row("期初", "0")).errors().isEmpty());
        assertFalse(check(row("使用", "0")).errors().isEmpty());
        assertFalse(check(row("使用", "-1")).errors().isEmpty());
        assertFalse(check(row("使用", "1.2345")).errors().isEmpty());
        assertFalse(check(row("使用", "1000000000000000")).errors().isEmpty());
        assertFalse(check(row("使用", "1e2147483647")).errors().isEmpty());
    }

    @Test void exactMaterialDepartmentUnitAndBusinessTimeAreValidated() {
        var row = row("使用", "1"); row.setItemName("三纹鱼"); row.setDepartment("全店"); row.setUnit("随便"); row.setOccurredAt("2026-02-30 12:00:00");
        assertEquals(4, check(row).errors().size());
        row = row("期初", "1"); row.setDepartment("全店"); assertTrue(check(row).errors().isEmpty());
        row.setOccurredAt("2026-01-01 01:00:00"); assertFalse(check(row).errors().isEmpty());
        row.setOccurredAt("2999-01-01 00:00:00"); assertFalse(check(row).errors().isEmpty());
    }

    @Test void sourceKeysPreventCrossFileDuplicatesAndSeparateEventTypes() {
        var a = row("使用", "1"); var b = row("使用", "2");
        assertEquals(TraceImportService.sourceKey(check(a)), TraceImportService.sourceKey(check(b)));
        b.setSourceLine("001");
        assertEquals(TraceImportService.sourceKey(check(a)), TraceImportService.sourceKey(check(b)));
        b.setType("期初"); assertNotEquals(TraceImportService.sourceKey(check(a)), TraceImportService.sourceKey(check(b)));
        assertNull(TraceImportService.openingKey(check(a)));
        var c = row("期初", "7"); c.setSourceNo("DIFFERENT-DOCUMENT");
        assertEquals(TraceImportService.openingKey(check(b)), TraceImportService.openingKey(check(c)));
    }

    @Test void importAndBatchManagementRequireAdminBeforeReadingFileOrDatabase() {
        var jdbc = mock(JdbcTemplate.class); var publisher = mock(ApplicationEventPublisher.class);
        var service = new TraceImportService(jdbc, publisher);
        var invalid = new MockMultipartFile("file", "bad.xlsx", "", new byte[]{1});
        for (String role : List.of("BUYER", "KITCHEN", "WAREHOUSE", "APPLICANT")) {
            login(role);
            assertEquals(403, assertThrows(BizException.class, () -> service.preview(invalid)).getCode());
            assertEquals(403, assertThrows(BizException.class, () -> service.confirm(invalid, "hash", true)).getCode());
            assertEquals(403, assertThrows(BizException.class, service::batches).getCode());
            assertEquals(403, assertThrows(BizException.class, () -> service.voidBatch("id", "reason")).getCode());
        }
        login("ADMIN"); assertThrows(BizException.class, () -> service.preview(new MockMultipartFile("file", "bad.csv", "", new byte[]{1})));
        verifyNoInteractions(jdbc, publisher);
    }
}
