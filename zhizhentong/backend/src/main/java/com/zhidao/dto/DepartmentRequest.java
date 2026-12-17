package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端新增 / 修改科室请求。
 *
 * <p>仅由 {@code AdminDepartmentController} 接收，路径位于
 * {@code /api/admin/departments/**}，受 Spring Security 的 ADMIN 角色保护。
 * 字段级约束在进入 Service 前由 {@code @Valid} 拦截；院区是否存在、
 * 同院区科室是否重名等业务校验在 {@code DepartmentService} 中完成。
 */
public record DepartmentRequest(
        /** 所属院区编码，必填；Service 会校验该院区存在 */
        @NotBlank(message = "院区编码不能为空")
        String hospitalCode,

        /** 科室名称，必填且最长 64 位；同院区未删除记录中不可重名（冲突返回 40900） */
        @NotBlank(message = "科室名称不能为空")
        @Size(max = 64, message = "科室名称最长 64 位")
        String name,

        /** 科室简介，选填，最长 500 位，仅用于展示 */
        @Size(max = 500, message = "科室简介最长 500 位")
        String description,

        /** 科室位置，选填，最长 128 位，仅用于展示 */
        @Size(max = 128, message = "位置最长 128 位")
        String location,

        /** 展示排序值，选填；为空时新建默认 0，更新时保留原值 */
        Integer sortOrder,

        /** 是否启用，选填；为空时新建默认启用，更新时保留原状态 */
        Boolean enabled
) {
}
