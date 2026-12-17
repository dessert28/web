package com.zhidao.vo;

import java.util.List;

/**
 * 某位医生的评价列表与平均分汇总。
 *
 * <p>供后续医生目录 / 详情页展示评分使用；平均分无评价时为 0，
 * 有评价时按两位小数四舍五入。
 */
public record DoctorEvaluationView(
        /** 该医生的评价列表，按最新在前排序 */
        List<EvaluationView> evaluations,
        /** 平均评分，保留两位小数；无评价时为 0.0 */
        double averageRating,
        /** 评价总条数 */
        long count
) {
}
