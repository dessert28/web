package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.Medicine;
import org.apache.ibatis.annotations.Mapper;

/**
 * 药品表数据访问。
 *
 * <p>继承 {@link BaseMapper} 获得单表 CRUD 与分页能力；
 * 逻辑删除过滤由 MyBatis-Plus 插件自动追加，统计时 {@code selectList}
 * 也会自动排除 {@code deleted = 1} 的记录，无需手写 XML。
 */
@Mapper
public interface MedicineMapper extends BaseMapper<Medicine> {
}
