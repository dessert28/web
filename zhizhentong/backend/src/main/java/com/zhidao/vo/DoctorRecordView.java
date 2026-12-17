package com.zhidao.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 医生端查看患者完整病历列表时的记录视图。
 *
 * <p>与 {@link DoctorPatientView.RecordItem} 的区别：详情摘要只给医生
 * 看病列表所需的最小字段；这里用于「查看全部病历」，包含脱敏后的
 * 原文/备注（{@code ocrText}）以及来源、文件信息，便于医生完整浏览。
 */
public record DoctorRecordView(
        /** 病历记录 id */
        Long id,
        /** 就诊日期 */
        LocalDate visitDate,
        /** 院区编码（跨院标识，非外键） */
        String hospitalCode,
        /** 科室名称，可为空 */
        String department,
        /** 脱敏后的诊断摘要 */
        String diagnosisBrief,
        /** 脱敏后原文/备注，可为空 */
        String ocrText,
        /** 上传文件名，可为空（医生补录时为空） */
        String fileName,
        /** 文件字节数，可为空 */
        Long fileSize,
        /** 来源：UPLOAD / MANUAL / DOCTOR */
        String source,
        /** 创建时间 */
        LocalDateTime createdAt,
        /** 最后更新时间 */
        LocalDateTime updatedAt
) {
}
