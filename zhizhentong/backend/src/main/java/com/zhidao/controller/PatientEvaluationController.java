package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.EvaluationRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.EvaluationService;
import com.zhidao.vo.DoctorEvaluationView;
import com.zhidao.vo.EvaluationView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 患者端 · 就医评价接口。
 *
 * <p><b>权限边界</b>：挂在 {@code /api/patient/evaluations} 下，按
 * {@code SecurityConfig} 默认策略要求登录（不额外限定角色）。当前用户 id
 * 一律通过 {@link CurrentUser#id()} 从 JWT 获取，绝不从请求参数读取，
 * 防止越权查看或评价他人预约。
 *
 * <p><b>响应约定</b>：统一返回 {@code ApiResult}；列表直接返回数组，
 * 创建返回 {@code {id}}。业务校验失败由 Service 抛 {@code BizException}，
 * 经全局异常处理器映射为 400 / 404 / 409。
 */
@RestController
@RequestMapping("/api/patient/evaluations")
@RequiredArgsConstructor
public class PatientEvaluationController {

    /** 就医评价业务服务 */
    private final EvaluationService evaluationService;

    /**
     * 查询当前登录患者自己的评价列表。
     *
     * <p>需要登录；只返回 {@code userId = 当前用户} 的评价，按最新在前。
     *
     * @return 当前用户的评价列表（无评价时为空数组）
     */
    @GetMapping
    public ApiResult<List<EvaluationView>> list() {
        return ApiResult.ok(evaluationService.listMine(CurrentUser.id()));
    }

    /**
     * 为当前患者的一笔预约创建评价。
     *
     * <p>需要登录；请求体由 {@code @Valid} 校验（预约单号非空、评分 1-5、
     * 正文最长 1000 字，失败返回 400 / 40001）。归属 / 取消状态 / 重复评价
     * 由 Service 校验（40400 / 40000 / 40900）。
     *
     * @param req 评价请求体
     * @return 新建评价 id（{@code {"id": ...}}）
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody EvaluationRequest req) {
        Long id = evaluationService.create(CurrentUser.id(), req);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 查询某位医生的评价列表与平均分汇总。
     *
     * <p>需要登录（当前挂在患者端前缀下）；不按当前用户过滤，返回该医生
     * 的全部有效评价，供后续医生目录 / 详情页展示使用。
     *
     * @param doctorId 医生 id（路径参数）
     * @return 评价列表、平均分与条数
     */
    @GetMapping("/by-doctor/{doctorId}")
    public ApiResult<DoctorEvaluationView> byDoctor(@PathVariable long doctorId) {
        return ApiResult.ok(evaluationService.listByDoctor(doctorId));
    }
}
