package com.hotel.system.domain.dto;

import com.hotel.common.core.page.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页条件。pageNum、pageSize 来自 PageQuery。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserQuery extends PageQuery {

    private Integer status;
    private String username;
    private String realName;
}
