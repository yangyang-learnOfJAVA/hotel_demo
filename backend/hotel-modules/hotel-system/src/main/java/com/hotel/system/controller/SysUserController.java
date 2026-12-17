package com.hotel.system.controller;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageResult;
import com.hotel.system.domain.dto.UserQuery;
import com.hotel.system.domain.dto.UserSaveDTO;
import com.hotel.system.domain.dto.UserStatusDTO;
import com.hotel.system.domain.vo.UserVO;
import com.hotel.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户列表、新增、修改与启停。
 */
@RestController
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
public class SysUserController {
    private final com.hotel.system.service.impl.AccountService accounts;

    @PostMapping("/{id}/reset-code")
    public R<String> issueCode(@PathVariable("id") Long id) {
        return R.ok(accounts.issueCode(id));
    }


    private final SysUserService userService;

    @GetMapping
    public R<PageResult<UserVO>> page(UserQuery query) {
        return R.ok(userService.page(query));
    }

    @GetMapping("/{id}")
    public R<UserVO> detail(@PathVariable Long id) {
        return R.ok(userService.detail(id));
    }

    @PostMapping
    public R<UserVO> create(@RequestBody UserSaveDTO dto) {
        return R.ok(userService.create(dto));
    }

    @PutMapping
    public R<UserVO> update(@RequestBody UserSaveDTO dto) {
        return R.ok(userService.update(dto));
    }

    @PutMapping("/{id}/status")
    public R<Void> changeStatus(@PathVariable Long id, @RequestBody UserStatusDTO dto) {
        userService.changeStatus(id, dto == null ? null : dto.getStatus());
        return R.ok();
    }
}
