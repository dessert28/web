package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.domain.Schedule;
import com.zjsru.sy3.exception.ResourceNotFoundException;
import com.zjsru.sy3.mapper.DoctorMapper;
import com.zjsru.sy3.mapper.ScheduleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DoctorServiceImpl implements DoctorService {

    private final DoctorMapper doctorMapper;
    private final ScheduleMapper scheduleMapper;

    @Override
    public List<Doctor> listByDepartment(Integer deptId, String sort) {
        String safeSort = "remaining".equalsIgnoreCase(sort) ? "remaining" : "title";
        return doctorMapper.findByDepartmentId(deptId, safeSort, LocalDate.now());
    }

    @Override
    public Doctor getDoctorDetail(Integer id) {
        if (id == null) {
            throw new ResourceNotFoundException("医生编号不能为空");
        }
        Doctor doctor = doctorMapper.findById(id);
        if (doctor == null) {
            throw new ResourceNotFoundException("未找到编号为 " + id + " 的医生信息");
        }
        return doctor;
    }

    @Override
    public List<Schedule> listFutureSchedules(Integer doctorId) {
        return scheduleMapper.findFutureByDoctorId(doctorId, LocalDate.now());
    }

    @Override
    public Schedule getScheduleById(Long scheduleId) {
        if (scheduleId == null) {
            return null;
        }
        return scheduleMapper.findById(scheduleId);
    }
}
