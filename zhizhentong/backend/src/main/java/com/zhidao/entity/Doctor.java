package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 医生资料实体。
 *
 * <p>{@code userId} 可选：只有需要登录医生工作台的医生才绑定系统账号；
 * 其余医生仅作为目录与排班展示存在。医生归属院区与科室的合法性、
 * 绑定账号角色校验（必须为 DOCTOR）由 {@code DoctorService} 负责。
 */
@Data
@TableName("doctor")
public class Doctor {

    /** 医生主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 绑定的系统用户 id；可为空，非空时必须存在且角色为 DOCTOR */
    private Long userId;

    /** 所属院区编码，与 department.hospital_code 保持一致 */
    private String hospitalCode;

    /** 所属科室 id，必须存在且属于同一院区 */
    private Long departmentId;

    /** 医生姓名，患者端目录与预约单快照展示用 */
    private String name;

    /** 职称（如主任医师、副主任医师、主治医师） */
    private String title;

    /** 擅长领域，公开目录关键词检索会匹配该字段 */
    private String specialty;

    /** 医生简介，患者端详情展示用 */
    private String intro;

    /** 是否启用；停用后不出现在公开目录，且不能被预约 */
    private Boolean enabled;

    /** 创建时间，由 MyBatis-Plus 插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 更新时间，由 MyBatis-Plus 插入/更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 未删除、1 已删除，查询由 MyBatis-Plus 自动过滤 */
    @TableLogic
    private Integer deleted;
}
