package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 药品库存与使用统计实体，对应 {@code medicine} 表。
 *
 * <p>管理端维护药品基础数据，统计接口按院区/分类聚合使用次数；
 * 删除采用逻辑删除，历史统计口径不会因为误删而突然归零。
 *
 * <p>管理端药品接口（{@code /api/admin/medicines}）统一要求 ADMIN；
 * 药品统计（{@code /api/admin/stats/medicines}）按院区可选过滤，
 * 只读取未逻辑删除的记录。
 */
@Data
@TableName("medicine")
public class Medicine {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 院区编码，可为空表示不限定院区；与 hospital.hospital_code 对应，不是物理外键 */
    private String hospitalCode;

    /** 药品名称，必填，最长 128 位 */
    private String name;

    /** 药品分类，统计饼图按此聚合；可为空，统计时归入「未分类」 */
    private String category;

    /** 药品规格，例如 0.5g*30片 */
    private String spec;

    /** 库存数量，不允许为负数 */
    private Integer stock;

    /** 单价（元），DECIMAL(10,2)，不允许为负数 */
    private BigDecimal price;

    /** 使用次数（统计字段），不允许为负数 */
    private Integer usageCount;

    /** 是否启用：true 启用 / false 停用；列表接口仍返回停用记录由管理员维护 */
    private Boolean enabled;

    /** 创建时间，插入时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 最后更新时间，插入/更新时由 MetaTimeHandler 自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 正常 / 1 已删除；查询由逻辑删除插件自动追加过滤条件 */
    @TableLogic
    private Integer deleted;
}
