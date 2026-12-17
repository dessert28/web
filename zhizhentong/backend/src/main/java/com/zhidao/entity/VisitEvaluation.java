package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 患者就医评价。
 *
 * <p><b>职责</b>：持久化患者对某一次预约就诊的评分与文字反馈，对应
 * {@code visit_evaluation} 表。
 *
 * <p><b>业务边界</b>：一条预约最多一条有效评价（由 Service 层校验）；
 * 医生、院区、科室都从预约单复制，而不是由请求体传入 —— 评价必须描述
 * 这次实际发生的就诊，不能让客户端改写归属。评价人 id 也只来自登录令牌
 * （{@code CurrentUser.id()}），不接受请求参数。
 *
 * <p>本实体仅描述数据，归属 / 状态 / 重复评价等规则属于
 * {@code EvaluationService}。
 */
@Data
@TableName("visit_evaluation")
public class VisitEvaluation {

    /** 主键，数据库自增 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的预约单 id；Service 按此字段保证一单最多一评 */
    private Long bookingId;

    /** 评价人用户 id，来自当前登录身份，不信任请求体 */
    private Long userId;

    /** 本次预约的医生 id；按科室挂号时可为空 */
    private Long doctorId;

    /** 院区编码，创建评价时从预约单复制 */
    private String hospitalCode;

    /** 科室名称，创建评价时从预约单复制 */
    private String department;

    /** 评分，取值 1-5 星 */
    private Integer rating;

    /** 评价正文，选填，最长 1000 字（空串入库前归一为 null） */
    private String content;

    /** 创建时间，由 MyBatis-Plus 自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 更新时间，由 MyBatis-Plus 自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 逻辑删除标记：0 未删除 / 1 已删除 */
    @TableLogic
    private Integer deleted;
}
