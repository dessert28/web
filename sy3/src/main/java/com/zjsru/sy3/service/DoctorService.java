package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.domain.Schedule;

import java.util.List;

public interface DoctorService {
    List<Doctor> listByDepartment(Integer deptId, String sort);

    Doctor getDoctorDetail(Integer id);

    List<Schedule> listFutureSchedules(Integer doctorId);

    Schedule getScheduleById(Long scheduleId);
}
