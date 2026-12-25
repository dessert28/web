package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhidao.common.BizException;
import com.zhidao.common.PageResult;
import com.zhidao.dto.DoctorNoteRequest;
import com.zhidao.entity.AccessAudit;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.AccessAuditMapper;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.MedicalRecordMapper;
import com.zhidao.mapper.SysUserMapper;
import com.zhidao.vo.DoctorBookingView;
import com.zhidao.vo.DoctorPatientView;
import com.zhidao.vo.DoctorQueueItem;
import com.zhidao.vo.DoctorRecordView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 医生工作台的患者列表、详情、今日队列与接诊写回。
 *
 * <p>与参考实现 zhidao 的差异：本仓库 booking_order.doctor_id 引用 doctor.id
 * （doctor.user_id 绑定登录账号），所以当前医生先由 doctor.user_id 反查 doctor.id，
 * 再按 {@code doctor_id = doctor.id} 做 30 天接诊窗口收敛与审计。
 *
 * <p>每一次查阅/拒绝/完成/写记录都写 access_audit：
 * DOCTOR_VIEW / DOCTOR_DENIED / DOCTOR_COMPLETE / DOCTOR_NOTE。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorPatientService {

    private static final String PATIENT = "PATIENT";
    private static final String ROLE_DOCTOR = "ROLE_DOCTOR";
    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    private static final long MAX_PAGE_SIZE = 100;
    private static final int RECENT_LIMIT = 10;
    private static final int WINDOW_DAYS = 30;
    private static final Set<String> BOOKING_STATUSES = Set.of(
            BookingOrder.STATUS_CREATED, BookingOrder.STATUS_CONFIRMED,
            BookingOrder.STATUS_COMPLETED, BookingOrder.STATUS_CANCELLED);
    private static final Set<String> DOCTOR_CHANGEABLE_STATUSES = Set.of(
            BookingOrder.STATUS_CONFIRMED, BookingOrder.STATUS_COMPLETED, BookingOrder.STATUS_CANCELLED);

    private final SysUserMapper userMapper;
    private final MedicalRecordMapper recordMapper;
    private final BookingOrderMapper bookingMapper;
    private final DoctorMapper doctorMapper;
    private final AccessAuditMapper auditMapper;

    /** 复用患者侧服务做档案 JSON 解析与年龄推算，避免两套口径各算一遍 */
    private final PatientService patientService;

    /** 预约状态流转复用患者侧状态机，医生端只增加患者身份校验 */
    private final BookingService bookingService;

    /* ============================ 列表与详情 ============================ */

    public PageResult<DoctorPatientView> page(String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        CallerContext caller = currentCaller();

        LambdaQueryWrapper<SysUser> qw = new LambdaQueryWrapper<SysUser>()
                .select(SysUser::getId, SysUser::getUsername, SysUser::getDisplayName)
                .eq(SysUser::getRole, PATIENT);

        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null) {
                return PageResult.of(List.of(), 0, safePage, safeSize);
            }
            List<Long> authorizedUserIds = authorizedPatientIds(caller.doctorId());
            if (authorizedUserIds.isEmpty()) {
                return PageResult.of(List.of(), 0, safePage, safeSize);
            }
            qw.in(SysUser::getId, authorizedUserIds);
        }

        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(SysUser::getDisplayName, kw)
                    .or().like(SysUser::getUsername, kw));
        }
        qw.orderByDesc(SysUser::getId);

        Page<SysUser> result = userMapper.selectPage(new Page<>(safePage, safeSize), qw);
        List<DoctorPatientView> records = result.getRecords().stream()
                .map(u -> build(u, null, null))
                .toList();
        return PageResult.of(records, result.getTotal(), safePage, safeSize);
    }

    public DoctorPatientView detail(long userId) {
        return detail(userId, null);
    }

    public DoctorPatientView detail(long userId, String clientIp) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            throw new BizException(40401, "患者不存在");
        }

        CallerContext caller = currentCaller();
        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null || !hasActiveWindow(caller.doctorId(), userId)) {
                insertDoctorAudit(caller, userId, AccessAudit.ACTION_DOCTOR_DENIED, List.of(), clientIp);
                throw new BizException(40301, "无权查阅非本人接诊窗口内的患者档案");
            }
        } else if (!caller.isAdmin()) {
            throw new BizException(40301, "无权查阅该患者");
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

        DoctorPatientView view = build(u, records, bookings);
        List<Long> ids = records.stream().map(DoctorPatientView.RecordItem::id).toList();
        insertDoctorAudit(caller, userId, AccessAudit.ACTION_DOCTOR_VIEW, ids, clientIp);
        return view;
    }

    public PageResult<DoctorBookingView> bookings(long userId, String status, long page, long size) {
        requirePatient(userId);
        CallerContext caller = currentCaller();
        requireScopeAccess(caller, userId, null);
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

    public BookingOrder changeBookingStatus(long userId, long bookingId, String targetStatus) {
        requirePatient(userId);
        CallerContext caller = currentCaller();
        requireScopeAccess(caller, userId, null);
        String normalized = normalizeBookingStatus(targetStatus);
        if (!DOCTOR_CHANGEABLE_STATUSES.contains(normalized)) {
            throw new BizException(40000, "目标状态只能是 CONFIRMED / COMPLETED / CANCELLED");
        }
        return bookingService.changeStatus(userId, bookingId, normalized);
    }

    /* ============================ 今日队列与接诊 ============================ */

    public List<DoctorQueueItem> queue(LocalDate date) {
        CallerContext caller = currentCaller();
        LocalDate day = date == null ? LocalDate.now() : date;
        LocalDateTime start = day.atStartOfDay();
        LocalDateTime end = day.plusDays(1).atStartOfDay();

        LambdaQueryWrapper<BookingOrder> qw = new LambdaQueryWrapper<BookingOrder>()
                .ge(BookingOrder::getVisitTime, start)
                .lt(BookingOrder::getVisitTime, end)
                .ne(BookingOrder::getStatus, BookingOrder.STATUS_CANCELLED)
                .orderByAsc(BookingOrder::getVisitTime)
                .orderByAsc(BookingOrder::getId);
        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null) {
                return List.of();
            }
            qw.eq(BookingOrder::getDoctorId, caller.doctorId());
        } else if (!caller.isAdmin()) {
            return List.of();
        }

        List<BookingOrder> orders = bookingMapper.selectList(qw);
        if (orders.isEmpty()) return List.of();
        Set<Long> patientIds = orders.stream().map(BookingOrder::getUserId).collect(Collectors.toSet());
        Map<Long, SysUser> users = new HashMap<>();
        for (SysUser u : userMapper.selectBatchIds(patientIds)) users.put(u.getId(), u);
        return orders.stream().map(o -> {
            SysUser u = users.get(o.getUserId());
            return new DoctorQueueItem(o.getId(), o.getUserId(),
                    u == null ? null : u.getDisplayName(),
                    o.getHospitalCode(), o.getDepartment(), o.getVisitTime(),
                    o.getStatus(), o.getCheckinAt());
        }).toList();
    }

    @Transactional
    public BookingOrder completeVisit(long bookingId, String clientIp) {
        CallerContext caller = currentCaller();
        BookingOrder order = requireOwnedBooking(caller, bookingId, clientIp);
        if (BookingOrder.STATUS_CANCELLED.equals(order.getStatus())
                || BookingOrder.STATUS_COMPLETED.equals(order.getStatus())) {
            throw new BizException(40901, "当前预约状态不能标记为已完成");
        }
        order.setStatus(BookingOrder.STATUS_COMPLETED);
        if (bookingMapper.updateById(order) == 0) {
            throw new BizException(40905, "这张预约单刚刚被其他操作修改过，请刷新后重试。");
        }
        insertDoctorAudit(caller, order.getUserId(), AccessAudit.ACTION_DOCTOR_COMPLETE, List.of(), clientIp);
        return order;
    }

    @Transactional
    public MedicalRecord writeNote(long bookingId, DoctorNoteRequest req, String clientIp) {
        CallerContext caller = currentCaller();
        BookingOrder order = requireOwnedBooking(caller, bookingId, clientIp);
        MedicalRecord record = new MedicalRecord();
        record.setUserId(order.getUserId());
        record.setMemberId(order.getMemberId());
        record.setHospitalCode(order.getHospitalCode());
        record.setVisitDate(order.getVisitTime().toLocalDate());
        record.setDepartment(order.getDepartment());
        record.setDiagnosisBrief(req.diagnosisBrief().trim());
        String note = req.note() == null ? null : req.note().trim();
        record.setOcrText(note == null || note.isEmpty() ? null : note);
        record.setFileName("医生接诊记录");
        record.setSource("DOCTOR");
        recordMapper.insert(record);
        insertDoctorAudit(caller, order.getUserId(), AccessAudit.ACTION_DOCTOR_NOTE,
                List.of(record.getId()), clientIp);
        return record;
    }

    public DoctorRecordView recordDetail(long patientId, long recordId, String clientIp) {
        CallerContext caller = currentCaller();
        SysUser u = userMapper.selectById(patientId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            throw new BizException(40401, "患者不存在");
        }
        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null || !hasActiveWindow(caller.doctorId(), patientId)) {
                insertDoctorAudit(caller, patientId, AccessAudit.ACTION_DOCTOR_DENIED, List.of(), clientIp);
                throw new BizException(40301, "无权查阅非本人接诊窗口内的患者档案");
            }
        } else if (!caller.isAdmin()) {
            throw new BizException(40301, "无权查阅该患者");
        }
        MedicalRecord r = recordMapper.selectById(recordId);
        if (r == null || !r.getUserId().equals(patientId)) {
            throw new BizException(40401, "病历不存在");
        }
        insertDoctorAudit(caller, patientId, AccessAudit.ACTION_DOCTOR_VIEW, List.of(recordId), clientIp);
        return new DoctorRecordView(r.getId(), r.getVisitDate(), r.getHospitalCode(),
                r.getDepartment(), r.getDiagnosisBrief(), r.getOcrText(), r.getFileName(),
                r.getFileSize(), r.getSource(), r.getCreatedAt(), r.getUpdatedAt());
    }

    /** 医生/管理员创建随访等场景复用：校验 30 天接诊窗口。 */
    public void requireDoctorPatientWindow(long patientId) {
        CallerContext caller = currentCaller();
        requireScopeAccess(caller, patientId, null);
    }

    /* ============================ 内部 ============================ */

    private void requireScopeAccess(CallerContext caller, long patientId, String clientIp) {
        if (caller.isAdmin()) return;
        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null || !hasActiveWindow(caller.doctorId(), patientId)) {
                insertDoctorAudit(caller, patientId, AccessAudit.ACTION_DOCTOR_DENIED, List.of(), clientIp);
                throw new BizException(40301, "无权查阅非本人接诊窗口内的患者档案");
            }
        } else {
            throw new BizException(40301, "无权查阅该患者");
        }
    }

    private CallerContext currentCaller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return new CallerContext(null, null, null, false, false);
        }
        Long id = auth.getPrincipal() instanceof Long principalId ? principalId : null;
        boolean hasDoctor = auth.getAuthorities().stream()
                .anyMatch(a -> ROLE_DOCTOR.equals(a.getAuthority()));
        boolean hasAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> ROLE_ADMIN.equals(a.getAuthority()));
        Long doctorId = null;
        String hospitalCode = null;
        if (id != null) {
            Doctor doctor = doctorMapper.selectOne(new LambdaQueryWrapper<Doctor>()
                    .eq(Doctor::getUserId, id).last("LIMIT 1"));
            if (doctor != null) {
                doctorId = doctor.getId();
                hospitalCode = doctor.getHospitalCode();
            }
        }
        return new CallerContext(id, doctorId, hospitalCode, hasDoctor, hasAdmin);
    }

    private BookingOrder requireOwnedBooking(CallerContext caller, long bookingId, String clientIp) {
        BookingOrder order = bookingMapper.selectById(bookingId);
        if (order == null) {
            throw new BizException(40401, "预约不存在");
        }
        if (caller.isScopedDoctor()) {
            if (caller.doctorId() == null || !caller.doctorId().equals(order.getDoctorId())) {
                insertDoctorAudit(caller, order.getUserId(), AccessAudit.ACTION_DOCTOR_DENIED,
                        List.of(), clientIp);
                throw new BizException(40301, "无权操作非本人接诊的预约");
            }
        } else if (!caller.isAdmin()) {
            throw new BizException(40301, "无权操作该预约");
        }
        return order;
    }

    private List<Long> authorizedPatientIds(long doctorId) {
        LocalDateTime windowStart = LocalDateTime.now().minusDays(WINDOW_DAYS);
        return bookingMapper.selectList(new LambdaQueryWrapper<BookingOrder>()
                        .select(BookingOrder::getUserId)
                        .eq(BookingOrder::getDoctorId, doctorId)
                        .ge(BookingOrder::getVisitTime, windowStart)
                        .ne(BookingOrder::getStatus, BookingOrder.STATUS_CANCELLED))
                .stream()
                .map(BookingOrder::getUserId)
                .distinct()
                .toList();
    }

    private boolean hasActiveWindow(long doctorId, long patientId) {
        LocalDateTime windowStart = LocalDateTime.now().minusDays(WINDOW_DAYS);
        Long count = bookingMapper.selectCount(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, patientId)
                .eq(BookingOrder::getDoctorId, doctorId)
                .ge(BookingOrder::getVisitTime, windowStart)
                .ne(BookingOrder::getStatus, BookingOrder.STATUS_CANCELLED));
        return count != null && count > 0;
    }

    private void insertDoctorAudit(CallerContext caller, long patientId, String action,
                                   List<Long> recordIds, String clientIp) {
        try {
            AccessAudit audit = new AccessAudit();
            audit.setDoctorId(caller.doctorId() != null ? caller.doctorId() : caller.userId());
            audit.setUserId(patientId);
            audit.setHospitalCode(resolveHospitalCode(caller, patientId));
            audit.setAppKey(caller.userId() != null ? "DOCTOR:" + caller.userId() : "DOCTOR:UNKNOWN");
            audit.setAction(action);
            audit.setVisitDate(LocalDate.now());
            audit.setItemCount(recordIds.size());
            audit.setRecordIds(recordIds.isEmpty() ? null : joinIds(recordIds));
            audit.setArchived(false);
            audit.setClientIp(clientIp);
            auditMapper.insert(audit);
        } catch (RuntimeException e) {
            log.error("[doctor-workbench] 写入 {} 审计失败 userId={}", action, patientId, e);
        }
    }

    private String resolveHospitalCode(CallerContext caller, long patientId) {
        if (StringUtils.hasText(caller.hospitalCode())) {
            return caller.hospitalCode();
        }
        if (caller.doctorId() != null) {
            BookingOrder matched = bookingMapper.selectOne(new LambdaQueryWrapper<BookingOrder>()
                    .eq(BookingOrder::getUserId, patientId)
                    .eq(BookingOrder::getDoctorId, caller.doctorId())
                    .orderByDesc(BookingOrder::getVisitTime)
                    .last("LIMIT 1"));
            if (matched != null && StringUtils.hasText(matched.getHospitalCode())) {
                return matched.getHospitalCode();
            }
        }
        return caller.isAdmin() ? "ADMIN" : "WORKBENCH";
    }

    private static String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (!sb.isEmpty()) sb.append(',');
            sb.append(id);
            if (sb.length() > 900) break;
        }
        return sb.toString();
    }

    private void requirePatient(long userId) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !PATIENT.equals(u.getRole())) {
            throw new BizException(40401, "患者不存在");
        }
    }

    private String normalizeBookingStatus(String raw) {
        String status = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!BOOKING_STATUSES.contains(status)) {
            throw new BizException(40000, "预约状态只能是 CREATED / CONFIRMED / COMPLETED / CANCELLED");
        }
        return status;
    }

    private DoctorBookingView toBookingView(BookingOrder b) {
        return new DoctorBookingView(
                b.getId(), b.getHospitalCode(), b.getDepartment(), b.getVisitTime(),
                b.getStatus(), b.getDoctorId(), b.getDoctorName(), b.getRemark(),
                b.getExternalOrderNo(), b.getCheckinAt(), b.getCreatedAt());
    }

    private DoctorPatientView build(SysUser u, List<DoctorPatientView.RecordItem> records,
                                    List<DoctorPatientView.BookingItem> bookings) {
        long userId = u.getId();
        // 医生视角一律看患者本人档案，不读医生请求上的 X-Member-Id
        PatientProfile p = patientService.getProfile(userId, null);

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
                patientService.parseJsonList(p.getAllergyJson()),
                patientService.parseJsonList(p.getChronicJson()),
                patientService.parseJsonList(p.getMedicationJson()),
                recordCount == null ? 0 : recordCount,
                bookingCount == null ? 0 : bookingCount,
                lastVisitDate,
                records,
                bookings);
    }

    private record CallerContext(Long userId, Long doctorId, String hospitalCode,
                                 boolean isDoctor, boolean isAdmin) {
        boolean isScopedDoctor() {
            return isDoctor && !isAdmin;
        }
    }
}
