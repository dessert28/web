package com.zjsru.sy3.mapper;

import com.zjsru.sy3.domain.Doctor;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface DoctorMapper {
    List<Doctor> findByDepartmentId(@Param("deptId") Integer deptId,
                                    @Param("sort") String sort,
                                    @Param("today") LocalDate today);

    Doctor findById(@Param("id") Integer id);

    Doctor findByUserId(@Param("userId") Long userId);
}
