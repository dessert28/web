package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.AppointmentCreateRequest;
import com.zjsru.sy3.domain.AppointmentVO;
import com.zjsru.sy3.domain.DoctorWorkbenchResult;

import java.util.List;
import java.util.Map;

public interface AppointmentService {

    Map<String, Object> createAppointment(String username, AppointmentCreateRequest request);

    List<AppointmentVO> listMyAppointments(String username);

    void cancelAppointment(String username, Long appointmentId);

    DoctorWorkbenchResult queryDoctorAppointments(String username, String dateStr, String status, String patientName);
}
