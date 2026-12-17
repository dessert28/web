package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.ConsultationMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * ConsultationMessage 数据访问。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper} 获得消息单表 CRUD 与条件查询
 * （按 consultation_id 查列表/计数/最后一条）；当前没有额外的自定义 SQL。
 */
@Mapper
public interface ConsultationMessageMapper extends BaseMapper<ConsultationMessage> {
}
