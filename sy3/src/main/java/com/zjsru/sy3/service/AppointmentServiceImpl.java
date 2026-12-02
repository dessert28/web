package com.zjsru.sy3.service;

import com.zjsru.sy3.domain.Appointment;
import com.zjsru.sy3.domain.AppointmentCreateRequest;
import com.zjsru.sy3.domain.AppointmentVO;
import com.zjsru.sy3.domain.Doctor;
import com.zjsru.sy3.domain.DoctorWorkbenchResult;
import com.zjsru.sy3.domain.Schedule;
import com.zjsru.sy3.domain.SysUser;
import com.zjsru.sy3.exception.BusinessException;
import com.zjsru.sy3.mapper.AppointmentMapper;
import com.zjsru.sy3.mapper.DoctorMapper;
import com.zjsru.sy3.mapper.ScheduleMapper;
import com.zjsru.sy3.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 预约挂号、取消状态机与医生工作台查询服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentServiceImpl implements AppointmentService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    private static final Set<String> VALID_SLOTS = Set.of("AM", "PM");
    private static final Set<String> VALID_STATUS_FILTERS = Set.of("ALL", STATUS_PENDING, STATUS_COMPLETED, STATUS_CANCELLED);
    private static final DateTimeFormatter NO_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final AtomicInteger SEQ = new AtomicInteger(100);

    private final AppointmentMapper appointmentMapper;
    private final ScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final UserMapper userMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createAppointment(String username, AppointmentCreateRequest request) {
        if (request == null || request.getDoctorId() == null
                || request.getVisitDate() == null || request.getVisitDate().isBlank()
                || request.getSlot() == null || request.getSlot().isBlank()) {
            throw new BusinessException("医生、就诊日期和时段均不能为空");
        }

        String slot = request.getSlot().trim().toUpperCase();
        if (!VALID_SLOTS.contains(slot)) {
            throw new BusinessException("就诊时段仅支持上午(AM)或下午(PM)");
        }

        LocalDate visitDate;
        try {
            visitDate = LocalDate.parse(request.getVisitDate().trim());
        } catch (DateTimeParseException e) {
            throw new BusinessException("就诊日期格式不正确，请使用 YYYY-MM-DD");
        }

        if (!visitDate.isAfter(LocalDate.now())) {
            throw new BusinessException("仅允许预约未来日期（明日及之后）的号源");
        }

        SysUser patient = requireUser(username);

        Schedule schedule = scheduleMapper.findByDoctorDateSlot(request.getDoctorId(), visitDate, slot);
        if (schedule == null) {
            throw new BusinessException("该医生在所选日期时段暂无出诊排班");
        }
        if (schedule.getRemaining() == null || schedule.getRemaining() <= 0) {
            throw new BusinessException("该时段号源已约满，请选择其他时段");
        }

        int exists = appointmentMapper.countActiveByPatientDoctorDateSlot(
                patient.getId(), request.getDoctorId(), visitDate, slot);
        if (exists > 0) {
            throw new BusinessException("您已预约该医生该时段，请勿重复提交");
        }

        // 乐观锁条件更新扣减号源，防止并发超卖
        int updated = scheduleMapper.decrementRemaining(schedule.getId());
        if (updated == 0) {
            log.warn("号源扣减失败(已约满) user={} doctorId={} visitDate={} slot={} scheduleId={}",
                    username, request.getDoctorId(), visitDate, slot, schedule.getId());
            throw new BusinessException("该时段号源已约满，请选择其他时段");
        }

        Appointment appointment = new Appointment();
        appointment.setAppointmentNo(generateAppointmentNo(visitDate));
        appointment.setPatientUserId(patient.getId());
        appointment.setDoctorId(request.getDoctorId());
        appointment.setScheduleId(schedule.getId());
        appointment.setVisitDate(visitDate);
        appointment.setSlot(slot);
        appointment.setStatus(STATUS_PENDING);

        try {
            appointmentMapper.insert(appointment);
        } catch (DuplicateKeyException e) {
            log.warn("并发重复预约触发唯一索引拦截 user={} doctorId={} visitDate={} slot={}",
                    username, request.getDoctorId(), visitDate, slot);
            throw new BusinessException("您已预约该医生该时段，请勿重复提交");
        }

        log.info("预约成功 user={} appointmentNo={} doctorId={} visitDate={} slot={} scheduleId={}",
                username, appointment.getAppointmentNo(), request.getDoctorId(), visitDate, slot, schedule.getId());

        return Map.of(
                "appointmentNo", appointment.getAppointmentNo(),
                "appointmentId", appointment.getId()
        );
    }

    @Override
    public List<AppointmentVO> listMyAppointments(String username) {
        SysUser patient = requireUser(username);
        return appointmentMapper.findByPatientUserId(patient.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelAppointment(String username, Long appointmentId) {
        if (appointmentId == null) {
            throw new BusinessException("预约编号不能为空");
        }
        SysUser patient = requireUser(username);
        Appointment appointment = appointmentMapper.findById(appointmentId);
        if (appointment == null || !patient.getId().equals(appointment.getPatientUserId())) {
            log.warn("越权或不存在的取消请求 user={} appointmentId={}", username, appointmentId);
            throw new BusinessException("未找到属于您的预约记录");
        }
        if (!STATUS_PENDING.equals(appointment.getStatus())) {
            log.warn("非待就诊状态拒绝取消 user={} appointmentId={} status={}",
                    username, appointmentId, appointment.getStatus());
            throw new BusinessException("当前状态不可取消（仅待就诊预约支持取消）");
        }

        int cancelled = appointmentMapper.cancelPending(appointmentId, patient.getId());
        if (cancelled == 0) {
            throw new BusinessException("该预约已处理，请勿重复取消");
        }
        scheduleMapper.incrementRemaining(appointment.getScheduleId());
        log.info("预约已取消并回补号源 user={} appointmentId={} appointmentNo={} scheduleId={}",
                username, appointmentId, appointment.getAppointmentNo(), appointment.getScheduleId());
    }

    @Override
    public DoctorWorkbenchResult queryDoctorAppointments(String username, String dateStr, String status, String patientName) {
        SysUser user = requireUser(username);
        Doctor doctor = doctorMapper.findByUserId(user.getId());

        String normalizedStatus = (status == null || status.isBlank()) ? "ALL" : status.trim().toUpperCase();
        if (!VALID_STATUS_FILTERS.contains(normalizedStatus)) {
            normalizedStatus = "ALL";
        }
        String normalizedName = patientName == null ? "" : patientName.trim();

        LocalDate queryDate = LocalDate.now();
        String displayDate = queryDate.toString();
        if (dateStr != null && !dateStr.isBlank()) {
            displayDate = dateStr.trim();
            try {
                queryDate = LocalDate.parse(displayDate);
            } catch (DateTimeParseException e) {
                log.warn("医生工作台收到非法日期格式 user={} date={}", username, dateStr);
                return new DoctorWorkbenchResult(displayDate, normalizedStatus, normalizedName,
                        "日期格式无效，请使用 YYYY-MM-DD 格式（例如 " + LocalDate.now() + "）", List.of());
            }
        }

        if (doctor == null) {
            log.warn("账号未绑定医生排班档案 user={}", username);
            return new DoctorWorkbenchResult(displayDate, normalizedStatus, normalizedName,
                    "当前账号未绑定医生档案，无法查询个人接诊预约", List.of());
        }

        // 仅使用登录用户绑定的 doctor.getId()，完全隔离不同医生数据
        List<AppointmentVO> list = appointmentMapper.findByDoctorCondition(
                doctor.getId(), queryDate, normalizedStatus, normalizedName);
        return new DoctorWorkbenchResult(displayDate, normalizedStatus, normalizedName, null, list);
    }

    private SysUser requireUser(String username) {
        SysUser user = userMapper.findByUsername(username);
        if (user == null) {
            throw new BusinessException("当前用户状态异常，请重新登录");
        }
        return user;
    }

    private String generateAppointmentNo(LocalDate visitDate) {
        int seq = SEQ.updateAndGet(v -> v >= 999 ? 100 : v + 1);
        int rand = ThreadLocalRandom.current().nextInt(100, 1000);
        return "A" + visitDate.format(NO_DATE_FMT) + seq + rand;
    }
}
