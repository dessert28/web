package com.zhidao.vo;

/**
 * 公开目录 · 医生视图。
 *
 * <p>由 {@code GET /api/directory/doctors} 返回，只包含启用的医生，
 * 按 id 升序；与详情视图的差异是不含 schedules 排班列表。
 */
public record DirectoryDoctorView(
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

        /** 所属科室名称，科室已删除时可为空 */
        String departmentName,

        /** 医生姓名 */
        String name,

        /** 职称，可为空 */
        String title,

        /** 擅长领域，可为空 */
        String specialty,

        /** 医生简介，可为空 */
        String intro,

        /** 展示用启用状态（公开接口恒为 true） */
        Boolean enabled
) {
}
