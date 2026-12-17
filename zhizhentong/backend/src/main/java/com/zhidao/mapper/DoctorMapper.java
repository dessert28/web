package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.Doctor;
import org.apache.ibatis.annotations.Mapper;

/**
 * Doctor（医生资料）数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的 {@link BaseMapper} 即可获得单表 CRUD 与分页能力；
 * 逻辑删除由 {@code Doctor.deleted} 上的 {@code @TableLogic} 自动处理。
 * 目录联表名称（院区/科室）在 Service 层通过小表映射补齐，不在此手写 JOIN。
 */
@Mapper
public interface DoctorMapper extends BaseMapper<Doctor> {
}
