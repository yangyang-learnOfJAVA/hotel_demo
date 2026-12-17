package com.hotel.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hotel.common.constant.HttpStatus;
import com.hotel.common.exception.BizException;
import com.hotel.common.utils.SecurityUtils;
import com.hotel.system.domain.dto.StationSaveDTO;
import com.hotel.system.domain.entity.SysStation;
import com.hotel.system.domain.entity.SysUser;
import com.hotel.system.domain.vo.StationVO;
import com.hotel.system.mapper.SysStationMapper;
import com.hotel.system.mapper.SysUserMapper;
import com.hotel.system.service.SysStationService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 出品岗位增删改查。仍被用户引用时不允许删除。
 */
@Service
@RequiredArgsConstructor
public class SysStationServiceImpl implements SysStationService {

    private final SysStationMapper stationMapper;
    private final SysUserMapper userMapper;

    @Override
    public List<StationVO> list() {
        return stationMapper.selectList(Wrappers.<SysStation>lambdaQuery()
                        .orderByAsc(SysStation::getSortNo)
                        .orderByAsc(SysStation::getId))
                .stream().map(this::toVo).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StationVO create(StationSaveDTO dto) {
        validate(dto, true);
        String code = dto.getStationCode().trim();
        ensureCode(code, null);
        SysStation station = new SysStation();
        station.setStationCode(code);
        station.setStationName(dto.getStationName().trim());
        station.setSortNo(dto.getSortNo() == null ? 0 : dto.getSortNo());
        station.setStatus(dto.getStatus() == null ? 1 : dto.getStatus());
        station.setRemark(blankToNull(dto.getRemark()));
        try {
            stationMapper.insert(station);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位编码已存在");
        }
        return toVo(require(station.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public StationVO update(StationSaveDTO dto) {
        validate(dto, false);
        if (dto.getId() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位ID不能为空");
        }
        require(dto.getId());
        String code = dto.getStationCode().trim();
        ensureCode(code, dto.getId());
        LambdaUpdateWrapper<SysStation> uw = Wrappers.<SysStation>lambdaUpdate()
                .eq(SysStation::getId, dto.getId())
                .set(SysStation::getStationCode, code)
                .set(SysStation::getStationName, dto.getStationName().trim())
                .set(SysStation::getRemark, blankToNull(dto.getRemark()));
        if (dto.getSortNo() != null) {
            uw.set(SysStation::getSortNo, dto.getSortNo());
        }
        if (dto.getStatus() != null) {
            uw.set(SysStation::getStatus, dto.getStatus());
        }
        uw.set(SysStation::getUpdateTime, LocalDateTime.now());
        String operator = SecurityUtils.getUsername();
        if (StringUtils.hasText(operator)) {
            uw.set(SysStation::getUpdateBy, operator);
        }
        try {
            stationMapper.update(null, uw);
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位编码已存在");
        }
        return toVo(require(dto.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        require(id);
        Long used = userMapper.selectCount(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getStationId, id));
        if (used != null && used > 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位下仍有用户，无法删除");
        }
        // deleteById 在 3.5.9 有多个重载，用条件删除走逻辑删除
        stationMapper.delete(Wrappers.<SysStation>lambdaQuery().eq(SysStation::getId, id));
    }

    private SysStation require(Long id) {
        if (id == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位ID不能为空");
        }
        SysStation station = stationMapper.selectById(id);
        if (station == null) {
            throw new BizException(HttpStatus.NOT_FOUND, "岗位不存在");
        }
        return station;
    }

    private void ensureCode(String code, Long excludeId) {
        Long count = stationMapper.selectCount(Wrappers.<SysStation>lambdaQuery()
                .eq(SysStation::getStationCode, code)
                .ne(excludeId != null, SysStation::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位编码已存在");
        }
    }

    private static void validate(StationSaveDTO dto, boolean creating) {
        if (dto == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "参数不能为空");
        }
        if (!creating && dto.getId() == null) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位ID不能为空");
        }
        if (!StringUtils.hasText(dto.getStationCode())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位编码不能为空");
        }
        if (!StringUtils.hasText(dto.getStationName())) {
            throw new BizException(HttpStatus.BAD_REQUEST, "岗位名称不能为空");
        }
        if (dto.getStatus() != null && dto.getStatus() != 0 && dto.getStatus() != 1) {
            throw new BizException(HttpStatus.BAD_REQUEST, "状态只能是 0 或 1");
        }
        max(dto.getStationCode().trim(), 32, "岗位编码");
        max(dto.getStationName().trim(), 64, "岗位名称");
        if (dto.getRemark() != null) {
            max(dto.getRemark().trim(), 255, "备注");
        }
    }

    private StationVO toVo(SysStation station) {
        StationVO vo = new StationVO();
        vo.setId(station.getId());
        vo.setStationCode(station.getStationCode());
        vo.setStationName(station.getStationName());
        vo.setSortNo(station.getSortNo());
        vo.setStatus(station.getStatus());
        vo.setRemark(station.getRemark());
        return vo;
    }

    private static void max(String value, int limit, String label) {
        if (value != null && value.length() > limit) {
            throw new BizException(HttpStatus.BAD_REQUEST, label + "长度不能超过" + limit);
        }
    }

    private static String blankToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }
}
