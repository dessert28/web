package com.zjsru.sy3.mapper;

import com.zjsru.sy3.domain.Schedule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface ScheduleMapper {
    List<Schedule> findFutureByDoctorId(@Param("doctorId") Integer doctorId, @Param("today") LocalDate today);

    Schedule findByDoctorDateSlot(@Param("doctorId") Integer doctorId,
                                  @Param("visitDate") LocalDate visitDate,
                                  @Param("slot") String slot);

    Schedule findById(@Param("id") Long id);

    /** 乐观锁扣减号源：仅当 remaining > 0 时扣减 1 */
    int decrementRemaining(@Param("scheduleId") Long scheduleId);

    /** 取消回补号源：不超过总号源 */
    int incrementRemaining(@Param("scheduleId") Long scheduleId);
}
