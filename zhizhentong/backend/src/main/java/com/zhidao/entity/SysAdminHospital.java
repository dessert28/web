package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员与院区的范围绑定。
 *
 * <p>没有绑定记录 = 平台管理员（可看全部院区）；有绑定 = 院区管理员，
 * 只能访问绑定的院区。用独立关联表而不是在 {@code sys_user} 上加一个
 * {@code hospital_code}：一个管理员可以管多个院区，且院区按约定只用编码引用。
 */
@Data
@TableName("sys_admin_hospital")
public class SysAdminHospital {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long adminUserId;

    private String hospitalCode;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
