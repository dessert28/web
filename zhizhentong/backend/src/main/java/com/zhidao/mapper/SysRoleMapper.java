package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.SysRole;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色表数据访问。
 *
 * <p>继承 {@link BaseMapper} 即可获得单表增删改查与分页能力，
 * 逻辑删除由 MyBatis-Plus 插件按实体上的 {@code @TableLogic} 自动处理，
 * 当前没有复杂联表查询，因此不额外编写 XML 或自定义 SQL。
 */
@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {
}
