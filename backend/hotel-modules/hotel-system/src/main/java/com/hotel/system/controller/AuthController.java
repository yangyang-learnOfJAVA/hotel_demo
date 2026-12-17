package com.hotel.system.controller;

import com.hotel.common.core.domain.R;
import com.hotel.system.domain.dto.LoginDTO;
import com.hotel.system.domain.vo.LoginVO;
import com.hotel.system.domain.vo.UserVO;
import com.hotel.system.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录与当前用户。令牌在 Service 中签发。
 */
@RestController
@RequestMapping("/api/system/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.hotel.system.service.impl.AccountService accounts;

    public record Registration(String username, String realName, String password) {}
    public record PasswordChange(String username, String proof, String password) {}

    @PostMapping("/register")
    public R<Void> register(@RequestBody Registration body) {
        accounts.register(body);
        return R.ok();
    }

    @PostMapping("/password")
    public R<Void> password(@RequestBody PasswordChange body) {
        accounts.change(body, false);
        return R.ok();
    }

    @PostMapping("/reset")
    public R<Void> reset(@RequestBody PasswordChange body) {
        accounts.change(body, true);
        return R.ok();
    }

    @PostMapping("/login")
    public R<LoginVO> login(@RequestBody LoginDTO dto) {
        return R.ok(authService.login(dto));
    }

    @GetMapping("/me")
    public R<UserVO> me() {
        return R.ok(authService.me());
    }
}
