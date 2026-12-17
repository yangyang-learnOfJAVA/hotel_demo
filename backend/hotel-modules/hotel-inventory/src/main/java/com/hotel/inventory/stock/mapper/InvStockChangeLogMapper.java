package com.hotel.inventory.stock.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.inventory.stock.domain.InvStockChangeLog;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface InvStockChangeLogMapper extends BaseMapper<InvStockChangeLog> {

    @Select("SELECT * FROM inv_stock_change_log WHERE id = #{id} FOR UPDATE")
    InvStockChangeLog selectForUpdate(@Param("id") Long id);
}
