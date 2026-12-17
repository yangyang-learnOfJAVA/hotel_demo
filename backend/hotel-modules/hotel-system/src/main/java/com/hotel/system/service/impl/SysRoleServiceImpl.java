package com.hotel.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hotel.system.domain.entity.SysRole;
import com.hotel.system.domain.vo.RoleVO;
import com.hotel.system.mapper.SysRoleMapper;
import com.hotel.system.service.SysRoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 返回全部未删除角色，供分配与菜单使用。
 */
@Service
@RequiredArgsConstructor
public class SysRoleServiceImpl implements SysRoleService {

    private final SysRoleMapper roleMapper;

    @Override
    public List<RoleVO> list() {
        return roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .orderByAsc(SysRole::getSortNo)
                        .orderByAsc(SysRole::getId))
                .stream().map(this::toVo).toList();
    }

    private RoleVO toVo(SysRole role) {
        RoleVO vo = new RoleVO();
        vo.setId(role.getId());
        vo.setRoleCode(role.getRoleCode());
        vo.setRoleName(role.getRoleName());
        vo.setSortNo(role.getSortNo());
        vo.setStatus(role.getStatus());
        vo.setRemark("APPLICANT".equals(role.getRoleCode()) ? "用品申领与本人记录" : role.getRemark());
        return vo;
    }
}
