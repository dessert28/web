package com.zjsru.sy3.domain;

import lombok.Data;

/**
 * 医生实体，对应 doctor_info 表及聚合字段。
 */
@Data
public class Doctor {
    private Integer id;
    private String doctorName;
    private Integer gender;
    private String department;
    private String title;
    private String specialty;
    private String phone;
    private Integer departmentId;
    private Long userId;

    /** 联表字段：所属科室名称与位置 */
    private String deptName;
    private String deptLocation;

    /** 汇总字段：未来可预约剩余总号源（供排序与展示） */
    private Integer totalRemaining;
}
