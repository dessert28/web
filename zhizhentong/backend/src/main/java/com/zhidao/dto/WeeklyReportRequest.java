package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 管理端新增 / 修改周报请求体。
 *
 * <p>日期先后关系（weekEnd 不早于 weekStart）与状态合法性由 Service 校验，
 * 校验失败返回业务码 40000。
 */
public record WeeklyReportRequest(

        /**
         * 院区编码：选填，最长 32 位；空白串在服务层归一为 null（不限院区）。
         */
        @Size(max = 32, message = "院区编码最长 32 位")
        String hospitalCode,

        /**
         * 周报标题：必填，最长 200 位（{@code @NotBlank} + {@code @Size}）。
         */
        @NotBlank(message = "标题不能为空")
        @Size(max = 200, message = "标题最长 200 位")
        String title,

        /**
         * 周开始日期：必填（{@code @NotNull}）；与 weekEnd 一起校验先后顺序。
         */
        @NotNull(message = "周开始日期不能为空")
        LocalDate weekStart,

        /**
         * 周结束日期：必填（{@code @NotNull}）；不能早于 weekStart，否则 40000。
         */
        @NotNull(message = "周结束日期不能为空")
        LocalDate weekEnd,

        /**
         * 周报正文：必填（{@code @NotBlank}），服务层 trim 后入库。
         */
        @NotBlank(message = "正文不能为空")
        String content,

        /**
         * 提交人：选填，最长 64 位；空白串在服务层归一为 null。
         */
        @Size(max = 64, message = "提交人最长 64 位")
        String submitter,

        /**
         * 状态：选填；仅允许 DRAFT / SUBMITTED / PUBLISHED（大小写不敏感，服务层归一为大写）；
         * 创建缺省 DRAFT，更新为 null 时保留原状态，传 PUBLISHED 即发布。
         */
        String status
) {
}
