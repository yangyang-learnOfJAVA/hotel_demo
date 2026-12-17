package com.hotel.inventory.stock.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.inventory.stock.domain.InvItem;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 用品台账。行锁给入库和申领用，避免并发把库存扣成负数。
 */
public interface InvItemMapper extends BaseMapper<InvItem> {

    @Select("SELECT id, md_item_id, item_name, kind, kind_name, spec, unit, quantity, safety_qty, precious_flag, "
            + "alert_mobile, last_alert_time, status, remark, create_time, update_time, create_by, update_by, deleted "
            + "FROM inv_item WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    InvItem selectForUpdate(@Param("id") Long id);

    /** 库存已回到安全值的用品，清掉 24 小时冷却。 */
    @Update("UPDATE inv_item SET last_alert_time = NULL, update_time = NOW() "
            + "WHERE deleted = 0 AND last_alert_time IS NOT NULL AND quantity >= safety_qty")
    int clearRecoveredAlert();
}
