package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.common.PageResult;
import com.zhidao.dto.GuidanceRuleRequest;
import com.zhidao.service.GuidanceRuleService;
import com.zhidao.vo.GuidanceRuleView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 管理端 · 导诊规则配置。
 *
 * <p>维护三类运行时规则：急症红线（RED_FLAG）、分诊科室（DEPARTMENT）、
 * 安全审查（SAFETY）。路径位于 {@code /api/admin/**}，由 SecurityConfig
 * 统一要求 ADMIN；患者/医生访问 403，未登录 401。
 *
 * <p>新增/修改/删除规则后 Service 会立即重建内存规则快照，无需重启；
 * {@code POST /refresh} 用于手动强制重载并返回当前各类规则数量。
 */
@RestController
@RequestMapping("/api/admin/guidance-rules")
@RequiredArgsConstructor
public class AdminGuidanceRuleController {

    private final GuidanceRuleService ruleService;

    /**
     * 分页查询规则，可按规则类型与关键词筛选。
     *
     * @param ruleType 可选：RED_FLAG / DEPARTMENT / SAFETY
     * @param keyword  可选：匹配编码、名称或说明
     * @param page     页码，默认 1
     * @param size     每页条数，默认 20，最大 100
     * @return 规则分页结果
     */
    @GetMapping
    public ApiResult<PageResult<GuidanceRuleView>> page(
            @RequestParam(required = false) String ruleType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return ApiResult.ok(ruleService.page(ruleType, keyword, page, size));
    }

    /**
     * 新增一条导诊规则；保存前会校验正则语法与类型必填字段，并立即热更新运行时规则。
     *
     * @param request 规则内容
     * @return 新规则 id
     */
    @PostMapping
    public ApiResult<Map<String, Object>> create(@Valid @RequestBody GuidanceRuleRequest request) {
        long id = ruleService.create(request);
        return ApiResult.ok(Map.of("id", id));
    }

    /**
     * 修改一条导诊规则（规则编码保持原值，其他字段整体替换）。
     *
     * @param id      规则主键
     * @param request 规则内容
     * @return 空成功响应
     */
    @PutMapping("/{id}")
    public ApiResult<Void> update(@PathVariable long id,
                                  @Valid @RequestBody GuidanceRuleRequest request) {
        ruleService.update(id, request);
        return ApiResult.ok();
    }

    /**
     * 逻辑删除一条导诊规则，删除后该规则立即不再参与运行时匹配。
     *
     * @param id 规则主键
     * @return 空成功响应
     */
    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        ruleService.delete(id);
        return ApiResult.ok();
    }

    /**
     * 手动从数据库重载运行时规则快照（用于排查或批量导入后刷新）。
     *
     * @return 当前各类规则数量：redFlags / departmentRules / safetyRules
     */
    @PostMapping("/refresh")
    public ApiResult<Map<String, Object>> refresh() {
        ruleService.refresh();
        return ApiResult.ok(ruleService.counts());
    }
}
