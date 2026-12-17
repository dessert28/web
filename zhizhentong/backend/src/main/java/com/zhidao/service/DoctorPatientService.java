package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.MedicalRecordMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.DoctorBookingView;
import com.zhidao.vo.DoctorPatientView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 医生工作台的患者列表。
 *
 * <p>这与 {@code /api/doctor/brief/**} 是<b>两条不同的路</b>：
 * <ul>
 *   <li>brief 是一次性 token 的免登录链接，给"医生在自己电脑上快速看一眼
 *       预问诊摘要"用，范围极小、会过期</li>
 *   <li>这里需要医生账号（JWT + ROLE_DOCTOR），能看名下患者的档案、
 *       过敏史、用药与最近就诊记录</li>
 * </ul>
 * 两套契约不能合并：brief 一旦要求登录，微信里点链接的医生就打不开；
 * 这里一旦允许免登录，任何拿到链接的人都能翻患者档案。
 *
 * <p><b>为什么按"全部 PATIENT"而不是按"我的患者"</b>：
 * 课设阶段没有建立医生-患者归属关系（没有科室排班、没有接诊表），
 * 硬造一个归属字段会让数据变成假的。当前口径是"医生可以检索全院患者"，
 * 并在类注释里写明这是课设边界；真实上线必须补接诊关系，
 * 否则违反最小必要原则。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorPatientService {

    private static final String PATIENT = "PATIENT";
    private static final long MAX_PAGE_SIZE = 100;
    private static final int RECENT_LIMIT = 10;
    private static final Set<String> BOOKING_STATUSES = Set.of(
            BookingOrder.STATUS_CREATED, BookingOrder.STATUS_CONFIRMED,
            BookingOrder.STATUS_COMPLETED, BookingOrder.STATUS_CANCELLED);
    private static final Set<String> DOCTOR_CHANGEABLE_STATUSES = Set.of(
            BookingOrder.STATUS_CONFIRMED, BookingOrder.STATUS_COMPLETED, BookingOrder.STATUS_CANCELLED);

    private final SysUserMapper userMapper;
    private final MedicalRecordMapper recordMapper;
    private final BookingOrderMapper bookingMapper;

    /** 复用患者侧服务做档案 JSON 解析与年龄推算，避免两套口径各算一遍 */
    private final PatientService patientService;

    /** 预约状态流转复用患者侧状态机，医生端只增加患者身份校验 */
    private final BookingService bookingService;

    public PageResult<DoctorPatientView> page(String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<SysUser> qw = new LambdaQueryWrapper<SysUser>()
                .select(SysUser::getId, SysUser::getUsername, SysUser::getDisplayName)
                .eq(SysUser::getRole, PATIENT);

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(SysUser::getDisplayName, kw)
                    .or().like(SysUser::getUsername, kw));
        }
        qw.orderByDesc(SysUser::getId);

        Page<SysUser> result = userMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<DoctorPatientView> records = result.getRecords().stream()
                // 列表不带病历与预约：那是详情页的事，一页 20 个患者
                // 各带 10 条记录会让一次翻页变成 200 条数据
                .map(u -> build(u, null, null))
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    public DoctorPatientView detail(long userId) {
        SysUser u = userMapper.selectById(userId);
        // 不是 PATIENT 也按 404 处理，不返回 403：
        // 403 会告诉调用方"这个 id 存在，只是角色不对"，
        // 医生端不该有枚举管理员账号的入口
        if (u == null || !PATIENT.equals(u.getRole())) {
            throw new BizException(40401, "患者不存在");
        }

        List<DoctorPatientView.RecordItem> records = recordMapper.selectList(
                        new LambdaQueryWrapper<MedicalRecord>()
                                .eq(MedicalRecord::getUserId, userId)
                                .orderByDesc(MedicalRecord::getVisitDate)
                                .orderByDesc(MedicalRecord::getId)
                                .last("LIMIT " + RECENT_LIMIT))
                .stream()
                .map(r -> new DoctorPatientView.RecordItem(r.getId(), r.getVisitDate(),
                        r.getHospitalCode(), r.getDepartment(), r.getDiagnosisBrief()))
                .toList();

        List<DoctorPatientView.BookingItem> bookings = bookingMapper.selectList(
                        new LambdaQueryWrapper<BookingOrder>()
                                .eq(BookingOrder::getUserId, userId)
                                .orderByDesc(BookingOrder::getVisitTime)
                                .orderByDesc(BookingOrder::getId)
                                .last("LIMIT " + RECENT_LIMIT))
                .stream()
                .map(b -> new DoctorPatientView.BookingItem(b.getId(), b.getVisitTime(),
                        b.getDepartment(), b.getStatus()))
                .toList();

        return build(u, records, bookings);
    }

    /**
     * 分页查询指定患者的全部预约记录（医生端「查看全部」与管理操作使用）。
     *
     * <p>与详情里的最近 10 条不同，该接口支持按预约状态筛选与分页，
     * 便于医生查看患者完整预约历史。userId 必须对应 PATIENT，否则 40401。
     *
     * @param userId 目标患者 sys_user.id
     * @param status 可选预约状态筛选：CREATED / CONFIRMED / COMPLETED / CANCELLED
     * @param page   页码，从 1 开始
     * @param size   每页条数，收敛到 1..100
     * @return 按就诊时间倒序的预约分页结果
     */
    public PageResult<DoctorBookingView> bookings(long userId, String status, long page, long size) {
        requirePatient(userId);
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        LambdaQueryWrapper<BookingOrder> qw = new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, userId);
        if (StringUtils.hasText(status)) {
            qw.eq(BookingOrder::getStatus, normalizeBookingStatus(status));
        }
        qw.orderByDesc(BookingOrder::getVisitTime).orderByDesc(BookingOrder::getId);

        Page<BookingOrder> result = bookingMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<DoctorBookingView> records = result.getRecords().stream()
                .map(this::toBookingView)
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    /**
     * 医生/管理员变更患者预约状态（确认 / 完成 / 取消）。
     *
     * <p>先校验路径中的 userId 是合法患者，再把患者 id 交给
     * {@link BookingService#changeStatus(long, long, String)} 做归属与状态机校验：
     * 预约不存在或不属于该患者返回 40400，非法迁移返回 40901，
     * 取消时院方失败返回 40902。医生端不接受任意目标状态。
     *
     * @param userId     目标患者 sys_user.id
     * @param bookingId  预约单 id
     * @param targetStatus 目标状态，只能是 CONFIRMED / COMPLETED / CANCELLED
     * @return 更新后的预约单
     */
    public BookingOrder changeBookingStatus(long userId, long bookingId, String targetStatus) {
        requirePatient(userId);
        String normalized = normalizeBookingStatus(targetStatus);
        if (!DOCTOR_CHANGEABLE_STATUSES.contains(normalized)) {
            throw new BizException(40000, "目标状态只能是 CONFIRMED / COMPLETED / CANCELLED");
        }
        return bookingService.changeStatus(userId, bookingId, normalized);
    }

    /* ============================ 内部 ============================ */

    /** 校验目标用户存在且角色为 PATIENT，否则 40401 */
    private void requirePatient(long userId) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            throw new BizException(40401, "患者不存在");
        }
    }

    /** 归一化并校验预约状态，非法值返回 40000 */
    private String normalizeBookingStatus(String raw) {
        String status = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!BOOKING_STATUSES.contains(status)) {
            throw new BizException(40000, "预约状态只能是 CREATED / CONFIRMED / COMPLETED / CANCELLED");
        }
        return status;
    }

    /** 预约实体转医生端完整预约视图 */
    private DoctorBookingView toBookingView(BookingOrder b) {
        return new DoctorBookingView(
                b.getId(),
                b.getHospitalCode(),
                b.getDepartment(),
                b.getVisitTime(),
                b.getStatus(),
                b.getDoctorId(),
                b.getDoctorName(),
                b.getRemark(),
                b.getExternalOrderNo(),
                b.getCheckinAt(),
                b.getCreatedAt());
    }

    /**
     * 组装视图。
     *
     * <p>逐患者查询档案与计数（一页 20 条 = 60 次小查询）。
     * 课设数据量下这是最直白的写法；真要优化，正确方向是把
     * 计数改成一次 {@code GROUP BY user_id}，而不是给这三次查询加缓存 ——
     * 缓存只会把"数字不实时"变成一个新的问题。
     */
    private DoctorPatientView build(SysUser u, List<DoctorPatientView.RecordItem> records,
                                    List<DoctorPatientView.BookingItem> bookings) {
        long userId = u.getId();
        PatientProfile p = patientService.getProfile(userId);

        Long recordCount = recordMapper.selectCount(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getUserId, userId));
        Long bookingCount = bookingMapper.selectCount(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, userId));

        MedicalRecord last = recordMapper.selectOne(new LambdaQueryWrapper<MedicalRecord>()
                .eq(MedicalRecord::getUserId, userId)
                .orderByDesc(MedicalRecord::getVisitDate)
                .orderByDesc(MedicalRecord::getId)
                .last("LIMIT 1"));
        LocalDate lastVisitDate = last == null ? null : last.getVisitDate();

        return new DoctorPatientView(
                userId,
                u.getDisplayName(),
                p.getGender(),
                patientService.ageOf(p),
                // 解析失败返回空数组而不是抛异常：某条脏数据
                // 不该让整个患者列表 500（同 PatientService.parseJsonList）
                patientService.parseJsonList(p.getAllergyJson()),
                patientService.parseJsonList(p.getChronicJson()),
                patientService.parseJsonList(p.getMedicationJson()),
                recordCount == null ? 0 : recordCount,
                bookingCount == null ? 0 : bookingCount,
                lastVisitDate,
                records,
                bookings);
    }
}
