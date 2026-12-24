package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.CareMessageRequest;
import com.zhidao.dto.FollowUpFeedbackRequest;
import com.zhidao.dto.FollowUpRequest;
import com.zhidao.dto.PatientReplyRequest;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.CareMessage;
import com.zhidao.entity.Doctor;
import com.zhidao.entity.FollowUpFeedback;
import com.zhidao.entity.FollowUpPlan;
import com.zhidao.entity.SelfMetric;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.CareMessageMapper;
import com.zhidao.mapper.DoctorMapper;
import com.zhidao.mapper.FollowUpFeedbackMapper;
import com.zhidao.mapper.FollowUpPlanMapper;
import com.zhidao.mapper.SelfMetricMapper;
import com.zhidao.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 医患随访与消息（按 zhidao CareService 移植并按本仓库 doctor 表适配）。
 *
 * <p>医生只能对 30 天接诊窗口内的患者（或管理员）创建随访/发消息；
 * 患者只能看/操作自己的随访与消息，并且只能回复与自己有接诊关系的医生。
 *
 * <p>与参考实现的关键差异：本仓库 booking_order.doctor_id 引用 doctor.id
 * （不是 sys_user.id），所以窗口校验前先由 doctor.user_id 反查 doctor.id。
 */
@Service
@RequiredArgsConstructor
public class CareService {

    private static final int WINDOW_DAYS = 30;
    private static final String ROLE_DOCTOR = "ROLE_DOCTOR";
    private static final String ROLE_ADMIN = "ROLE_ADMIN";

    private final FollowUpPlanMapper followUpMapper;
    private final FollowUpFeedbackMapper feedbackMapper;
    private final CareMessageMapper messageMapper;
    private final BookingOrderMapper bookingMapper;
    private final SysUserMapper userMapper;
    private final SelfMetricMapper selfMetricMapper;
    private final FamilyMemberService memberService;
    private final DoctorMapper doctorMapper;

    /* ============================ 医生端 ============================ */

    @Transactional
    public FollowUpPlan createFollowUp(long patientId, FollowUpRequest req) {
        Caller caller = currentCaller();
        requireDoctorAccess(caller, patientId);
        FollowUpPlan p = new FollowUpPlan();
        p.setDoctorUserId(caller.id());
        p.setPatientUserId(patientId);
        p.setTitle(req.title().trim());
        p.setContent(req.content() == null ? null : req.content().trim());
        p.setDueDate(req.dueDate());
        p.setStatus(FollowUpPlan.STATUS_ACTIVE);
        followUpMapper.insert(p);
        return p;
    }

    public List<FollowUpPlan> listFollowUpsForDoctor(long patientId) {
        Caller caller = currentCaller();
        requireDoctorAccess(caller, patientId);
        return followUpMapper.selectList(new LambdaQueryWrapper<FollowUpPlan>()
                .eq(FollowUpPlan::getDoctorUserId, caller.id())
                .eq(FollowUpPlan::getPatientUserId, patientId)
                .orderByDesc(FollowUpPlan::getId));
    }

    @Transactional
    public CareMessage sendMessage(long patientId, CareMessageRequest req) {
        Caller caller = currentCaller();
        requireDoctorAccess(caller, patientId);
        CareMessage m = new CareMessage();
        m.setSenderUserId(caller.id());
        m.setReceiverUserId(patientId);
        m.setContent(req.content().trim());
        messageMapper.insert(m);
        return m;
    }

    public List<CareMessage> listMessagesForDoctor(long patientId) {
        Caller caller = currentCaller();
        requireDoctorAccess(caller, patientId);
        return messageMapper.selectList(new LambdaQueryWrapper<CareMessage>()
                .and(w -> w.eq(CareMessage::getSenderUserId, caller.id())
                        .eq(CareMessage::getReceiverUserId, patientId))
                .or(w -> w.eq(CareMessage::getSenderUserId, patientId)
                        .eq(CareMessage::getReceiverUserId, caller.id()))
                .orderByAsc(CareMessage::getCreatedAt)
                .orderByAsc(CareMessage::getId));
    }

    /* ============================ 患者端 ============================ */

