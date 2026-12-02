package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.Department;
import com.zjsru.sy3.exception.ResourceNotFoundException;
import com.zjsru.sy3.mapper.DepartmentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DepartmentServiceImpl implements DepartmentService {

    private final DepartmentMapper departmentMapper;

    @Override
    public List<Department> listDepartments(String keyword) {
        String normalized = keyword == null ? null : keyword.trim();
        return departmentMapper.findAll(normalized);
    }

    @Override
    public Department getDepartmentById(Integer id) {
        if (id == null) {
            throw new ResourceNotFoundException("科室编号不能为空");
        }
        Department dept = departmentMapper.findById(id);
        if (dept == null) {
            throw new ResourceNotFoundException("未找到编号为 " + id + " 的科室信息");
        }
        return dept;
    }
}
