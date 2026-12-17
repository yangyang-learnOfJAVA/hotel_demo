package com.hotel.system.domain.dto;

import lombok.Data;

/**
 * 新增或修改出品岗位。修改时 id 必填。
 */
@Data
public class StationSaveDTO {

    private Long id;
    private String stationCode;
    private String stationName;
    private Integer sortNo;
    /** 1 启用，0 停用；新增缺省为 1。 */
    private Integer status;
    private String remark;
}
