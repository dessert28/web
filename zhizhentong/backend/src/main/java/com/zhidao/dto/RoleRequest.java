package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 管理端新增 / 修改角色请求体。
 *
 * <p>{@code code} 仅在创建时生效；更新时服务层保留原编码，
 * 避免已分配的权限引用因为角色改名而失效。
 */
public record RoleRequest(

        /**
         * 角色编码：必填，仅允许 2-20 位大写字母或下划线（{@code @Pattern}）；
         * HTTP 请求需直接传大写编码；服务层仍会 trim 后转大写兜底并做唯一性校验，
         * 更新时忽略该字段（保留原编码，但仍需通过本字段的格式校验）。
         */
        @NotBlank(message = "角色编码不能为空")
        @Pattern(regexp = "[A-Z_]{2,20}", message = "角色编码只能包含 2-20 位大写字母或下划线")
        String code,

        /**
         * 角色名称：必填，最长 64 位（{@code @NotBlank} + {@code @Size}）。
         */
        @NotBlank(message = "角色名称不能为空")
        @Size(max = 64, message = "角色名称最长 64 位")
        String name,

        /**
         * 角色描述：选填，最长 500 位；空白串在服务层归一为 null。
         */
        @Size(max = 500, message = "描述最长 500 位")
        String description,

        /**
         * 权限串：选填，最长 1000 位，逗号分隔；空白串在服务层归一为 null。
         */
        @Size(max = 1000, message = "权限串最长 1000 位")
        String permissions,

        /**
         * 启用状态：选填；创建时缺省为 true，更新时为 null 则保留原值。
         */
        Boolean enabled
) {
}
