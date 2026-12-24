package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.FamilyMemberRequest;
import com.zhidao.entity.FamilyMember;
import com.zhidao.entity.PatientProfile;
import com.zhidao.mapper.FamilyMemberMapper;
import com.zhidao.mapper.PatientProfileMapper;
import com.zhidao.security.MemberContext;
import com.zhidao.vo.FamilyMemberView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/**
 * 家庭成员 / 代管档案。
 *
 * <p>本人仍用 patient_profile；额外成员存 family_member。
 * 业务接口通过请求头 X-Member-Id 选择当前成员（空/0 = 本人）。
 */
@Service
@RequiredArgsConstructor
public class FamilyMemberService {

    private static final int MAX_MEMBERS = 10;

    private final FamilyMemberMapper memberMapper;
    private final PatientProfileMapper profileMapper;
    private final ObjectMapper objectMapper;

    /** 当前请求选择的成员 id；null 表示本人。校验归属，防越权。 */
    public Long resolveCurrent(long ownerUserId) {
        Long raw = MemberContext.raw();
        if (raw == null) {
            return null;
        }
        FamilyMember m = memberMapper.selectById(raw);
        if (m == null || !m.getOwnerUserId().equals(ownerUserId)) {
            throw new BizException(40401, "家庭成员不存在");
        }
        return raw;
    }

    public Long requireMember(long ownerUserId, Long memberId) {
        if (memberId == null) return null;
        FamilyMember m = memberMapper.selectById(memberId);
        if (m == null || !m.getOwnerUserId().equals(ownerUserId)) {
            throw new BizException(40401, "家庭成员不存在");
        }
        return memberId;
    }

    /** 提醒引擎使用：某账号下所有额外成员 id（不含本人 null）。 */
    public List<Long> memberIdsOf(long ownerUserId) {
        return memberMapper.selectList(new LambdaQueryWrapper<FamilyMember>()
                        .eq(FamilyMember::getOwnerUserId, ownerUserId))
                .stream().map(FamilyMember::getId).toList();
    }

    public List<FamilyMemberView> list(long ownerUserId) {
        List<FamilyMemberView> out = new ArrayList<>();
        PatientProfile selfProfile = profileMapper.selectOne(new LambdaQueryWrapper<PatientProfile>()
                .eq(PatientProfile::getUserId, ownerUserId));
        out.add(new FamilyMemberView(
                0L, "本人", "本人",
                selfProfile == null ? null : selfProfile.getBirthYear(),
                selfProfile == null ? null : selfProfile.getGender(),
                selfProfile == null ? List.of() : parseJson(selfProfile.getAllergyJson()),
                selfProfile == null ? List.of() : parseJson(selfProfile.getChronicJson()),
                selfProfile == null ? List.of() : parseJson(selfProfile.getMedicationJson()),
                true));
        for (FamilyMember m : memberMapper.selectList(new LambdaQueryWrapper<FamilyMember>()
                .eq(FamilyMember::getOwnerUserId, ownerUserId)
                .orderByAsc(FamilyMember::getId))) {
            out.add(new FamilyMemberView(
                    m.getId(), m.getName(), m.getRelation(), m.getBirthYear(), m.getGender(),
                    parseJson(m.getAllergyJson()), parseJson(m.getChronicJson()),
                    parseJson(m.getMedicationJson()), false));
        }
        return out;
    }

    @Transactional
    public FamilyMemberView create(long ownerUserId, FamilyMemberRequest req) {
        Long count = memberMapper.selectCount(new LambdaQueryWrapper<FamilyMember>()
                .eq(FamilyMember::getOwnerUserId, ownerUserId));
        if (count != null && count >= MAX_MEMBERS) {
            throw new BizException(40001, "最多添加 " + MAX_MEMBERS + " 位家庭成员");
        }
        FamilyMember m = new FamilyMember();
        m.setOwnerUserId(ownerUserId);
        apply(m, req);
        memberMapper.insert(m);
        return new FamilyMemberView(m.getId(), m.getName(), m.getRelation(), m.getBirthYear(),
                m.getGender(), parseJson(m.getAllergyJson()), parseJson(m.getChronicJson()),
                parseJson(m.getMedicationJson()), false);
    }

    @Transactional
    public FamilyMemberView update(long ownerUserId, long id, FamilyMemberRequest req) {
        FamilyMember m = requireOwned(ownerUserId, id);
        apply(m, req);
        memberMapper.updateById(m);
        return new FamilyMemberView(m.getId(), m.getName(), m.getRelation(), m.getBirthYear(),
                m.getGender(), parseJson(m.getAllergyJson()), parseJson(m.getChronicJson()),
                parseJson(m.getMedicationJson()), false);
    }

    @Transactional
    public void delete(long ownerUserId, long id) {
        requireOwned(ownerUserId, id);
        memberMapper.deleteById(id);
    }

    /** 把成员映射成 PatientProfile 形状，供既有的档案/健康管家/摘要逻辑复用。 */
    public PatientProfile profileOf(long ownerUserId, Long memberId) {
        requireMember(ownerUserId, memberId);
        FamilyMember m = memberMapper.selectById(memberId);
        PatientProfile p = new PatientProfile();
        p.setUserId(ownerUserId);
        p.setBirthYear(m.getBirthYear());
        p.setGender(m.getGender());
        p.setAllergyJson(m.getAllergyJson());
        p.setChronicJson(m.getChronicJson());
        p.setMedicationJson(m.getMedicationJson());
        return p;
    }

    private FamilyMember requireOwned(long ownerUserId, long id) {
        FamilyMember m = memberMapper.selectById(id);
        if (m == null || !m.getOwnerUserId().equals(ownerUserId)) {
            throw new BizException(40401, "家庭成员不存在");
        }
        return m;
    }

    private void apply(FamilyMember m, FamilyMemberRequest req) {
        int year = Year.now().getValue();
        if (req.birthYear() != null && (req.birthYear() < 1900 || req.birthYear() > year)) {
            throw new BizException(40001, "出生年份不合法");
        }
        String gender = StringUtils.hasText(req.gender()) ? req.gender().trim().toUpperCase() : null;
        if (gender != null && !List.of("MALE", "FEMALE", "OTHER").contains(gender)) {
            throw new BizException(40001, "性别只能是 MALE / FEMALE / OTHER");
        }
        m.setName(req.name().trim());
        m.setRelation(StringUtils.hasText(req.relation()) ? req.relation().trim() : null);
        m.setBirthYear(req.birthYear());
        m.setGender(gender);
        m.setAllergyJson(toJson(splitCsv(req.allergies())));
        m.setChronicJson(toJson(splitCsv(req.chronics())));
        m.setMedicationJson(toJson(splitCsv(req.medications())));
    }

    private List<String> parseJson(String json) {
        if (!StringUtils.hasText(json)) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private String toJson(List<String> list) {
        try {
            return objectMapper.writeValueAsString(list);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }

    private List<String> splitCsv(String raw) {
        if (!StringUtils.hasText(raw)) return List.of();
        return java.util.Arrays.stream(raw.split("[,，、;；]"))
                .map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
    }
}
