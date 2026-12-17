package com.hotel.common.core.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 登录用户快照，放入 SecurityContext / JWT。
 */
@Data
public class LoginUser implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long userId;
    private String revision;
    private String username;
    private String realName;
    private String mobile;
    private Long stationId;
    /** 角色编码列表，如 ADMIN */
    private List<String> roles;
}
