package com.zhidao.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 管理端新增 / 修改药品请求体。
 *
 * <p>名称必填；库存、价格、使用次数由 Bean Validation 先保证非负，
 * 服务层还会再校验一次（直接调用 Service 时同样生效）。
 */
public record MedicineRequest(

        /**
         * 院区编码：选填，最长 32 位；空白串在服务层归一为 null（不限院区）。
         */
        @Size(max = 32, message = "院区编码最长 32 位")
        String hospitalCode,

        /**
         * 药品名称：必填，最长 128 位（{@code @NotBlank} + {@code @Size}）。
         */
        @NotBlank(message = "药品名称不能为空")
        @Size(max = 128, message = "药品名称最长 128 位")
        String name,

        /**
         * 药品分类：选填，最长 64 位；统计饼图按分类汇总使用次数。
         */
        @Size(max = 64, message = "分类最长 64 位")
        String category,

        /**
         * 药品规格：选填，最长 128 位。
         */
        @Size(max = 128, message = "规格最长 128 位")
        String spec,

        /**
         * 库存：选填，必须大于等于 0（{@code @Min(0)}）；创建缺省为 0，更新为 null 时保留原值。
         */
        @Min(value = 0, message = "库存不能为负数")
        Integer stock,

        /**
         * 价格（元）：选填，必须大于等于 0（{@code @DecimalMin("0")}）；
         * 创建缺省为 0，更新为 null 时保留原值。
         */
        @DecimalMin(value = "0", message = "价格不能为负数")
        BigDecimal price,

        /**
         * 使用次数：选填，必须大于等于 0（{@code @Min(0)}）；创建缺省为 0，更新为 null 时保留原值。
         */
        @Min(value = 0, message = "使用次数不能为负数")
        Integer usageCount,

        /**
         * 启用状态：选填；创建时缺省为 true，更新时为 null 则保留原值。
         */
        Boolean enabled
) {
}
