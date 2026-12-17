package com.hotel.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.system.domain.entity.SysUserRole;

/**
 * 用户角色关联。无逻辑删除字段，delete 为物理删除，便于重新分配。
 */
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {
}
