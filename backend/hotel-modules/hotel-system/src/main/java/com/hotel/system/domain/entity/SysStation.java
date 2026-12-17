package com.hotel.system.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.hotel.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 出品岗位，对应 sys_station。供其他模块按岗位选人，本模块不写请配。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_station")
public class SysStation extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    private String stationCode;
    private String stationName;
    private Integer sortNo;
    /** 1 启用，0 停用。 */
    private Integer status;
    private String remark;
}
