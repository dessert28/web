package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.ChatRoomMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * {@link ChatRoomMessage} 的数据访问接口。
 *
 * <p>继承 MyBatis-Plus 的 {@link BaseMapper} 即可获得单表增删改查能力；
 * 院区最近消息查询、分页与逻辑删除均由 Service 组合 Wrapper 或调用
 * {@code BaseMapper} 完成，当前无需额外手写 SQL。
 */
@Mapper
public interface ChatRoomMessageMapper extends BaseMapper<ChatRoomMessage> {
}
