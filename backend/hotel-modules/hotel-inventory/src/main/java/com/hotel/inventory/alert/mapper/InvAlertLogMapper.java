package com.hotel.inventory.alert.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hotel.inventory.alert.domain.InvAlertLog;

/** 低库存短信日志。表无 deleted，不要加逻辑删除条件。 */
public interface InvAlertLogMapper extends BaseMapper<InvAlertLog> {
}
