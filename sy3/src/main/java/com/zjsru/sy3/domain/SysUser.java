package com.zjsru.sy3.domain;

import lombok.Data;

/**
 * 系统认证用户实体，对应 sys_user 表。
 */
@Data
public class SysUser {
    private Long id;
    private String username;
    private String password;
    private Boolean enabled;
}
