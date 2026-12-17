package com.hotel.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.core.page.PageResult;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.system.domain.dto.UserQuery;
import com.hotel.system.domain.dto.UserSaveDTO;
import com.hotel.system.domain.entity.SysRole;
import com.hotel.system.domain.entity.SysStation;
import com.hotel.system.domain.entity.SysUser;
import com.hotel.system.domain.entity.SysUserRole;
import com.hotel.system.domain.vo.UserVO;
import com.hotel.system.mapper.SysRoleMapper;
import com.hotel.system.mapper.SysStationMapper;
import com.hotel.system.mapper.SysUserMapper;
import com.hotel.system.mapper.SysUserRoleMapper;
import com.hotel.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.Objects;

/**
 * 用户分页、保存与启停。角色在同一事务里整表替换。
 */
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl implements SysUserService {

    private final com.hotel.framework.security.AccountRevision revision;
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysStationMapper stationMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public PageResult<UserVO> page(UserQuery query) {
        UserQuery q = query == null ? new UserQuery() : query;
        long pageNum = positive(q.getPageNum(), 1);
        long pageSize = Math.min(positive(q.getPageSize(), 20), 200);
        Page<SysUser> page = userMapper.selectPage(new Page<SysUser>(pageNum, pageSize),
                Wrappers.<SysUser>lambdaQuery()
                        .eq(q.getStatus() != null, SysUser::getStatus, q.getStatus())
                        .like(StringUtils.hasText(q.getUsername()), SysUser::getUsername, trim(q.getUsername()))
                        .like(StringUtils.hasText(q.getRealName()), SysUser::getRealName, trim(q.getRealName()))
                        .orderByDesc(SysUser::getId));
        if (page.getRecords().isEmpty()) {
            return new PageResult<>(page.getTotal(), List.of());
        }
        List<Long> userIds = page.getRecords().stream().map(SysUser::getId).toList();
        List<Long> stationIds = page.getRecords().stream().map(SysUser::getStationId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, SysStation> stations = stationIds.isEmpty() ? Map.of()
                : stationMapper.selectBatchIds(stationIds).stream()
                        .collect(Collectors.toMap(SysStation::getId, station -> station));
        Map<Long, List<Long>> rolesByUser = userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                        .in(SysUserRole::getUserId, userIds).orderByAsc(SysUserRole::getId))
                .stream().collect(Collectors.groupingBy(SysUserRole::getUserId,
                        Collectors.mapping(SysUserRole::getRoleId, Collectors.toList())));
        Map<Long, SysRole> activeRoles = roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .eq(SysRole::getStatus, 1)).stream()
                .collect(Collectors.toMap(SysRole::getId, role -> role));
        SysRole kitchen = activeRoles.values().stream()
                .filter(role -> "KITCHEN".equals(role.getRoleCode())).findFirst().orElse(null);
        Comparator<SysRole> roleOrder = Comparator.comparing(SysRole::getSortNo).thenComparing(SysRole::getId);
        List<UserVO> rows = page.getRecords().stream().map(user -> {
            List<Long> roleIds = rolesByUser.getOrDefault(user.getId(), List.of());
            List<String> roles = roleIds.stream().map(activeRoles::get).filter(Objects::nonNull)
                    .sorted(roleOrder).map(SysRole::getRoleCode).toList();
            SysStation station = user.getStationId() == null ? null : stations.get(user.getStationId());
            return toVo(user, station, roles, roleIds, kitchen);
        }).toList();
        return new PageResult<>(page.getTotal(), rows);
    }

    @Override
    public UserVO detail(Long id) {
        return toVo(requireUser(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO create(UserSaveDTO dto) {
        validate(dto, true);
        String username = dto.getUsername().trim();
        ensureUsername(username, null);
        ensureAssignment(dto);
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        user.setRealName(dto.getRealName().trim());
        user.setMobile(blankToNull(dto.getMobile()));
        user.setStationId(dto.getStationId());
        user.setStatus(dto.getStatus() == null ? 1 : dto.getStatus());
        user.setRemark(blankToNull(dto.getRemark()));
        try {
            userMapper.insert(user);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户名已存在");
        }
        if (dto.getRoleIds() != null) {
            replaceRoles(user.getId(), dto.getRoleIds());
        }
        return detail(user.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO update(UserSaveDTO dto) {
        validate(dto, false);
        if (dto.getId() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户ID不能为空");
        }
        guardTarget(dto.getId());
        String username = dto.getUsername().trim();
        if (!username.equals(requireUser(dto.getId()).getUsername())) {
            throw new BizException(400, "登录账号不可更改");
        }
        ensureAssignment(dto);
        LambdaUpdateWrapper<SysUser> uw = Wrappers.<SysUser>lambdaUpdate()
                .eq(SysUser::getId, dto.getId())
                .set(SysUser::getUsername, username)
                .set(SysUser::getRealName, dto.getRealName().trim())
                .set(SysUser::getMobile, blankToNull(dto.getMobile()))
                .set(SysUser::getStationId, dto.getStationId())
                .set(SysUser::getRemark, blankToNull(dto.getRemark()));
        if (dto.getStatus() != null) {
            uw.set(SysUser::getStatus, dto.getStatus());
        }
        touch(uw);

        try {
            userMapper.update(null, uw);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户名已存在");
        }
        if (dto.getRoleIds() != null) {
            replaceRoles(dto.getId(), dto.getRoleIds());
        }
        revision.rotate(dto.getId());
        return detail(dto.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Long id, Integer status) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户ID不能为空");
        }
        checkStatus(status, false);
        guardTarget(id);
        if (detail(id).getRoles().size() != 1 && status == 1) {
            throw new BizException(400, "请先分配一个有效角色");
        }
        LambdaUpdateWrapper<SysUser> uw = Wrappers.<SysUser>lambdaUpdate()
                .eq(SysUser::getId, id)
                .set(SysUser::getStatus, status);
        touch(uw);

        userMapper.update(null, uw);
        revision.rotate(id);
    }

    private void guardTarget(Long id) {
        if (id.equals(SecurityUtils.getUserId())) {
            throw new BizException(403, "不能修改自己的权限，请使用个人改密功能");
        }
        requireUser(id);
    }

    /** 先校验角色存在，再按用户整批替换关联。 */
    private void replaceRoles(Long userId, List<Long> roleIds) {
        List<Long> distinct = roleIds.stream().filter(Objects::nonNull).distinct().toList();
        if (!distinct.isEmpty()) {
            List<SysRole> roles = roleMapper.selectByIds(distinct);
            if (roles.size() != distinct.size() || roles.stream().anyMatch(r -> !Integer.valueOf(1).equals(r.getStatus()))) {
                throw new BizException(HttpStatus.BAD_REQUEST, "存在无效角色");
            }
        }
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        for (Long roleId : distinct) {
            SysUserRole link = new SysUserRole();
            link.setUserId(userId);
            link.setRoleId(roleId);
            userRoleMapper.insert(link);
        }
    }

    private SysUser requireUser(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户ID不能为空");
        }
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private void ensureUsername(String username, Long excludeId) {
        Long count = userMapper.selectCount(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, username)
                .ne(excludeId != null, SysUser::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户名已存在");
        }
    }

    private void ensureAssignment(UserSaveDTO dto) {
        SysRole role = roleMapper.selectById(dto.getRoleIds().get(0));
        if (role == null || !Integer.valueOf(1).equals(role.getStatus())) {
            throw new BizException(400, "角色无效");
        }
        if ("KITCHEN".equals(role.getRoleCode())) {
            SysStation station = dto.getStationId() == null ? null : stationMapper.selectById(dto.getStationId());
            if (station == null || !Integer.valueOf(1).equals(station.getStatus())) {
                throw new BizException(400, "请指定有效的厨房岗位");
            }
        } else if (dto.getStationId() != null) {
            throw new BizException(400, "仅厨房员工可绑定出品岗位");
        }
    }

    private UserVO toVo(SysUser user) {
        SysStation station = user.getStationId() == null ? null : stationMapper.selectById(user.getStationId());
        List<String> roles = userMapper.selectRoleCodesByUserId(user.getId());
        List<Long> roleIds = userRoleMapper.selectList(Wrappers.<SysUserRole>lambdaQuery()
                        .eq(SysUserRole::getUserId, user.getId()).orderByAsc(SysUserRole::getId))
                .stream().map(SysUserRole::getRoleId).toList();
        SysRole kitchen = user.getStationId() != null && List.of("APPLICANT").equals(roles)
                ? roleMapper.selectOne(Wrappers.<SysRole>lambdaQuery()
                        .eq(SysRole::getRoleCode, "KITCHEN").eq(SysRole::getStatus, 1)) : null;
        return toVo(user, station, roles, roleIds, kitchen);
    }

    private UserVO toVo(SysUser user, SysStation station, List<String> roles, List<Long> roleIds, SysRole kitchen) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setMobile(user.getMobile());
        vo.setStationId(user.getStationId());
        vo.setStatus(user.getStatus());
        vo.setRemark(user.getRemark());
        vo.setCreateTime(user.getCreateTime());
        vo.setStationName(station == null ? null : station.getStationName());
        vo.setRoles(roles == null ? List.of() : roles);
        vo.setRoleIds(roleIds);
        // 兼容早期以申领人和出品岗位表示厨房员工的账号，保存后转为独立角色。
        if (user.getStationId() != null && List.of("APPLICANT").equals(roles)) {
            vo.setRoles(kitchen == null ? List.of() : List.of("KITCHEN"));
            vo.setRoleIds(kitchen == null ? List.of() : List.of(kitchen.getId()));
        }
        return vo;
    }

    private static void validate(UserSaveDTO dto, boolean creating) {
        if (dto == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参数不能为空");
        }
        if (!StringUtils.hasText(dto.getUsername())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "用户名不能为空");
        }
        if (!StringUtils.hasText(dto.getRealName())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "姓名不能为空");
        }
        if (creating && !StringUtils.hasText(dto.getPassword())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "密码不能为空");
        }
        if (dto.getRoleIds() == null || dto.getRoleIds().size() != 1 || dto.getRoleIds().get(0) == null) {
            throw new BizException(400, "请选择一个角色");
        }
        if (!creating && StringUtils.hasText(dto.getPassword())) {
            throw new BizException(400, "请通过一次性重置码修改密码");
        }
        checkStatus(dto.getStatus(), true);
        max(dto.getUsername().trim(), 64, "用户名");
        max(dto.getRealName().trim(), 64, "姓名");
        if (StringUtils.hasText(dto.getMobile())) {
            max(dto.getMobile().trim(), 20, "手机号");
        }
        if (dto.getRemark() != null) {
            max(dto.getRemark().trim(), 255, "备注");
        }
        if (StringUtils.hasText(dto.getPassword())) {
            AccountService.validatePassword(dto.getPassword());
        }
    }

    private static void checkStatus(Integer status, boolean allowNull) {
        if (status == null) {
            if (allowNull) {
                return;
            }
            throw new BizException(HttpStatus.BAD_REQUEST, "状态不能为空");
        }
        if (status != 0 && status != 1) {
            throw new BizException(HttpStatus.BAD_REQUEST, "状态只能是 0 或 1");
        }
    }

    private static void touch(LambdaUpdateWrapper<SysUser> uw) {
        uw.set(SysUser::getUpdateTime, LocalDateTime.now());
        String username = SecurityUtils.getUsername();
        if (StringUtils.hasText(username)) {
            uw.set(SysUser::getUpdateBy, username);
        }
    }

    private static void max(String value, int limit, String label) {
        if (value != null && value.length() > limit) {
            throw new BizException(HttpStatus.BAD_REQUEST, label + "长度不能超过" + limit);
        }
    }

    private static long positive(Integer value, long fallback) {
        return value == null || value < 1 ? fallback : value;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String blankToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
