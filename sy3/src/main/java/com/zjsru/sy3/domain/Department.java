package com.zjsru.sy3.domain;

import lombok.Data;

import java.util.List;

/**
 * 科室实体，对应 doctor_department 表。
 */
@Data
public class Department {
    private Integer id;
    private String deptName;
    private String deptDesc;
    private String location;
    private String deptPhone;
    private List<Doctor> doctorList;
}
