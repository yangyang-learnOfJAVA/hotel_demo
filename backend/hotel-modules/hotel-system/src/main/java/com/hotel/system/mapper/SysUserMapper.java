package com.hotel.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.system.domain.entity.SysUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户表。角色编码查询走注解 SQL，避免为这一条关联再写 XML。
 */
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("SELECT r.role_code FROM sys_role r JOIN sys_user_role ur ON r.id=ur.role_id "
            + "WHERE ur.user_id=#{userId} AND r.status=1 AND r.deleted=0 ORDER BY r.sort_no, r.id")
    List<String> selectRoleCodesByUserId(@Param("userId") Long userId);
}
