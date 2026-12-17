package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 医生排班号源实体。
 *
 * <p>一个医生一天最多两条：上午（AM，08:30）与下午（PM，14:00）。
 * 余量扣减走 {@code DoctorScheduleMapper.decrementRemaining} 的原子 UPDATE，
 * 而不是"读出来减一写回去"，避免并发超卖。校验
 * {@code remainingSlots <= totalSlots} 由管理端 Service 负责。
 */
@Data
@TableName("doctor_schedule")
public class DoctorSchedule {

    /** 排班主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属医生 id，对应 doctor.id */
    private Long doctorId;

    /** 排班日期（不含时间，具体就诊时间由 period 推导） */
    private LocalDate workDate;

    /** 时段：AM（上午 08:30）或 PM（下午 14:00） */
    private String period;

    /** 总号源数，非负整数 */
    private Integer totalSlots;

    /** 剩余可预约号源数，非负整数且不得大于 totalSlots */
    private Integer remainingSlots;

    /** 是否启用；停用后公开号源接口不返回，也不能被预约 */
    private Boolean enabled;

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
