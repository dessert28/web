package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.RoleRequest;
import com.zhidao.service.RoleService;
import com.zhidao.vo.RoleView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 管理端 · 角色权限管理接口（{@code /api/admin/roles}）。
 *
 * <p>权限边界：SecurityConfig 对 {@code /api/admin/**} 统一要求 ADMIN，
 * 未登录返回 401、非管理员返回 403；Controller 不再重复鉴权。
 * 所有 JSON 请求体均由 {@code @Valid} 做 Bean Validation，业务规则与异常码由
 * {@link RoleService} 统一处理（40000 参数/内置保护、40400 不存在、40900 编码冲突）。
 */
@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
public class AdminRoleController {

    private final RoleService roleService;

    /**
     * 分页查询角色列表（需 ADMIN）。
     *
     * @param keyword 角色编码或名称关键词，选填
     * @param page    页码，默认 1（Service 收敛为 >=1）
     * @param size    每页条数，默认 20（Service 收敛为 1-100）
     * @return 统一响应体，data 为角色分页结果 {@link PageResult}
     */
    @GetMapping
    public ApiResult<PageResult<RoleView>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(roleService.page(keyword, page, size));
    }

    /**
     * 新建角色（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验：code 必填且为 2-20 位大写字母/下划线，name 必填最长 64 位。
     * 编码重复返回 409（业务码 40900）。
     *
     * @param req 角色创建请求体
     * @return 统一响应体，data 为 {@code {"id": 新角色主键}}
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody RoleRequest req) {
        Long id = roleService.create(req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 更新角色（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验；服务层仅更新 name/description/permissions/enabled，
     * 请求体中的 code 被忽略（角色编码创建后不可修改）。角色不存在返回 404（40400），
     * 参数非法返回 400（40000）。
     *
     * @param id  角色主键
     * @param req 角色更新请求体
     * @return 空数据成功响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody RoleRequest req) {
        roleService.update(id, req);
        return ApiResult.ok();
    }

    /**
     * 删除角色（需 ADMIN，逻辑删除）。
     *
     * <p>内置角色 PATIENT / DOCTOR / ADMIN 禁止删除，返回 400（业务码 40000）；
     * 角色不存在返回 404（40400）。
     *
     * @param id 角色主键
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        roleService.delete(id);
        return ApiResult.ok();
    }
}
