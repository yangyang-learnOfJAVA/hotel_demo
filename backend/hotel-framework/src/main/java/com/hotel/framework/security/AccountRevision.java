package com.hotel.framework.security;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 账号变更后撤销旧会话和未使用的重置码。 */
@Component
@RequiredArgsConstructor
public class AccountRevision {
    private final JdbcTemplate jdbc;

    public String read(Long id) {
        return jdbc.queryForObject("""
                SELECT COALESCE(extra_json->>'$.revision', 'initial') FROM sys_user
                WHERE id=? AND deleted=0 AND status=1
                """, String.class, id);
    }

    public void rotate(Long id) {
        jdbc.update("""
                UPDATE sys_user SET extra_json=JSON_SET(
                  JSON_REMOVE(COALESCE(extra_json, JSON_OBJECT()), '$.resetHash', '$.expires'),
                  '$.revision', UUID()) WHERE id=?
                """, id);
    }
}
