package com.zhidao.vo;

/**
 * 管理端 · 科室列表项视图。
 *
 * <p>由 {@code GET /api/admin/departments} 返回，包含停用科室，
 * 并附带院区展示名称；受 ADMIN 权限保护。
 */
public record AdminDepartmentView(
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

        /** 展示排序值 */
        Integer sortOrder,

        /** 启用状态：true 启用，false 停用 */
        Boolean enabled
) {
}
