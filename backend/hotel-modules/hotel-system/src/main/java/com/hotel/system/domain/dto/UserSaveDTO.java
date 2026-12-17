package com.hotel.system.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 新增或修改用户。新增时 id 忽略、密码必填；修改时 id 必填，密码留空表示不改。
 */
@Data
public class UserSaveDTO {

    private Long id;
    private String username;
    private String password;
    private String realName;
    private String mobile;
    private Long stationId;
    /** 1 启用，0 停用；新增缺省为 1。 */
    private Integer status;
    private String remark;
    /**
     * 要绑定的角色。修改时传 null 表示不调整；传空列表表示清空。
     */
    private List<Long> roleIds;
}
