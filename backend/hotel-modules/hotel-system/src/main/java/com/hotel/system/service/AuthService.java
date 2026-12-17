package com.hotel.system.service;

import com.hotel.system.domain.dto.LoginDTO;
import com.hotel.system.domain.vo.LoginVO;
import com.hotel.system.domain.vo.UserVO;

/**
 * 登录与当前用户。
 */
public interface AuthService {

    LoginVO login(LoginDTO dto);

    UserVO me();
}
