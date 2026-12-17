package com.hotel.system.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户对外信息，不含密码。
 */
@Data
public class UserVO {

    private Long id;
    private String username;
    private String realName;
    private String mobile;
    private Long stationId;
    private String stationName;
    /** 1 启用，0 停用。 */
    private Integer status;
    private String remark;
    private List<Long> roleIds;
    /** 角色编码，如 ADMIN。 */
    private List<String> roles;
    private LocalDateTime createTime;
}
