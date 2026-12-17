package com.zhidao.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 管理端新增 / 修改院内公共资源的请求体。
 *
 * <p><b>职责</b>：承载公共资源的可编辑字段。管理端接口受
 * {@code /api/admin/** -> hasRole("ADMIN")} 保护。
 *
 * <p><b>校验约定</b>：标题与资源类型由 Bean Validation 保证非空；
 * 院区编码非空及内容 trim 由 Service 再做一层校验，失败统一抛 40001。
 * {@code enabled} 为 null 时：新增默认启用，修改保留原状态。
 */
public record ResourceRequest(

        /** 所属院区编码，最长 32 位；实际非空校验在 Service（空值抛 40001） */
        @Size(max = 32, message = "院区编码最长 32 位")
        String hospitalCode,

        /** 资源标题，必填，最长 200 位 */
        @NotBlank(message = "资源标题不能为空")
        @Size(max = 200, message = "资源标题最长 200 位")
        String title,

        /** 资源类型，必填，最长 32 位；入库前 trim 并转大写 */
        @NotBlank(message = "资源类型不能为空")
        @Size(max = 32, message = "资源类型最长 32 位")
        String resourceType,

        /** 资源简介，选填，最长 1000 位 */
        @Size(max = 1000, message = "资源简介最长 1000 位")
        String description,

        /** 跳转链接，选填，最长 500 位；空串入库前归一为 null */
        @Size(max = 500, message = "链接最长 500 位")
        String url,

        /** 是否启用；null 在新增时视为 true，在更新时保持原值 */
        Boolean enabled
) {
}
