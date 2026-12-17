package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.GuidanceRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * GuidanceRule 数据访问。
 *
 * <p>继承 MyBatis-Plus 的 BaseMapper 即可获得单表 CRUD 与分页；
 * 逻辑删除由全局 deleted 配置自动追加过滤条件，无需手写 XML。
 */
@Mapper
public interface GuidanceRuleMapper extends BaseMapper<GuidanceRule> {
}
