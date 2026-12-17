package com.hotel.system.controller;

import com.hotel.common.core.domain.R;
import com.hotel.system.domain.dto.StationSaveDTO;
import com.hotel.system.domain.vo.StationVO;
import com.hotel.system.service.SysStationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 出品岗位。只维护岗位主数据，不写请配单。
 */
@RestController
@RequestMapping("/api/system/stations")
@RequiredArgsConstructor
public class SysStationController {

    private final SysStationService stationService;

    @GetMapping
    public R<List<StationVO>> list() {
        return R.ok(stationService.list());
    }

    @PostMapping
    public R<StationVO> create(@RequestBody StationSaveDTO dto) {
        return R.ok(stationService.create(dto));
    }

    @PutMapping
    public R<StationVO> update(@RequestBody StationSaveDTO dto) {
        return R.ok(stationService.update(dto));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        stationService.delete(id);
        return R.ok();
    }
}
