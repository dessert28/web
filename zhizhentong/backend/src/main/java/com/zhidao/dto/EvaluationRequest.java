package com.zhidao.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建就医评价的请求体。
 *
 * <p>只接收预约单号、评分和文字内容；用户 id 来自 JWT，
 * 医生 / 院区 / 科室由 Service 从预约单复制，避免客户端伪造归属。
 * 校验失败由 {@code GlobalExceptionHandler} 映射为 400 / 40001。
 */
public record EvaluationRequest(

        /** 预约单 id，必填；Service 会校验存在且属于当前用户，否则 40400 */
        @NotNull(message = "预约单号不能为空")
        Long bookingId,

        /** 评分，必填，范围 1（最低）到 5（最高）星，越界返回 400 */
        @NotNull(message = "评分不能为空")
        @Min(value = 1, message = "评分最低 1 星")
        @Max(value = 5, message = "评分最高 5 星")
        Integer rating,

        /** 评价正文，选填，最长 1000 字；空白内容入库时归一为 null */
        @Size(max = 1000, message = "评价内容最长 1000 字")
        String content
) {
}
