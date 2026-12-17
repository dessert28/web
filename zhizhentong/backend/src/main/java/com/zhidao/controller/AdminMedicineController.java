package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.MedicineRequest;
import com.zhidao.service.MedicineService;
import com.zhidao.vo.MedicineView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 管理端 · 药品数据维护接口（{@code /api/admin/medicines}）。
 *
 * <p>权限边界：SecurityConfig 对 {@code /api/admin/**} 统一要求 ADMIN，
 * 未登录 401、非管理员 403。请求体由 {@code @Valid} 校验必填项与非负约束，
 * 业务校验与异常码由 {@link MedicineService} 处理（40000 参数非法、40400 不存在）。
 */
@RestController
@RequestMapping("/api/admin/medicines")
@RequiredArgsConstructor
public class AdminMedicineController {

    private final MedicineService medicineService;

    /**
     * 分页查询药品列表（需 ADMIN，返回启用与停用全部状态）。
     *
     * @param hospitalCode 院区编码精确筛选，选填
     * @param category     分类精确筛选，选填
     * @param keyword      药品名称模糊关键词，选填
     * @param page         页码，默认 1（Service 收敛为 >=1）
     * @param size         每页条数，默认 20（Service 收敛为 1-100）
     * @return 统一响应体，data 为药品分页结果 {@link PageResult}
     */
    @GetMapping
    public ApiResult<PageResult<MedicineView>> page(
            @RequestParam(required = false) String hospitalCode,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(medicineService.page(hospitalCode, category, keyword, page, size));
    }

    /**
     * 新建药品（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验：name 必填最长 128 位，stock/price/usageCount 不得为负。
     *
     * @param req 药品创建请求体
     * @return 统一响应体，data 为 {@code {"id": 新药品主键}}
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody MedicineRequest req) {
        Long id = medicineService.create(req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 更新药品（需 ADMIN）。
     *
     * <p>入参经 {@code @Valid} 校验；药品不存在返回 404（40400），
     * 参数非法（名称为空、数值为负等）返回 400（40000）。
     *
     * @param id  药品主键
     * @param req 药品更新请求体
     * @return 空数据成功响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody MedicineRequest req) {
        medicineService.update(id, req);
        return ApiResult.ok();
    }

    /**
     * 删除药品（需 ADMIN，逻辑删除）。
     *
     * <p>药品不存在返回 404（40400）；逻辑删除后分页与药品统计自动排除该记录。
     *
     * @param id 药品主键
     * @return 空数据成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        medicineService.delete(id);
        return ApiResult.ok();
    }
}
