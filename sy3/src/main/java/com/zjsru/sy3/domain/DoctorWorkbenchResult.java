package com.zjsru.sy3.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 医生工作台查询结果封装（日期非法时不报 500，返回空列表与友好提示）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DoctorWorkbenchResult {
    private String queryDate;
    private String status;
    private String patientName;
    private String warningMsg;
    private List<AppointmentVO> appointments;
}