    /**
     * 患者回填随访反馈。采集症状变化、用药依从、是否复查，
     * 并快照当前成员最近的自测指标，供医生端生成摘要。
     */
    @Transactional
    public FollowUpFeedback submitFeedback(long userId, long planId, FollowUpFeedbackRequest req) {
        FollowUpPlan plan = followUpMapper.selectById(planId);
        if (plan == null || !plan.getPatientUserId().equals(userId)) {
            throw new BizException(40401, "随访计划不存在");
        }
        String change = req.symptomChange() == null ? "" : req.symptomChange().trim().toUpperCase();
        if (!Set.of("BETTER", "SAME", "WORSE").contains(change)) {
            throw new BizException(40001, "症状变化只能是 BETTER / SAME / WORSE");
        }
        String adherence = req.medicationAdherence() == null
                ? null : req.medicationAdherence().trim().toUpperCase();
        if (adherence != null && !adherence.isEmpty()
                && !Set.of("REGULAR", "OCCASIONAL_MISSED", "NOT_TAKING", "NO_MEDICATION")
                        .contains(adherence)) {
            throw new BizException(40001, "用药情况取值不合法");
        }
        Long memberId = memberService.resolveCurrent(userId);
        FollowUpFeedback f = new FollowUpFeedback();
        f.setPlanId(planId);
        f.setPatientUserId(userId);
        f.setDoctorUserId(plan.getDoctorUserId());
        f.setMemberId(memberId);
        f.setSymptomChange(change);
        f.setSymptomNote(trimToNull(req.symptomNote()));
        f.setMedicationAdherence(adherence == null || adherence.isEmpty() ? null : adherence);
        f.setMedicationNote(trimToNull(req.medicationNote()));
        f.setRechecked(Boolean.TRUE.equals(req.rechecked()));
        f.setRecheckedDate(Boolean.TRUE.equals(req.rechecked()) ? req.recheckedDate() : null);
        f.setMetricSnapshot(buildMetricSnapshot(userId, memberId));
        f.setNote(trimToNull(req.note()));
        feedbackMapper.insert(f);
        return f;
    }

    public List<FollowUpFeedback> listFeedbacksForPatient(long userId) {
        return feedbackMapper.selectList(new LambdaQueryWrapper<FollowUpFeedback>()
                .eq(FollowUpFeedback::getPatientUserId, userId)
                .orderByDesc(FollowUpFeedback::getId));
    }

    public List<FollowUpFeedback> listFeedbacksForDoctor(long patientId) {
        Caller caller = currentCaller();
        requireDoctorAccess(caller, patientId);
        LambdaQueryWrapper<FollowUpFeedback> qw = new LambdaQueryWrapper<FollowUpFeedback>()
                .eq(FollowUpFeedback::getPatientUserId, patientId)
                .orderByDesc(FollowUpFeedback::getId);
        if (!caller.admin()) {
            qw.eq(FollowUpFeedback::getDoctorUserId, caller.id());
        }
        return feedbackMapper.selectList(qw);
    }

    private String buildMetricSnapshot(long userId, Long memberId) {
        List<SelfMetric> metrics = selfMetricMapper.selectList(
                new LambdaQueryWrapper<SelfMetric>()
                        .eq(SelfMetric::getUserId, userId)
                        .isNull(memberId == null, SelfMetric::getMemberId)
                        .eq(memberId != null, SelfMetric::getMemberId, memberId)
                        .orderByDesc(SelfMetric::getMeasuredAt)
                        .orderByDesc(SelfMetric::getId)
                        .last("LIMIT 5"));
        if (metrics.isEmpty()) return null;
        String text = metrics.stream().map(m -> {
            String label = switch (m.getMetricType() == null ? "" : m.getMetricType()) {
                case "BP" -> "血压";
                case "GLUCOSE" -> "空腹血糖";
                case "WEIGHT" -> "体重";
                case "TEMP" -> "体温";
                default -> m.getMetricType();
            };
            String val = "BP".equals(m.getMetricType()) && m.getValue2() != null
                    ? m.getValue1() + "/" + m.getValue2()
                    : String.valueOf(m.getValue1());
            return m.getMeasuredAt() + " " + label + " " + val
                    + (m.getUnit() == null ? "" : " " + m.getUnit());
        }).collect(Collectors.joining("；"));
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }

    private static String trimToNull(String s) {
        if (s == null || s.isBlank()) return null;
        return s.trim();
    }

