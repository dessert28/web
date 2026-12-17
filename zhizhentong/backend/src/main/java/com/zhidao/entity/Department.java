package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 科室实体。
 *
 * <p>科室挂在院区编码下（{@code hospital_code}），而不是院区主键：
 * 与院区相关的跨表引用统一使用业务编码，理由同 {@link Hospital}。
 * 该实体只描述持久化数据；启用/停用、重名校验与权限边界由
 * {@code DepartmentService} 与管理端 Controller 负责。
 */
@Data
@TableName("department")
public class Department {

    /** 科室主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属院区编码（跨表引用使用业务编码，与 hospital.hospital_code 对应） */
    private String hospitalCode;

    /** 科室名称（同院区未删除记录内不可重名） */
    private String name;

    /** 科室简介，患者端目录展示用，可为空 */
    private String description;

    /** 科室位置（如“7号楼 2F”），患者端目录展示用，可为空 */
    private String location;

    /** 展示排序值，越小越靠前；列表按 sort_order、id 排序 */
    private Integer sortOrder;

    /** 是否启用；停用后不出现在公开目录，但管理端仍可见 */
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
