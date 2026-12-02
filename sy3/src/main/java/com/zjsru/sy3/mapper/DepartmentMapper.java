package com.zjsru.sy3.mapper;

import com.zjsru.sy3.domain.Department;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DepartmentMapper {
    List<Department> findAll(@Param("keyword") String keyword);

    Department findById(@Param("id") Integer id);
}
