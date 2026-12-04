package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.KnowledgeDoc;
import org.apache.ibatis.annotations.Mapper;

/**
 * 院方知识库文档数据访问。
 */
@Mapper
public interface KnowledgeDocMapper extends BaseMapper<KnowledgeDoc> {
}
