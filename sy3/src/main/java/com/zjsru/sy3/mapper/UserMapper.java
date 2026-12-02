package com.zjsru.sy3.mapper;

import com.zjsru.sy3.domain.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserMapper {
    SysUser findByUsername(@Param("username") String username);

    List<String> findRoleNamesByUserId(@Param("userId") Long userId);
}
