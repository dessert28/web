package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预约单实体。
 *
 * <p>状态机（故意做得窄，状态越多越难保证一致性）：
 * <pre>
 *   CREATED ──确认──> CONFIRMED ──就诊──> COMPLETED
 *      │                  │
 *      └────取消──────────┴──> CANCELLED
 * </pre>
 * 合法迁移由 Service 层校验，不放在实体里 —— 实体只描述数据，
 * 状态迁移规则属于业务。挂号时可选指定医生（doctorId/doctorName），
 * 不指定则保持按科室挂号的原链路；订单归属与院区号源校验在
 * {@code BookingService} 完成。
 */
@Data
@TableName("booking_order")
public class BookingOrder {

    /** 待确认状态：患者已下单，等待确认 */
    public static final String STATUS_CREATED = "CREATED";

    /** 已确认状态：可签到、可完成、可取消 */
    public static final String STATUS_CONFIRMED = "CONFIRMED";

    /** 已完成状态：终态，不可再迁移 */
    public static final String STATUS_COMPLETED = "COMPLETED";

    /** 已取消状态：终态，号源已释放 */
    public static final String STATUS_CANCELLED = "CANCELLED";

    /** 预约单主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 下单患者用户 id，只能由当前登录用户令牌确定，不接受请求体传入 */
    private Long userId;

    /** NULL=本人；非空=家庭成员 id */
    private Long memberId;

    /** 院区编码，跨表引用医院与号源 */
    private String hospitalCode;

    /** 科室名称快照（按科室挂号时用于院方号源匹配） */
    private String department;

    /** 就诊时间（含日期与具体时段） */
    private LocalDateTime visitTime;

    /** 当前状态：CREATED / CONFIRMED / COMPLETED / CANCELLED */
    private String status;

    /** 对方系统的单号。Mock 阶段为空，接真实院区后回填 */
    private String externalOrderNo;

    /** 患者下单备注，可为空 */
    private String remark;

    /** 指定医生（可选）。为空表示按科室挂号，兼容原有链路 */
    private Long doctorId;

    /** 医生姓名快照。医生资料后续改名，历史预约仍显示当时的名字 */
    private String doctorName;

    /** 实际扣减的医生排班号源。按科室挂号时为空。 */
    private Long doctorScheduleId;

    /**
     * 患者自助签到的时间。
     *
     * <p><b>为什么单独一个字段而不是复用状态机</b>：
     * 签到不是一个"状态" —— 签到之后单子仍然是 CONFIRMED，
     * 它只是多了一个时间点。把签到塞进状态机（加个 CHECKED_IN 状态）
     * 会让"能不能取消"的判定跟着变复杂，而我们并不想让签到影响取消规则。
     *
     * <p><b>它是"本地签到"</b>：只表示患者在自己手机上点了"我已到院"，
     * 不代表院方系统里已经报到。界面上必须说清这一点，
     * 否则患者以为点完就不用去自助机了。
     */
    private LocalDateTime checkinAt;

    /** 乐观锁版本：updateById 自动带 WHERE version=? 并 +1，影响 0 行按 409 处理 */
    @Version
    private Integer version;

    /** 创建时间，由 MyBatis-Plus 插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 更新时间，由 MyBatis-Plus 插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 未删除、1 已删除，查询由 MyBatis-Plus 自动过滤 */
    @TableLogic
    private Integer deleted;
}
