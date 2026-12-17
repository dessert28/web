package com.zhidao.vo;

/**
 * 公开目录 · 院区视图。
 *
 * <p>由 {@code GET /api/directory/hospitals} 返回，未登录可读。
 * departmentCount / doctorCount 只统计启用且未逻辑删除的科室与医生。
 */
public record DirectoryHospitalView(
        /** 院区编码，跨表业务标识 */
        String hospitalCode,

        /** 院区展示名称 */
        String name,

        /** 院区等级（如三甲），可为空 */
        String level,

        /** 所在城市，可为空 */
        String city,

        /** 该院区启用的科室数量 */
        long departmentCount,

        /** 该院区启用的医生数量 */
        long doctorCount
) {
}
