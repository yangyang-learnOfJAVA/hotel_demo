package com.hotel.system.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hotel.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serial;

/**
 * 系统用户，对应 sys_user。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    /** BCrypt 密文，不参与接口输出。 */
    @JsonIgnore
    @ToString.Exclude
    private String password;
    /** 列 real_name。 */
    private String realName;
    private String mobile;
    private Long stationId;
    /** 1 启用，0 停用。 */
    private Integer status;
    private String remark;
    /** 预留扩展，当前接口不读写。 */
    private String extraJson;
}
