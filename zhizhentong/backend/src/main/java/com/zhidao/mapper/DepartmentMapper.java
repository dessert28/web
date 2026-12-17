package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.Department;
import org.apache.ibatis.annotations.Mapper;

/**
 * Department（科室）数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的 {@link BaseMapper} 即可获得单表 CRUD 与分页能力；
 * 由于 {@code Department.deleted} 标注了 {@code @TableLogic}，
 * 所有 BaseMapper 查询/更新/删除会自动带上逻辑删除条件。
 * 当前切片没有复杂跨表 SQL，因此不额外手写查询。
 */
@Mapper
public interface DepartmentMapper extends BaseMapper<Department> {
}
