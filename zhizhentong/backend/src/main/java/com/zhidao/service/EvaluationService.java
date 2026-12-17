package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.EvaluationRequest;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.VisitEvaluation;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.VisitEvaluationMapper;
import com.zhidao.vo.DoctorEvaluationView;
import com.zhidao.vo.EvaluationView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * 患者就医评价服务。
 *
 * <p><b>职责</b>：提供患者本人评价列表、创建评价，以及按医生汇总评价
 * 与平均分的能力。
 *
 * <p><b>业务边界</b>：归属校验以预约单为锚点 —— 只有预约单本人、且预约
 * 未被取消、且该预约尚未评价，才能写评价。医生 / 院区 / 科室从预约单
 * 复制，不信任请求体里的同名字段；用户身份由 Controller 从
 * {@code CurrentUser.id()} 传入，本服务不接受客户端声明的 userId。
 *
 * <p><b>异常码约定</b>：40400 预约不存在 / 非本人；40000 已取消不能评价；
 * 40900 重复评价。均由 {@code GlobalExceptionHandler} 映射为对应 HTTP 状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EvaluationService {

    /** 就医评价数据访问 */
    private final VisitEvaluationMapper evaluationMapper;

    /** 预约单数据访问，用于校验归属、状态并复制院区 / 科室 / 医生 */
    private final BookingOrderMapper bookingMapper;

    /**
     * 查询当前患者的评价列表，最新的在前。
     *
     * <p>只读查询，不加事务；userId 必须由调用方从登录令牌取得。
     *
     * @param userId 当前登录用户 id
     * @return 该用户的评价视图列表；无评价时返回空列表
     */
    public List<EvaluationView> listMine(long userId) {
        return evaluationMapper.selectList(new LambdaQueryWrapper<VisitEvaluation>()
                        .eq(VisitEvaluation::getUserId, userId)
                        .orderByDesc(VisitEvaluation::getId))
                .stream()
                .map(this::toView)
                .toList();
    }

    /**
     * 为当前患者的一笔预约创建评价。
     *
     * <p><b>校验顺序</b>：先确认预约存在且属于本人（40400），再拒绝已取消
     * 的预约（40000），最后检查是否已评价（40900）。顺序很重要：反过来会让
     * “别人的预约”通过报错差异泄露是否已评价。
     *
     * <p><b>事务</b>：查询校验与插入在同一事务内执行。当前表没有为
     * {@code booking_id} 建唯一索引，极端并发下仍可能产生重复评价；本方法
     * 负责的是常规路径下的业务校验。
     *
     * @param userId 当前登录用户 id，来自 JWT
     * @param req    评价请求（预约单号、1-5 星评分、可选正文）
     * @return 新建评价的主键 id
     * @throws BizException 40400 预约不存在或不属于当前用户；
     *                      40000 预约已取消；40900 该预约已评价
     */
    @Transactional
    public Long create(long userId, EvaluationRequest req) {
        BookingOrder booking = bookingMapper.selectById(req.bookingId());
        // 预约不存在与“不是我的预约”返回同一错误，避免探测他人预约是否存在
        if (booking == null || !Objects.equals(booking.getUserId(), userId)) {
            throw new BizException(40400, "预约不存在");
        }
        if (BookingOrder.STATUS_CANCELLED.equals(booking.getStatus())) {
            throw new BizException(40000, "已取消的预约不能评价");
        }

        // 逻辑删除由 MyBatis-Plus 自动追加 deleted=0，只统计有效评价
        Long evaluated = evaluationMapper.selectCount(new LambdaQueryWrapper<VisitEvaluation>()
                .eq(VisitEvaluation::getBookingId, booking.getId()));
        if (evaluated != null && evaluated > 0) {
            throw new BizException(40900, "该预约已评价，不能重复评价");
        }

        VisitEvaluation e = new VisitEvaluation();
        e.setBookingId(booking.getId());
        e.setUserId(userId);
        // 医生来自预约单 doctor_id 列（可能为空，如按科室挂号）
        e.setDoctorId(doctorIdOf(booking.getId()));
        e.setHospitalCode(booking.getHospitalCode());
        e.setDepartment(booking.getDepartment());
        e.setRating(req.rating());
        // 空白正文归一为 null，避免数据库里出现无意义的空串
        e.setContent(StringUtils.hasText(req.content()) ? req.content().trim() : null);
        evaluationMapper.insert(e);
        log.info("患者提交就医评价 id={} bookingId={} rating={}", e.getId(), e.getBookingId(), e.getRating());
        return e.getId();
    }

    /**
     * 查询某位医生的评价列表与平均分汇总。
     *
     * <p>只读查询，不加事务。评价按 id 倒序（最新在前）；无评价时平均分为
     * 0.0、条数为 0，避免调用方处理 null。供医生目录 / 详情页后续使用。
     *
     * @param doctorId 医生 id
     * @return 评价列表、平均分（两位小数）与评价条数
     */
    public DoctorEvaluationView listByDoctor(long doctorId) {
        List<VisitEvaluation> rows = evaluationMapper.selectList(new LambdaQueryWrapper<VisitEvaluation>()
                .eq(VisitEvaluation::getDoctorId, doctorId)
                .orderByDesc(VisitEvaluation::getId));

        long count = rows.size();
        int sum = rows.stream().mapToInt(r -> r.getRating() == null ? 0 : r.getRating()).sum();
        // 空列表直接返回 0.0；非空时用 BigDecimal 做四舍五入到两位小数
        double average = count == 0
                ? 0.0
                : BigDecimal.valueOf(sum)
                        .divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP)
                        .doubleValue();
        return new DoctorEvaluationView(rows.stream().map(this::toView).toList(), average, count);
    }

    /**
     * 读取预约单关联的医生 id。
     *
     * <p>{@link BookingOrder} 实体未映射 {@code doctor_id} 列，这里直接按列
     * 读取单值，避免为了一列扩大实体改动面；返回非 Number（含 null）时按空处理。
     */
    private Long doctorIdOf(Long bookingId) {
        List<Object> values = bookingMapper.selectObjs(new QueryWrapper<BookingOrder>()
                .select("doctor_id")
                .eq("id", bookingId));
        if (values.isEmpty()) {
            return null;
        }
        Object v = values.get(0);
        return v instanceof Number n ? n.longValue() : null;
    }

    /** 实体 → 视图投影，只暴露接口契约需要的字段 */
    private EvaluationView toView(VisitEvaluation e) {
        return new EvaluationView(
                e.getId(), e.getBookingId(), e.getDoctorId(), e.getHospitalCode(),
                e.getDepartment(), e.getRating(), e.getContent(), e.getCreatedAt());
    }
}
