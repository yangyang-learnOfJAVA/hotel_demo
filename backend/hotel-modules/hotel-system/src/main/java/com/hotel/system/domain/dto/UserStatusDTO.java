package com.hotel.system.domain.dto;

import lombok.Data;

/**
 * 用户启停。
 */
@Data
public class UserStatusDTO {

    /** 1 启用，0 停用。 */
    private Integer status;
}
