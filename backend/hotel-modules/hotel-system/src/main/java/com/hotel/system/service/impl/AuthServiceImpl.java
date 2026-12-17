package com.hotel.system.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.domain.LoginUser;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.framework.security.JwtTokenProvider;
import com.hotel.system.domain.dto.LoginDTO;
import com.hotel.system.domain.entity.SysUser;
import com.hotel.system.domain.vo.LoginVO;
import com.hotel.system.domain.vo.UserVO;
import com.hotel.system.mapper.SysUserMapper;
import com.hotel.system.service.AuthService;
import com.hotel.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 账号密码登录，签发 JWT。密码校验使用 Spring PasswordEncoder。
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final com.hotel.framework.security.AccountRevision revision;
    private final SysUserMapper userMapper;
    private final SysUserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    @Override
    @org.springframework.transaction.annotation.Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public LoginVO login(LoginDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getUsername()) || !StringUtils.hasText(dto.getPassword())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "请输入用户名和密码");
        }
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, dto.getUsername().trim()));
        if (user == null || !passwordEncoder.matches(dto.getPassword(), user.getPassword())) {
            throw new BizException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw new BizException(HttpStatus.UNAUTHORIZED, user.getStatus() == 2 ? "注册申请待审核" : "账号已停用");
        }
        UserVO userInfo = userService.detail(user.getId());
        if (userInfo.getRoles().size() != 1) {
            throw new BizException(403, "请联系管理员确认账号角色");
        }
        LoginUser loginUser = new LoginUser();
        loginUser.setRevision(revision.read(user.getId()));
        loginUser.setUserId(userInfo.getId());
        loginUser.setUsername(userInfo.getUsername());
        loginUser.setRealName(userInfo.getRealName());
        loginUser.setMobile(userInfo.getMobile());
        loginUser.setStationId(userInfo.getStationId());
        loginUser.setRoles(userInfo.getRoles());
        LoginVO vo = new LoginVO();
        vo.setToken(jwtTokenProvider.createToken(loginUser));
        vo.setUserInfo(userInfo);
        return vo;
    }

    @Override
    public UserVO me() {
        UserVO userInfo = userService.detail(SecurityUtils.getUserId());
        if (!Integer.valueOf(1).equals(userInfo.getStatus())) {
            throw new BizException(HttpStatus.UNAUTHORIZED, userInfo.getStatus() == 2 ? "注册申请待审核" : "账号已停用");
        }
        return userInfo;
    }
}
