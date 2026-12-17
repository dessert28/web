package com.zhidao.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 药品视图，管理端药品列表与增改响应使用。
 *
 * <p>包含启用与停用状态的全部药品字段，不暴露逻辑删除标记。
 */
public record MedicineView(
        /** 药品主键 id */
        Long id,
        /** 院区编码，可为 null 表示不限定院区 */
        String hospitalCode,
        /** 药品名称 */
        String name,
        /** 药品分类，可为 null */
        String category,
        /** 药品规格，可为 null */
        String spec,
        /** 库存数量 */
        Integer stock,
        /** 单价（元） */
        BigDecimal price,
        /** 使用次数 */
        Integer usageCount,
        /** 是否启用 */
        Boolean enabled,
        /** 创建时间 */
        LocalDateTime createdAt,
        /** 最后更新时间 */
        LocalDateTime updatedAt
) {
}
