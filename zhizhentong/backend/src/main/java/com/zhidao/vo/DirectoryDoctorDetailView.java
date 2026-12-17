package com.zhidao.vo;

import java.util.List;

/**
 * 公开目录 · 医生详情视图。
 *
 * <p>由 {@code GET /api/directory/doctors/{id}} 返回，在 Doctor 视图字段
 * 基础上追加未来排班列表；医生不存在、已删除或已停用均返回 40400。
 */
public record DirectoryDoctorDetailView(
        /** 医生主键 id */
        Long id,

        /** 绑定的系统用户 id，可为空 */
        Long userId,

        /** 所属院区编码 */
        String hospitalCode,

        /** 所属院区展示名称 */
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

        /** 展示用启用状态 */
        Boolean enabled,

        /** 未来排班列表：仅启用且 workDate >= 今天的排班，按日期、时段升序（含余量为 0 的时段） */
        List<DirectorySlotView> schedules
) {
}
