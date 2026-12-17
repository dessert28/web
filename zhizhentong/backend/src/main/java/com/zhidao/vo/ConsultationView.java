package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 在线咨询会话摘要视图（患者列表与医生/管理员分页列表共用）。
 *
 * <p>只带展示所需的摘要字段，不包含完整消息列表；详情见
 * {@link ConsultationDetailView}。
 */
public record ConsultationView(
        /** 会话主键 consultation.id */
        Long id,

        /** 发起咨询的患者 sys_user.id */
        Long userId,

        /** 患者展示名；displayName 为空时回退为用户名或“患者 #id” */
        String patientName,

        /** 目标医生 doctor.id */
        Long doctorId,

        /** 医生姓名；医生资料缺失时回退为“医生 #id” */
        String doctorName,

        /** 咨询标题 */
        String title,

        /** 症状描述，可为空（全局 non_null 序列化时省略） */
        String symptom,

        /** 会话状态：OPEN / CLOSED */
        String status,

        /** 创建时间 */
        LocalDateTime createdAt,

        /** 最后更新时间（新消息或关闭会刷新） */
        LocalDateTime updatedAt,

        /** 最后一条消息正文摘要，可为空 */
        String lastMessage,

        /** 会话内消息总条数 */
        long messageCount
) {
}
