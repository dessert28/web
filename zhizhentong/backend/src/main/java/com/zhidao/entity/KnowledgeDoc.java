package com.zhidao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 院方知识库文档。
 *
 * <p>与静态基线知识库（{@code kb-docs.json}）共同构成导诊 RAG 检索语料，
 * 区别在于本表由院方管理员通过运营后台实时维护、按院区/科室定向并支持时效管理。
 * 文档类型除就诊须知/科室介绍/检查须知/用药指导外，新增 {@code DISEASE}
 * 用于导诊疾病库（疾病知识文档），由管理端创建、筛选并参与检索。
 */
@Data
@TableName("knowledge_doc")
public class KnowledgeDoc {

    /** 文档类型：就诊须知 */
    public static final String TYPE_NOTICE = "NOTICE";

    /** 文档类型：科室介绍 */
    public static final String TYPE_DEPARTMENT_INTRO = "DEPARTMENT_INTRO";

    /** 文档类型：检查须知 */
    public static final String TYPE_EXAM_GUIDE = "EXAM_GUIDE";

    /** 文档类型：用药指导 */
    public static final String TYPE_MEDICATION_GUIDE = "MEDICATION_GUIDE";

    /** 文档类型：疾病知识（导诊疾病库） */
    public static final String TYPE_DISEASE = "DISEASE";

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_EXPIRED = "EXPIRED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    /** NOTICE / DEPARTMENT_INTRO / EXAM_GUIDE / MEDICATION_GUIDE / DISEASE */
    private String docType;

    /** 院区编码；为空表示全院通用 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String hospitalCode;

    /** 科室名称；为空表示不限定科室 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String department;

    private String content;

    /** ACTIVE / DRAFT / EXPIRED */
    private String status;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate effectiveFrom;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate expireAt;

    private Integer chunkCount;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime indexedAt;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableLogic
    private Integer deleted;
}
