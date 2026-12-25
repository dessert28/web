package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 医生接诊记录。诊断摘要与正文都由医生本人填写，
 * 系统只负责落库与审计，不做任何 AI 生成或判断。
 */
public record DoctorNoteRequest(
        @NotBlank(message = "诊断摘要不能为空")
        @Size(max = 500, message = "诊断摘要最长 500 字")
        String diagnosisBrief,

        @Size(max = 20000, message = "接诊记录正文最长 20000 字")
        String note
) {
}
