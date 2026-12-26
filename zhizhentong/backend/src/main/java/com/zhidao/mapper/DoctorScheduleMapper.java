package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.DoctorSchedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * DoctorSchedule（医生排班号源）数据访问接口。
 *
 * <p>基础 CRUD 沿用 MyBatis-Plus {@link BaseMapper}（逻辑删除自动过滤）。
 * 预约下单时的号源扣减必须保证并发安全，因此额外提供一条手写原子 UPDATE，
 * 避免"查询余量 → 内存减一 → 写回"在并发下超卖。
 */
@Mapper
public interface DoctorScheduleMapper extends BaseMapper<DoctorSchedule> {

    /**
     * 原子扣减一个排班号源。
     *
     * <p>手写 UPDATE 而不依赖 MyBatis-Plus 的逻辑删除插件：自定义 SQL
     * 不会被自动拼上 {@code deleted = 0}，必须显式写出来。
     * {@code remaining_slots > 0} 保证并发下不会扣成负数；
     * 返回 0 表示号源已被别人抢完或记录已删除，由调用方回滚院方单号并抛 40900。
     *
     * @param id 排班记录 id
     * @return 受影响行数：1 扣减成功，0 表示无余量或记录不可用
     */
    @Update("UPDATE doctor_schedule SET remaining_slots = remaining_slots - 1 "
            + "WHERE id = #{id} AND enabled = TRUE AND remaining_slots > 0 AND deleted = 0")
    int decrementRemaining(@Param("id") Long id);

    /** 退回已占用的排班号源，余量最多恢复到排班总量。 */
    @Update("UPDATE doctor_schedule SET remaining_slots = remaining_slots + 1 "
            + "WHERE id = #{id} AND remaining_slots < total_slots AND deleted = 0")
    int incrementRemaining(@Param("id") Long id);
}
