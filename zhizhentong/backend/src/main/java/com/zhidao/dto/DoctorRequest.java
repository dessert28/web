package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 管理端新增 / 修改医生资料请求。
 *
 * <p>仅由 {@code AdminDoctorController} 接收，受 {@code /api/admin/**}
 * 的 ADMIN 权限保护。Service 会额外校验院区存在、科室存在且属于该院区、
 * 绑定用户存在且角色为 DOCTOR（校验失败返回 40000）。
 */
public record DoctorRequest(
        /** 所属院区编码，必填；Service 校验院区存在 */
        @NotBlank(message = "院区编码不能为空")
        String hospitalCode,

        /** 所属科室 id，必填；必须存在且 hospitalCode 与请求院区一致 */
        @NotNull(message = "所属科室不能为空")
        Long departmentId,

        /** 绑定的医生账号用户 id，选填；非空时必须存在且 role 为 DOCTOR */
        Long userId,

        /** 医生姓名，必填且最长 64 位，用于目录展示与预约单姓名快照 */
        @NotBlank(message = "医生姓名不能为空")
        @Size(max = 64, message = "医生姓名最长 64 位")
        String name,

        /** 职称，选填，最长 64 位 */
        @Size(max = 64, message = "职称最长 64 位")
        String title,

        /** 擅长领域，选填，最长 500 位，公开目录关键词会匹配该字段 */
        @Size(max = 500, message = "擅长领域最长 500 位")
        String specialty,

        /** 医生简介，选填，最长 1000 位 */
        @Size(max = 1000, message = "医生简介最长 1000 位")
        String intro,

        /** 是否启用，选填；为空时新建默认启用，更新时保留原状态 */
        Boolean enabled
) {
}
