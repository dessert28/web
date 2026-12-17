package com.zhidao.vo;

import java.time.LocalDateTime;

/**
 * 就医评价视图。
 *
 * <p>患者端“我的评价”列表与医生评价汇总共用；只暴露展示所需字段，
 * 不直接返回实体，避免内部字段随表结构变化被动泄露到接口。
 */
public record EvaluationView(
        /** 评价 id */
        Long id,
        /** 关联的预约单 id */
        Long bookingId,
        /** 本次预约的医生 id，可为空 */
        Long doctorId,
        /** 院区编码 */
        String hospitalCode,
        /** 科室名称 */
        String department,
        /** 评分（1-5 星） */
        Integer rating,
        /** 评价正文，可为空 */
        String content,
        /** 创建时间 */
        LocalDateTime createdAt
) {
}
