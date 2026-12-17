package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.WeeklyReport;
import org.apache.ibatis.annotations.Mapper;

/**
 * 周报表数据访问。
 *
 * <p>继承 {@link BaseMapper} 获得单表 CRUD 与分页能力；
 * 管理端列表与公开列表过滤条件都通过 LambdaQueryWrapper 在 Service 中拼装，
 * 逻辑删除由 {@code @TableLogic} 插件统一处理，无需自定义 XML。
 */
@Mapper
public interface WeeklyReportMapper extends BaseMapper<WeeklyReport> {
}
