package com.zhidao.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 在线咨询会话详情（含完整消息列表）。
 *
 * <p>患者端只能读取自己的会话（归属不符按 40400 处理）；医生/管理员端
 * 可读取任意会话。消息按 id 升序排列，便于前端按时间顺序展示。
 */
public record ConsultationDetailView(
        /** 会话主键 consultation.id */
        Long id,

        /** 发起咨询的患者 sys_user.id */
        Long userId,

        /** 患者展示名 */
        String patientName,

        /** 目标医生 doctor.id */
        Long doctorId,

        /** 医生姓名 */
        String doctorName,

        /** 咨询标题 */
        String title,

        /** 症状描述，可为空 */
        String symptom,

        /** 会话状态：OPEN / CLOSED */
        String status,

        /** 创建时间 */
        LocalDateTime createdAt,

        /** 最后更新时间 */
        LocalDateTime updatedAt,

        /** 最后一条消息正文，可为空 */
        String lastMessage,

        /** 消息总条数（与 messages.size() 一致） */
        long messageCount,

        /** 完整消息列表，按消息 id 升序 */
        List<MessageView> messages
) {
}
