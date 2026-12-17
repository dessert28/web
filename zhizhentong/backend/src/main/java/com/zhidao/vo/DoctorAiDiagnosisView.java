package com.zhidao.vo;

import java.util.List;

/**
 * 智能辅助诊断结果。
 *
 * <p>{@code source} 为 {@code LLM} 或 {@code RULE}；无论哪条路径，
 * {@code disclaimer} 都固定给出同一句边界声明，界面必须原样展示。
 * 本结果仅作医生面诊前的辅助参考，不构成诊断或处方。
 */
public record DoctorAiDiagnosisView(
        /** 患者资料与近期就诊情况的一句话摘要 */
        String summary,

        /** 辅助建议（进一步问诊、检查、随访方向），最多 5 条，不含确诊与处方剂量 */
        List<String> suggestions,

        /** 建议就诊科室名称列表，依据慢病与诊断关键词匹配，最多 5 个 */
        List<String> suggestedDepartments,

        /** 需要优先关注的风险提示（过敏史、用药冲突、档案缺失等） */
        List<String> alerts,

        /** 结果来源：LLM（模型生成）或 RULE（确定性规则兜底） */
        String source,

        /** 固定免责声明，前端必须原样展示 */
        String disclaimer
) {
}
