package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.VisitEvaluation;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@link VisitEvaluation} 的数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的 {@link BaseMapper} 即可获得单表增删改查能力；
 * 全局逻辑删除配置会自动为查询追加 {@code deleted = 0}、为删除改写为
 * 更新 {@code deleted = 1}。当前没有跨表复杂查询，因此无需手写 XML / SQL；
 * 将来新增统计类查询时再放到这里或对应 XML，不要为每张表重复手写 CRUD。
 */
@Mapper
public interface VisitEvaluationMapper extends BaseMapper<VisitEvaluation> {
}
