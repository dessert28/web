package com.zhidao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhidao.entity.DoctorBriefToken;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 医生端一次性分享令牌数据访问。
 */
@Mapper
public interface DoctorBriefTokenMapper extends BaseMapper<DoctorBriefToken> {

    /**
     * 原子消费一次性令牌：仅当未被使用、未撤销、未过期且未逻辑删除时更新 {@code used_at}。
     *
     * @return 受影响行数；1 表示消费成功，0 表示已被并发消费或已失效
     */
    @Update("UPDATE doctor_brief_token SET used_at = #{now}, viewer_ip = #{ip} " +
            "WHERE id = #{id} AND used_at IS NULL AND revoked = 0 AND expires_at > #{now} AND deleted = 0")
    int consumeToken(@Param("id") Long id, @Param("now") LocalDateTime now, @Param("ip") String ip);
}
