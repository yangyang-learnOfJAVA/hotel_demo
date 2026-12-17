package com.hotel.system.domain.vo;

import lombok.Data;

/**
 * 登录结果：令牌与当前用户快照。
 */
@Data
public class LoginVO {

    private String token;
    private UserVO userInfo;
}