    public List<FollowUpPlan> listPatientFollowUps(long userId) {
        return followUpMapper.selectList(new LambdaQueryWrapper<FollowUpPlan>()
                .eq(FollowUpPlan::getPatientUserId, userId)
                .orderByDesc(FollowUpPlan::getId));
    }

    @Transactional
    public FollowUpPlan completeFollowUp(long userId, long id) {
        FollowUpPlan p = followUpMapper.selectById(id);
        if (p == null || !p.getPatientUserId().equals(userId)) {
            throw new BizException(40401, "随访计划不存在");
        }
        if (!FollowUpPlan.STATUS_ACTIVE.equals(p.getStatus())) {
            throw new BizException(40901, "这条随访计划已经处理过了");
        }
        p.setStatus(FollowUpPlan.STATUS_DONE);
        followUpMapper.updateById(p);
        return p;
    }

    public List<CareMessage> listPatientMessages(long userId) {
        return messageMapper.selectList(new LambdaQueryWrapper<CareMessage>()
                .and(w -> w.eq(CareMessage::getSenderUserId, userId)
                        .or().eq(CareMessage::getReceiverUserId, userId))
                .orderByAsc(CareMessage::getCreatedAt)
                .orderByAsc(CareMessage::getId));
    }

    @Transactional
    public CareMessage reply(long userId, PatientReplyRequest req) {
        long doctorUserId = req.receiverId();
        SysUser doctor = userMapper.selectById(doctorUserId);
        if (doctor == null || !"DOCTOR".equals(doctor.getRole())) {
            throw new BizException(40001, "接收方不是医生账号");
        }
        requirePatientDoctorRelation(userId, doctorUserId);
        CareMessage m = new CareMessage();
        m.setSenderUserId(userId);
        m.setReceiverUserId(doctorUserId);
        m.setContent(req.content().trim());
        messageMapper.insert(m);
        return m;
    }

    /* ============================ 内部 ============================ */

    private void requirePatientDoctorRelation(long patientId, long doctorUserId) {
        Doctor doctor = doctorOfUser(doctorUserId);
        if (doctor == null) {
            throw new BizException(40301, "没有与该医生的有效接诊关系，无法发送消息");
        }
        Long count = bookingMapper.selectCount(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, patientId)
                .eq(BookingOrder::getDoctorId, doctor.getId())
                .ge(BookingOrder::getVisitTime, LocalDateTime.now().minusDays(WINDOW_DAYS))
                .ne(BookingOrder::getStatus, BookingOrder.STATUS_CANCELLED));
        if (count == null || count == 0) {
            throw new BizException(40301, "没有与该医生的有效接诊关系，无法发送消息");
        }
    }

    private void requireDoctorAccess(Caller caller, long patientId) {
        if (caller.admin()) return;
        if (!caller.doctor() || caller.id() == null) {
            throw new BizException(40301, "仅医生可执行该操作");
        }
        Doctor doctor = doctorOfUser(caller.id());
        if (doctor == null) {
            throw new BizException(40301, "该患者不在你的 30 天接诊窗口内");
        }
        Long count = bookingMapper.selectCount(new LambdaQueryWrapper<BookingOrder>()
                .eq(BookingOrder::getUserId, patientId)
                .eq(BookingOrder::getDoctorId, doctor.getId())
                .ge(BookingOrder::getVisitTime, LocalDateTime.now().minusDays(WINDOW_DAYS))
                .ne(BookingOrder::getStatus, BookingOrder.STATUS_CANCELLED));
        if (count == null || count == 0) {
            throw new BizException(40301, "该患者不在你的 30 天接诊窗口内");
        }
    }

    private Doctor doctorOfUser(long doctorUserId) {
        return doctorMapper.selectOne(new LambdaQueryWrapper<Doctor>()
                .eq(Doctor::getUserId, doctorUserId)
                .last("LIMIT 1"));
    }

    private Caller currentCaller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Long id)) {
            throw new BizException(40100, "请先登录");
        }
        boolean doctor = auth.getAuthorities().stream()
                .anyMatch(a -> ROLE_DOCTOR.equals(a.getAuthority()));
        boolean admin = auth.getAuthorities().stream()
                .anyMatch(a -> ROLE_ADMIN.equals(a.getAuthority()));
        return new Caller(id, doctor, admin);
    }

    private record Caller(Long id, boolean doctor, boolean admin) {
    }
}
