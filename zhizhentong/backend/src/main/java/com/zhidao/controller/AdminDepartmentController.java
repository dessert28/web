package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DepartmentRequest;
import com.zhidao.service.DepartmentService;
import com.zhidao.vo.AdminDepartmentView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理端 · 科室维护接口。
 *
 * <p>权限：类级路径位于 {@code /api/admin/**}，由 SecurityConfig 统一要求
 * ADMIN 角色；未登录返回 401，非管理员返回 403。该 Controller 只负责 HTTP
 * 参数绑定与响应包装，业务校验与逻辑删除在 {@link DepartmentService}。
 */
@RestController
@RequestMapping("/api/admin/departments")
@RequiredArgsConstructor
public class AdminDepartmentController {

    private final DepartmentService departmentService;

    /**
     * 分页查询科室（含停用）。
     *
     * <p>权限：ADMIN。可按院区编码、名称关键词过滤；
     * 按 hospitalCode、sortOrder、id 排序，page 从 1 开始，size 上限 100。
     *
     * @param hospitalCode 可选院区编码
     * @param keyword      可选科室名称关键词
     * @param page         页码，默认 1
     * @param size         每页条数，默认 20
     * @return 分页科室视图（含院区名称）
     */
    @GetMapping
    public ApiResult<PageResult<AdminDepartmentView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(departmentService.page(hospitalCode, keyword, page, size));
    }

    /**
     * 新建科室。
     *
     * <p>权限：ADMIN。请求体经 {@code @Valid} 校验（院区编码、名称必填等）。
     * 院区不存在返回 40000，同院区未删除同名科室返回 40900。
     *
     * @param req 科室创建请求
     * @return 新科室 id（统一包装在 {@code data.id}）
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody DepartmentRequest req) {
        Long id = departmentService.create(req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 更新科室。
     *
     * <p>权限：ADMIN。请求体经 {@code @Valid} 校验；科室不存在返回 40400，
     * 院区不存在返回 40000，同院区重名返回 40900。
     *
     * @param id  科室 id
     * @param req 科室更新请求
     * @return 空响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody DepartmentRequest req) {
        departmentService.update(id, req);
        return ApiResult.ok();
    }

    /**
     * 逻辑删除科室。
     *
     * <p>权限：ADMIN。MyBatis-Plus {@code @TableLogic} 将 deleted 置 1；
     * 科室不存在返回 40400。不级联删除医生资料。
     *
     * @param id 科室 id
     * @return 空响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        departmentService.delete(id);
        return ApiResult.ok();
    }
}
