package com.zjsru.sy3.mapper;

import com.zjsru.sy3.domain.Appointment;
import com.zjsru.sy3.domain.AppointmentVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface AppointmentMapper {
    int insert(Appointment appointment);

    Appointment findById(@Param("id") Long id);

    int countActiveByPatientDoctorDateSlot(@Param("patientUserId") Long patientUserId,
                                           @Param("doctorId") Integer doctorId,
                                           @Param("visitDate") LocalDate visitDate,
                                           @Param("slot") String slot);

    List<AppointmentVO> findByPatientUserId(@Param("patientUserId") Long patientUserId);

    int cancelPending(@Param("id") Long id, @Param("patientUserId") Long patientUserId);

    List<AppointmentVO> findByDoctorCondition(@Param("doctorId") Integer doctorId,
                                              @Param("visitDate") LocalDate visitDate,
                                              @Param("status") String status,
                                              @Param("patientName") String patientName);
}
