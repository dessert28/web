package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.agent.RedactionService;
import com.zhidao.common.BizException;
import com.zhidao.entity.ChatMessage;
import com.zhidao.entity.DoctorBriefToken;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.entity.PatientProfile;
import com.zhidao.entity.ReminderTask;
import com.zhidao.mapper.ChatMessageMapper;
import com.zhidao.mapper.DoctorBriefTokenMapper;
import com.zhidao.mapper.ReminderTaskMapper;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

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

    /**
     * 为当前登录患者签发 24 小时有效的一次性分享令牌。
     * 原始令牌只通过返回值交给患者本人，绝不落库明文、绝不进日志。
     */
    public BriefTokenView issueToken(long userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String hash = sha256Hex(rawToken);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusHours(EXPIRE_HOURS);

        DoctorBriefToken entity = new DoctorBriefToken();
        entity.setUserId(userId);
        entity.setMemberId(memberService.resolveCurrent(userId));
        entity.setTokenHash(hash);
        entity.setExpiresAt(expiresAt);
        entity.setRevoked(0);
        tokenMapper.insert(entity);

        log.info("签发医生端预问诊分享令牌 userId={} tokenId={} expiresAt={}", userId, entity.getId(), expiresAt);
        return new BriefTokenView(rawToken, expiresAt, "/doctor/brief?token=" + rawToken);
    }

    /**
     * 凭一次性令牌原子消费并构建脱敏后的医生端预问诊摘要。
     */
    public DoctorBriefView consumeAndGetBrief(String rawToken, String viewerIp) {
        if (!StringUtils.hasText(rawToken)) {
            throw new BizException(40401, "分享码无效或不存在");
        }

        String hash = sha256Hex(rawToken);
        DoctorBriefToken row = tokenMapper.selectOne(
                new LambdaQueryWrapper<DoctorBriefToken>()
                        .eq(DoctorBriefToken::getTokenHash, hash));
        if (row == null) {
            throw new BizException(40401, "分享码无效或不存在");
        }

        LocalDateTime now = LocalDateTime.now();
        if ((row.getRevoked() != null && row.getRevoked() != 0)
                || row.getUsedAt() != null
                || row.getExpiresAt() == null
                || row.getExpiresAt().isBefore(now)) {
            log.warn("医生端摘要令牌已失效或被重放 tokenId={} userId={}", row.getId(), row.getUserId());
            throw new BizException(41001, "分享链接已失效或已被查阅");
        }

        String safeIp = sanitizeIp(viewerIp);
        int affected = tokenMapper.consumeToken(row.getId(), now, safeIp);
        if (affected != 1) {
            log.warn("医生端摘要令牌并发消费失败 tokenId={} userId={}", row.getId(), row.getUserId());
            throw new BizException(41001, "分享链接已失效或已被查阅");
        }

        log.info("医生端摘要令牌已消费 tokenId={} userId={}", row.getId(), row.getUserId());
        return buildBrief(row.getUserId(), row.getMemberId(), now);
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
