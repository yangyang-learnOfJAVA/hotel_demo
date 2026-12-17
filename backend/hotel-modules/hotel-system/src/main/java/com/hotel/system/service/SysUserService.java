package com.hotel.system.service;

import com.hotel.common.core.page.PageResult;
import com.hotel.system.domain.dto.UserQuery;
import com.hotel.system.domain.dto.UserSaveDTO;
import com.hotel.system.domain.vo.UserVO;

/**
 * 系统用户维护。
 */
public interface SysUserService {

    PageResult<UserVO> page(UserQuery query);

    UserVO detail(Long id);

    UserVO create(UserSaveDTO dto);

    UserVO update(UserSaveDTO dto);

    void changeStatus(Long id, Integer status);
}
