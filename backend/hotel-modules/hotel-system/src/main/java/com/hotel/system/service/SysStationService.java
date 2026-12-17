package com.hotel.system.service;

import com.hotel.system.domain.dto.StationSaveDTO;
import com.hotel.system.domain.vo.StationVO;

import java.util.List;

/**
 * 出品岗位维护。
 */
public interface SysStationService {

    List<StationVO> list();

    StationVO create(StationSaveDTO dto);

    StationVO update(StationSaveDTO dto);

    void delete(Long id);
}
