package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.WeeklyReportRequest;
import com.zhidao.entity.WeeklyReport;
import com.zhidao.mapper.WeeklyReportMapper;
import com.zhidao.vo.WeeklyReportView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 医院周报服务，管理端与公开列表共用。
 *
 * <p>权限与过滤边界：管理端接口 {@code /api/admin/weekly-reports} 由 SecurityConfig
 * 统一要求 ADMIN，可查询全部状态；公开接口 {@code GET /api/weekly-reports} 为 permitAll，
 * 只返回 {@code PUBLISHED}，草稿与已提交未发布的周报永远不会被匿名/患者端看到。
 * 状态流转通过更新请求直接完成（PUT status=PUBLISHED 即发布）。
 *
 * <p>业务异常码：40000 日期顺序/状态非法/必填为空、40400 周报不存在；
 * 删除采用逻辑删除。写操作均标注 {@code @Transactional}，校验异常会触发回滚。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyReportService {

    private static final Set<String> STATUSES = Set.of(
            WeeklyReport.STATUS_DRAFT, WeeklyReport.STATUS_SUBMITTED, WeeklyReport.STATUS_PUBLISHED);

    private static final long MAX_PAGE_SIZE = 100;

    private final WeeklyReportMapper weeklyReportMapper;

    /* ============================ 管理端 ============================ */

    /**
     * 管理端分页查询周报（可看到 DRAFT / SUBMITTED / PUBLISHED 全部状态）。
     *
     * <p>筛选条件：hospitalCode 精确匹配院区（空白忽略）；status 若非空先归一为大写并校验
     * 必须属于三种合法状态，否则抛 40000；keyword 对标题或正文做模糊匹配（OR 用括号包裹）。
     * 结果按 weekStart 倒序、id 倒序排列。page/size 收敛到合法范围（page≥1，size 1-100）。
     *
     * @param hospitalCode 院区编码，可为 null/空白
     * @param status       状态过滤，可为 null/空白；非法状态抛 40000
     * @param keyword      标题/正文关键词，可为 null/空白
     * @param page         页码，从 1 开始
     * @param size         每页条数，最大 100
     * @return 分页后的周报视图
     */
    public PageResult<WeeklyReportView> page(String hospitalCode, String status,
                                             String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<WeeklyReport> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(WeeklyReport::getHospitalCode, hospitalCode.trim());
        }
        if (StringUtils.hasText(status)) {
            qw.eq(WeeklyReport::getStatus, normalizeStatus(status));
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(WeeklyReport::getTitle, kw)
                    .or().like(WeeklyReport::getContent, kw));
        }
        qw.orderByDesc(WeeklyReport::getWeekStart).orderByDesc(WeeklyReport::getId);

        Page<WeeklyReport> result = weeklyReportMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<WeeklyReportView> records = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 新建周报。
     *
     * <p>校验：weekStart/weekEnd 必填且 weekEnd 不能早于 weekStart（否则 40000）；
     * 标题必填且最长 200 位，正文必填；status 为空默认 DRAFT，否则必须为
     * DRAFT / SUBMITTED / PUBLISHED（统一转大写，非法抛 40000）。
     * hospitalCode/submitter 空白串归一为 null。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param req 周报创建请求
     * @return 新周报主键 id
     */
    @Transactional
    public Long create(WeeklyReportRequest req) {
        validateWeek(req.weekStart(), req.weekEnd());
        WeeklyReport report = new WeeklyReport();
        report.setHospitalCode(trimToNull(req.hospitalCode()));
        report.setTitle(requireText(req.title(), "周报标题不能为空", 200));
        report.setWeekStart(req.weekStart());
        report.setWeekEnd(req.weekEnd());
        report.setContent(requireText(req.content(), "周报正文不能为空", Integer.MAX_VALUE));
        report.setSubmitter(trimToNull(req.submitter()));
        report.setStatus(StringUtils.hasText(req.status())
                ? normalizeStatus(req.status())
                : WeeklyReport.STATUS_DRAFT);
        weeklyReportMapper.insert(report);
        return report.getId();
    }

    /**
     * 更新周报（同时负责状态流转，传 status=PUBLISHED 即发布）。
     *
     * <p>周报不存在抛 40400；日期顺序非法、标题/正文为空抛 40000。
     * 未传 status（null/空白）时保留原状态，避免只改正文就把已发布周报退回草稿；
     * 传了 status 则归一为大写并校验必须属于 DRAFT / SUBMITTED / PUBLISHED。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id  周报主键
     * @param req 周报更新请求
     */
    @Transactional
    public void update(long id, WeeklyReportRequest req) {
        WeeklyReport report = requireReport(id);
        validateWeek(req.weekStart(), req.weekEnd());

        report.setHospitalCode(trimToNull(req.hospitalCode()));
        report.setTitle(requireText(req.title(), "周报标题不能为空", 200));
        report.setWeekStart(req.weekStart());
        report.setWeekEnd(req.weekEnd());
        report.setContent(requireText(req.content(), "周报正文不能为空", Integer.MAX_VALUE));
        report.setSubmitter(trimToNull(req.submitter()));
        // 未传 status 时保留原状态，避免只改正文就把已发布周报退回草稿
        if (StringUtils.hasText(req.status())) {
            report.setStatus(normalizeStatus(req.status()));
        }
        weeklyReportMapper.updateById(report);
    }

    /**
     * 逻辑删除周报。
     *
     * <p>周报不存在抛 40400；删除由 MyBatis-Plus 逻辑删除插件把 deleted 置 1，
     * 之后管理端与公开列表均自动排除该记录。
     *
     * <p>事务：方法标注 {@code @Transactional}，失败回滚。
     *
     * @param id 周报主键
     */
    @Transactional
    public void delete(long id) {
        requireReport(id);
        weeklyReportMapper.deleteById(id);
    }

    /* ============================ 公开 ============================ */

    /**
     * 公开列表：只返回已发布（PUBLISHED）周报，按周起始日期倒序、id 倒序。
     *
     * <p>这是匿名/患者端唯一能看到的周报列表：固定追加 {@code status = PUBLISHED}
     * 条件，草稿与已提交记录不会返回；逻辑删除记录由插件自动过滤。
     * hospitalCode 可选，传了则精确匹配院区；limit 收敛到 1-100（默认调用方传 20）。
     * 查询不加事务。
     *
     * @param hospitalCode 院区编码，可为 null/空白
     * @param limit        最多返回条数（收敛到 1-100）
     * @return 已发布周报视图列表
     */
    public List<WeeklyReportView> listPublished(String hospitalCode, int limit) {
        long safeLimit = Math.min(MAX_PAGE_SIZE, Math.max(1L, limit));
        LambdaQueryWrapper<WeeklyReport> qw = new LambdaQueryWrapper<WeeklyReport>()
                .eq(WeeklyReport::getStatus, WeeklyReport.STATUS_PUBLISHED);
        if (StringUtils.hasText(hospitalCode)) {
            qw.eq(WeeklyReport::getHospitalCode, hospitalCode.trim());
        }
        qw.orderByDesc(WeeklyReport::getWeekStart).orderByDesc(WeeklyReport::getId);

        // 复用分页插件取前 safeLimit 条，避免手写 LIMIT 在 H2/MySQL 的方言差异
        Page<WeeklyReport> result = weeklyReportMapper.selectPage(new Page<>(1, safeLimit), qw);
        return result.getRecords().stream().map(this::toView).toList();
    }

    /* ============================ 内部 ============================ */

    private WeeklyReport requireReport(long id) {
        WeeklyReport report = weeklyReportMapper.selectById(id);
        if (report == null) {
            throw new BizException(40400, "周报不存在");
        }
        return report;
    }

    private void validateWeek(LocalDate weekStart, LocalDate weekEnd) {
        if (weekStart == null || weekEnd == null) {
            throw new BizException(40000, "周开始日期与结束日期不能为空");
        }
        if (weekEnd.isBefore(weekStart)) {
            throw new BizException(40000, "周结束日期不能早于开始日期");
        }
    }

    private String normalizeStatus(String raw) {
        String status = raw.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw new BizException(40000, "周报状态只能是 DRAFT / SUBMITTED / PUBLISHED");
        }
        return status;
    }

    private String requireText(String raw, String message, int maxLength) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            throw new BizException(40000, message);
        }
        if (text.length() > maxLength) {
            throw new BizException(40000, "内容过长");
        }
        return text;
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private WeeklyReportView toView(WeeklyReport r) {
        return new WeeklyReportView(r.getId(), r.getHospitalCode(), r.getTitle(),
                r.getWeekStart(), r.getWeekEnd(), r.getContent(), r.getSubmitter(),
                r.getStatus(), r.getCreatedAt(), r.getUpdatedAt());
    }
}
