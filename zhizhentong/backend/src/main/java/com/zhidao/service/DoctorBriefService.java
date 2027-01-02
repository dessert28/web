package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.agent.RedactionService;
import com.zhidao.common.BizException;
import com.zhidao.entity.AccessAudit;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.ChatMessage;
import com.zhidao.entity.DoctorBriefToken;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.entity.ReminderTask;
import com.zhidao.mapper.AccessAuditMapper;
import com.zhidao.mapper.BookingOrderMapper;
import com.zhidao.mapper.ChatMessageMapper;
import com.zhidao.mapper.DoctorBriefTokenMapper;
import com.zhidao.mapper.ReminderTaskMapper;
import com.zhidao.vo.BriefShareItem;
import com.zhidao.vo.BriefTokenItem;
import com.zhidao.vo.BriefTokenView;
import com.zhidao.vo.DoctorBriefView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * 医生端一次性预问诊摘要令牌签发与消费服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DoctorBriefService {

    private static final int TOKEN_BYTES = 32;
    private static final int EXPIRE_HOURS = 24;
    private static final int PRESENT_ILLNESS_MAX_LEN = 300;
    private static final int CHIEF_COMPLAINT_MAX_LEN = 200;
    private static final int MAX_RECENT_CHATS = 5;
    private static final int MAX_COMPLETED_EXAMS = 10;
    private static final int MAX_SUGGESTIONS = 10;
    private static final String DISCLAIMER = "本摘要由患者授权生成，仅作就诊参考，不构成医疗诊断";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final DoctorBriefTokenMapper tokenMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final ReminderTaskMapper reminderTaskMapper;
    private final PatientService patientService;
    private final RedactionService redactionService;
    private final FamilyMemberService memberService;
    private final BookingOrderMapper bookingMapper;
    private final AccessAuditMapper auditMapper;

    /**
     * 为当前登录患者签发 24 小时有效的一次性分享令牌。
     * 原始令牌只通过返回值交给患者本人，绝不落库明文、绝不进日志。
     */
    public BriefTokenView issueToken(long userId) {
        return issueTokenForCurrent(userId, null, null);
    }

    /** 按当前 X-Member-Id 成员签发（可关联预约单），写签发 IP。 */
    public BriefTokenView issueTokenForCurrent(long userId, Long bookingId, String issuedIp) {
        return issueToken(userId, memberService.resolveCurrent(userId), bookingId, issuedIp);
    }

    /** 签发令牌（带成员/预约与签发 IP），有效期 min(now+24h, visitTime+24h)。 */
    public BriefTokenView issueToken(long userId, Long memberId, Long bookingId, String issuedIp) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusHours(EXPIRE_HOURS);
        if (bookingId != null) {
            BookingOrder booking = bookingMapper.selectById(bookingId);
            if (booking == null || !booking.getUserId().equals(userId)
                    || !Objects.equals(booking.getMemberId(), memberId)) {
                throw new BizException(40400, "预约单不存在");
            }
            if (booking.getVisitTime() != null) {
                LocalDateTime bookingDeadline = booking.getVisitTime().plusHours(EXPIRE_HOURS);
                if (bookingDeadline.isBefore(expiresAt)) {
                    expiresAt = bookingDeadline;
                }
            }
        }

        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = sha256Hex(rawToken);

        DoctorBriefToken entity = new DoctorBriefToken();
        entity.setUserId(userId);
        entity.setMemberId(memberId);
        entity.setBookingId(bookingId);
        entity.setIssuedIp(issuedIp);
        entity.setTokenHash(hash);
        entity.setExpiresAt(expiresAt);
        entity.setRevoked(0);
        tokenMapper.insert(entity);

        log.info("签发医生端预问诊分享令牌 userId={} tokenId={} expiresAt={}", userId, entity.getId(), expiresAt);
        return new BriefTokenView(entity.getId(), rawToken, expiresAt, "/doctor/brief?token=" + rawToken);
    }

    /** 当前成员的有效（未使用/未撤销/未过期）分享令牌列表。 */
    public List<BriefTokenItem> listTokens(long userId) {
        Long memberId = memberService.resolveCurrent(userId);
        LocalDateTime now = LocalDateTime.now();
        return tokenMapper.selectList(new LambdaQueryWrapper<DoctorBriefToken>()
                        .eq(DoctorBriefToken::getUserId, userId)
                        .isNull(memberId == null, DoctorBriefToken::getMemberId)
                        .eq(memberId != null, DoctorBriefToken::getMemberId, memberId)
                        .isNull(DoctorBriefToken::getUsedAt)
                        .eq(DoctorBriefToken::getRevoked, 0)
                        .gt(DoctorBriefToken::getExpiresAt, now)
                        .orderByDesc(DoctorBriefToken::getCreatedAt)
                        .orderByDesc(DoctorBriefToken::getId))
                .stream()
                .map(t -> new BriefTokenItem(t.getId(), t.getBookingId(), t.getExpiresAt(), t.getCreatedAt()))
                .toList();
    }

    /** 当前成员的全部分享记录（含已使用/已撤销/已过期），患者端兼容管理列表。 */
    public List<BriefShareItem> listShares(long userId) {
        Long memberId = memberService.resolveCurrent(userId);
        LocalDateTime now = LocalDateTime.now();
        return tokenMapper.selectList(new LambdaQueryWrapper<DoctorBriefToken>()
                        .eq(DoctorBriefToken::getUserId, userId)
                        .isNull(memberId == null, DoctorBriefToken::getMemberId)
                        .eq(memberId != null, DoctorBriefToken::getMemberId, memberId)
                        .orderByDesc(DoctorBriefToken::getCreatedAt)
                        .orderByDesc(DoctorBriefToken::getId))
                .stream()
                .map(t -> new BriefShareItem(
                        t.getId(),
                        t.getBookingId(),
                        t.getExpiresAt(),
                        t.getUsedAt(),
                        t.getRevokedAt(),
                        t.getCreatedAt(),
                        stableStatusOf(t, now)))
                .toList();
    }

    /** 撤销当前成员的一条分享令牌。 */
    public void revokeToken(long userId, long id) {
        DoctorBriefToken row = tokenMapper.selectById(id);
        Long memberId = memberService.resolveCurrent(userId);
        if (row == null || !row.getUserId().equals(userId)
                || !Objects.equals(row.getMemberId(), memberId)) {
            throw new BizException(40401, "分享记录不存在");
        }
        if (row.getRevoked() == null || row.getRevoked() == 0) {
            row.setRevoked(1);
            row.setRevokedAt(LocalDateTime.now());
            tokenMapper.updateById(row);
        }
    }

    private static String stableStatusOf(DoctorBriefToken t, LocalDateTime now) {
        if (t.getUsedAt() != null) {
            return "USED";
        }
        if ((t.getRevoked() != null && t.getRevoked() != 0) || t.getRevokedAt() != null) {
            return "REVOKED";
        }
        if (t.getExpiresAt() == null || !t.getExpiresAt().isAfter(now)) {
            return "EXPIRED";
        }
        return "ACTIVE";
    }

    /**
     * 凭一次性令牌原子消费并构建脱敏后的医生端预问诊摘要。
     */
    public DoctorBriefView consumeAndGetBrief(String rawToken, String viewerIp) {
        if (!StringUtils.hasText(rawToken)) {
            writeAudit(0L, AccessAudit.ACTION_BRIEF_VIEW_INVALID, List.of(), viewerIp);
            throw new BizException(40401, "分享码无效或不存在");
        }

        String hash = sha256Hex(rawToken.trim());
        DoctorBriefToken row = tokenMapper.selectOne(
                new LambdaQueryWrapper<DoctorBriefToken>()
                        .eq(DoctorBriefToken::getTokenHash, hash));
        if (row == null) {
            writeAudit(0L, AccessAudit.ACTION_BRIEF_VIEW_INVALID, List.of(), viewerIp);
            throw new BizException(40401, "分享码无效或不存在");
        }

        LocalDateTime now = LocalDateTime.now();
        if (row.getUsedAt() != null) {
            writeAudit(row.getUserId(), AccessAudit.ACTION_BRIEF_VIEW_REPLAY, List.of(), viewerIp);
            log.warn("医生端摘要令牌被重放 tokenId={} userId={}", row.getId(), row.getUserId());
            throw new BizException(41002, "分享链接已被使用，请让患者重新生成");
        }
        if ((row.getRevoked() != null && row.getRevoked() != 0)
                || row.getExpiresAt() == null
                || !row.getExpiresAt().isAfter(now)) {
            writeAudit(row.getUserId(), AccessAudit.ACTION_BRIEF_VIEW_EXPIRED, List.of(), viewerIp);
            log.warn("医生端摘要令牌已过期或被撤销 tokenId={} userId={}", row.getId(), row.getUserId());
            throw new BizException(41001, "分享链接已过期或已被撤销，请让患者重新生成");
        }

        String safeIp = sanitizeIp(viewerIp);
        int affected = tokenMapper.consumeToken(row.getId(), now, safeIp);
        if (affected != 1) {
            DoctorBriefToken latest = tokenMapper.selectById(row.getId());
            if (latest != null && latest.getUsedAt() == null
                    && ((latest.getRevoked() != null && latest.getRevoked() != 0)
                    || latest.getExpiresAt() == null || !latest.getExpiresAt().isAfter(now))) {
                writeAudit(row.getUserId(), AccessAudit.ACTION_BRIEF_VIEW_EXPIRED, List.of(), viewerIp);
                throw new BizException(41001, "分享链接已过期或已被撤销，请让患者重新生成");
            }
            writeAudit(row.getUserId(), AccessAudit.ACTION_BRIEF_VIEW_REPLAY, List.of(), viewerIp);
            log.warn("医生端摘要令牌并发消费失败 tokenId={} userId={}", row.getId(), row.getUserId());
            throw new BizException(41002, "分享链接已被使用，请让患者重新生成");
        }

        log.info("医生端摘要令牌已消费 tokenId={} userId={}", row.getId(), row.getUserId());
        List<Long> recordIds = patientService.listRecords(row.getUserId(), row.getMemberId())
                .stream().map(MedicalRecord::getId).toList();
        writeAudit(row.getUserId(), AccessAudit.ACTION_BRIEF_VIEW_OK, recordIds, viewerIp);
        return buildBrief(row.getUserId(), row.getMemberId(), now);
    }

    private void writeAudit(long userId, String action, List<Long> recordIds, String viewerIp) {
        try {
            AccessAudit audit = new AccessAudit();
            audit.setUserId(userId);
            audit.setHospitalCode("BRIEF");
            audit.setAppKey("BRIEF_ANON");
            audit.setAction(action);
            audit.setVisitDate(LocalDate.now());
            audit.setItemCount(recordIds.size());
            audit.setRecordIds(recordIds.isEmpty() ? null
                    : recordIds.stream().limit(20).map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(",")));
            audit.setArchived(false);
            audit.setClientIp(viewerIp);
            auditMapper.insert(audit);
        } catch (RuntimeException e) {
            log.warn("写入摘要访问审计失败 action={}", action);
        }
    }

    private DoctorBriefView buildBrief(long userId, Long memberId, LocalDateTime generatedAt) {
        List<ChatMessage> recentUserChats = chatMessageMapper.selectList(
                new LambdaQueryWrapper<ChatMessage>()
                        .eq(ChatMessage::getUserId, userId)
                        .eq(ChatMessage::getRole, ChatMessage.ROLE_USER)
                        .orderByDesc(ChatMessage::getCreatedAt)
                        .orderByDesc(ChatMessage::getId)
                        .last("LIMIT " + MAX_RECENT_CHATS));

        List<MedicalRecord> records = patientService.listRecords(userId, memberId);
        PatientProfile profile = patientService.getProfile(userId, memberId);

        String chiefComplaint = resolveChiefComplaint(recentUserChats, records);
        String presentIllness = resolvePresentIllness(recentUserChats, records);

        List<String> allergies = cleanMaskedList(patientService.parseJsonList(profile.getAllergyJson()));
        List<String> medications = cleanMaskedList(patientService.parseJsonList(profile.getMedicationJson()));
        List<String> chronicDiseases = cleanMaskedList(patientService.parseJsonList(profile.getChronicJson()));

        List<String> completedExams = buildCompletedExams(records);
        List<String> suggestions = buildSuggestions(userId, memberId);

        return new DoctorBriefView(
                chiefComplaint,
                presentIllness,
                allergies,
                medications,
                chronicDiseases,
                completedExams,
                suggestions,
                generatedAt
        );
    }

    private String resolveChiefComplaint(List<ChatMessage> recentUserChats, List<MedicalRecord> records) {
        if (recentUserChats != null) {
            for (ChatMessage msg : recentUserChats) {
                if (msg != null && StringUtils.hasText(msg.getContent())) {
                    return truncate(redactAndNormalize(msg.getContent()), CHIEF_COMPLAINT_MAX_LEN);
                }
            }
        }
        if (records != null) {
            for (MedicalRecord r : records) {
                if (r != null && StringUtils.hasText(r.getDiagnosisBrief())) {
                    return truncate(redactAndNormalize(r.getDiagnosisBrief()), CHIEF_COMPLAINT_MAX_LEN);
                }
            }
        }
        return "";
    }

    private String resolvePresentIllness(List<ChatMessage> recentUserChats, List<MedicalRecord> records) {
        if (recentUserChats != null && !recentUserChats.isEmpty()) {
            List<ChatMessage> asc = new ArrayList<>(recentUserChats);
            Collections.reverse(asc);
            List<String> parts = new ArrayList<>();
            for (ChatMessage msg : asc) {
                if (msg != null && StringUtils.hasText(msg.getContent())) {
                    String masked = redactAndNormalize(msg.getContent());
                    if (StringUtils.hasText(masked)) {
                        parts.add(masked);
                    }
                }
            }
            if (!parts.isEmpty()) {
                return truncate(String.join("；", parts), PRESENT_ILLNESS_MAX_LEN);
            }
        }
        if (records != null) {
            for (MedicalRecord r : records) {
                if (r != null && StringUtils.hasText(r.getOcrText())) {
                    return truncate(redactAndNormalize(r.getOcrText()), PRESENT_ILLNESS_MAX_LEN);
                }
            }
            for (MedicalRecord r : records) {
                if (r != null && StringUtils.hasText(r.getDiagnosisBrief())) {
                    return truncate(redactAndNormalize(r.getDiagnosisBrief()), PRESENT_ILLNESS_MAX_LEN);
                }
            }
        }
        return "";
    }

    private List<String> buildCompletedExams(List<MedicalRecord> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (MedicalRecord r : records) {
            if (r == null) {
                continue;
            }
            List<String> segments = new ArrayList<>(4);
            if (r.getVisitDate() != null) {
                segments.add(r.getVisitDate().toString());
            }
            if (StringUtils.hasText(r.getHospitalCode())) {
                segments.add(r.getHospitalCode().trim());
            }
            if (StringUtils.hasText(r.getDepartment())) {
                segments.add(r.getDepartment().trim());
            }
            if (StringUtils.hasText(r.getDiagnosisBrief())) {
                segments.add(redactAndNormalize(r.getDiagnosisBrief()));
            }
            if (!segments.isEmpty()) {
                result.add(String.join(" · ", segments));
            }
            if (result.size() >= MAX_COMPLETED_EXAMS) {
                break;
            }
        }
        return List.copyOf(result);
    }

    private List<String> buildSuggestions(long userId, Long memberId) {
        List<ReminderTask> pending = reminderTaskMapper.selectList(
                new LambdaQueryWrapper<ReminderTask>()
                        .eq(ReminderTask::getUserId, userId)
                        .isNull(memberId == null, ReminderTask::getMemberId)
                        .eq(memberId != null, ReminderTask::getMemberId, memberId)
                        .in(ReminderTask::getStatus, List.of(
                                ReminderTask.STATUS_PENDING, ReminderTask.STATUS_SENT))
                        .orderByAsc(ReminderTask::getDueAt)
                        .orderByAsc(ReminderTask::getId)
                        .last("LIMIT " + MAX_SUGGESTIONS));

        List<String> items = new ArrayList<>();
        if (pending != null) {
            for (ReminderTask task : pending) {
                if (task == null) {
                    continue;
                }
                String title = StringUtils.hasText(task.getTitle()) ? redactAndNormalize(task.getTitle()) : "";
                String reason = StringUtils.hasText(task.getReason()) ? redactAndNormalize(task.getReason()) : "";
                if (!title.isEmpty() && !reason.isEmpty()) {
                    items.add(title + "（" + reason + "）");
                } else if (!title.isEmpty()) {
                    items.add(title);
                } else if (!reason.isEmpty()) {
                    items.add(reason);
                }
            }
        }
        items.add(DISCLAIMER);
        return List.copyOf(items);
    }

    private List<String> cleanMaskedList(List<String> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(source.size());
        for (String item : source) {
            if (StringUtils.hasText(item)) {
                String masked = redactAndNormalize(item);
                if (StringUtils.hasText(masked)) {
                    out.add(masked);
                }
            }
        }
        return List.copyOf(out);
    }

    private String redactAndNormalize(String text) {
        if (text == null) {
            return "";
        }
        String redacted = redactionService.redact(text).text();
        return redacted.replaceAll("[\\r\\n\\t]+", " ").replaceAll(" {2,}", " ").trim();
    }

    private static String truncate(String s, int maxLen) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, maxLen - 1) + "…";
    }

    private static String sanitizeIp(String ip) {
        if (!StringUtils.hasText(ip)) {
            return "unknown";
        }
        String trimmed = ip.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }

    private static String sha256Hex(String rawToken) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
