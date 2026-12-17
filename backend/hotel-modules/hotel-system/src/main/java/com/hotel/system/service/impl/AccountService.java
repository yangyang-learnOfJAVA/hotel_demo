package com.hotel.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.framework.security.AccountRevision;
import com.hotel.system.controller.AuthController.PasswordChange;
import com.hotel.system.controller.AuthController.Registration;
import com.hotel.system.domain.entity.SysUser;
import com.hotel.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final SysUserMapper users;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final AccountRevision revision;
    private final SecureRandom random = new SecureRandom();

    static void validatePassword(String password) {
        if (password == null || password.strip().length() < 10
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BizException(400, "密码至少 10 位，最多 72 字节");
        }
    }

    public void register(Registration body) {
        String name = body.username() == null ? "" : body.username().strip();
        String real = body.realName() == null ? "" : body.realName().strip();
        if (!name.matches("[a-zA-Z0-9._-]{3,32}") || real.isEmpty() || real.length() > 64) {
            throw new BizException(400, "请填写姓名和有效账号（3–32 位字母、数字、点、短横线或下划线）");
        }
        validatePassword(body.password());
        SysUser user = new SysUser();
        user.setUsername(name);
        user.setRealName(real);
        user.setPassword(encoder.encode(body.password()));
        user.setStatus(2);
        try {
            users.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BizException(400, "该账号不可用，请更换账号或联系管理员");
        }
    }

    @Transactional
    public String issueCode(Long id) {
        if (id.equals(SecurityUtils.getUserId())) throw new BizException(403, "请使用个人改密");
        byte[] bytes = new byte[10];
        random.nextBytes(bytes);
        String code = HexFormat.of().formatHex(bytes);
        int count = jdbc.update("""
                UPDATE sys_user SET extra_json=JSON_SET(COALESCE(extra_json, JSON_OBJECT()),
                  '$.resetHash', ?, '$.expires', UNIX_TIMESTAMP()+900), update_by=?
                WHERE id=? AND status=1 AND deleted=0
                """, encoder.encode(code), SecurityUtils.getUsername(), id);
        if (count != 1) throw new BizException(400, "仅可为启用账号生成重置码");
        return code;
    }

    @Transactional
    public void change(PasswordChange body, boolean reset) {
        validatePassword(body.password());
        if (body.proof() == null || body.proof().isBlank() || body.proof().length() > 72) {
            throw new BizException(400, "请填写有效的验证信息");
        }
        var query = Wrappers.<SysUser>lambdaQuery().eq(SysUser::getStatus, 1);
        if (reset) query.eq(SysUser::getUsername, body.username());
        else query.eq(SysUser::getId, SecurityUtils.getUserId());
        SysUser user = users.selectOne(query.last("FOR UPDATE"));
        if (user == null) throw new BizException(400, "账号或重置码无效");
        String hash = reset ? jdbc.queryForObject("""
                SELECT IF(extra_json->>'$.expires' > UNIX_TIMESTAMP(), extra_json->>'$.resetHash', NULL)
                FROM sys_user WHERE id=?
                """, String.class, user.getId()) : user.getPassword();
        if (hash == null || !encoder.matches(body.proof(), hash)) {
            throw new BizException(400, reset ? "账号或重置码无效，或已过期" : "当前密码错误");
        }
        jdbc.update("UPDATE sys_user SET password=?, update_by=? WHERE id=?",
                encoder.encode(body.password()), user.getUsername(), user.getId());
        revision.rotate(user.getId());
    }
}
