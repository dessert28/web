package com.zhidao.vo;

/**
 * 公开目录 · 科室视图。
 *
 * <p>由 {@code GET /api/directory/departments} 返回，只包含启用的科室，
 * 并按 sortOrder、id 排序；doctorCount 只统计该科室启用的医生。
 */
public record DirectoryDepartmentView(
        /** 科室主键 id */
        Long id,

        /** 所属院区编码 */
        String hospitalCode,

        /** 所属院区展示名称（查不到时回退为编码） */
        String hospitalName,

        /** 科室名称 */
        String name,

        /** 科室简介，可为空 */
        String description,

        /** 科室位置，可为空 */
        String location,

        /** 该科室启用的医生数量 */
        long doctorCount,

        /** 展示用启用状态（公开接口恒为 true） */
        Boolean enabled
) {
}
