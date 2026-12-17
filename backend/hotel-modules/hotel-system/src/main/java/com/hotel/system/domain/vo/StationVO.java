package com.hotel.system.domain.vo;

import lombok.Data;

/**
 * 出品岗位列表项。
 */
@Data
public class StationVO {

    private Long id;
    private String stationCode;
    private String stationName;
    private Integer sortNo;
    /** 1 启用，0 停用。 */
    private Integer status;
    private String remark;
}
