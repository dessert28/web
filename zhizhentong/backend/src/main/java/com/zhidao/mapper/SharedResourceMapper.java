package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.SharedResource;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@link SharedResource} 的数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的 {@link BaseMapper} 即可获得单表增删改查能力，
 * 逻辑删除与分页查询由 MyBatis-Plus 插件统一处理；当前资源列表与筛选
 * 都在 Service 层用 {@code LambdaQueryWrapper} 组合，不需要额外手写 SQL。
 */
@Mapper
public interface SharedResourceMapper extends BaseMapper<SharedResource> {
}
