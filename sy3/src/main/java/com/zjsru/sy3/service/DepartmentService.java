package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.Department;

import java.util.List;

public interface DepartmentService {
    List<Department> listDepartments(String keyword);

    Department getDepartmentById(Integer id);
}
