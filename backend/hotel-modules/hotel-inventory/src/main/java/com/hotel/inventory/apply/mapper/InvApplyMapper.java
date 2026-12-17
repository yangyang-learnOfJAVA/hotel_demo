package com.hotel.inventory.apply.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.inventory.apply.domain.InvApply;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 申领单头 inv_apply。 */
public interface InvApplyMapper extends BaseMapper<InvApply> {

    @Select("SELECT * FROM inv_apply WHERE id=#{id} AND deleted=0 FOR UPDATE")
    InvApply selectForUpdate(@Param("id") Long id);
}
