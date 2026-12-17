package com.zhidao.vo;

/**
 * 管理端 · 医生列表项视图。
 *
 * <p>由 {@code GET /api/admin/doctors} 返回，包含停用医生，
 * 并附带院区名称与科室名称，供后台列表直接展示；受 ADMIN 权限保护。
 */
public record AdminDoctorView(
        /** 医生主键 id */
        Long id,

        /** 绑定的系统用户 id，可为空 */
        Long userId,

        /** 所属院区编码 */
        String hospitalCode,

        /** 所属院区展示名称（查不到时回退为编码） */
        String hospitalName,

        /** 所属科室 id */
        Long departmentId,

        /** 所属科室名称，可为空 */
        String departmentName,

        /** 医生姓名 */
        String name,

        /** 职称，可为空 */
        String title,

        /** 擅长领域，可为空 */
        String specialty,

        /** 医生简介，可为空 */
        String intro,

        /** 启用状态：true 启用，false 停用 */
        Boolean enabled
) {
}
