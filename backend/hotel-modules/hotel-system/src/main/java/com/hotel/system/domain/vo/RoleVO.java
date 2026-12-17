package com.hotel.system.domain.vo;

import lombok.Data;

/**
 * 角色列表项。
 */
@Data
public class RoleVO {

    private Long id;
    private String roleCode;
    private String roleName;
    private Integer sortNo;
    /** 1 启用，0 停用。 */
    private Integer status;
    private String remark;
}
