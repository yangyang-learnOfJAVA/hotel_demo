package com.hotel.system.controller;

import com.hotel.common.core.domain.R;
import com.hotel.system.domain.vo.RoleVO;
import com.hotel.system.service.SysRoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 全部角色，不做角色增删。
 */
@RestController
@RequestMapping("/api/system/roles")
@RequiredArgsConstructor
public class SysRoleController {

    private final SysRoleService roleService;

    @GetMapping
    public R<List<RoleVO>> list() {
        return R.ok(roleService.list());
    }
}
