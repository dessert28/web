package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.MedicationPlanRequest;
import com.zhidao.entity.MedicationPlan;
import com.zhidao.mapper.MedicationPlanMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 患者用药计划。只负责患者自己填写的服药时间表，不做剂量推荐或调整建议。
 */
@Service
@RequiredArgsConstructor
public class MedicationPlanService {

    private final MedicationPlanMapper mapper;
    private final FamilyMemberService memberService;

    public List<MedicationPlan> list(long userId) {
        Long memberId = memberService.resolveCurrent(userId);
        return mapper.selectList(new LambdaQueryWrapper<MedicationPlan>()
                .eq(MedicationPlan::getUserId, userId)
                .isNull(memberId == null, MedicationPlan::getMemberId)
                .eq(memberId != null, MedicationPlan::getMemberId, memberId)
                .orderByDesc(MedicationPlan::getId));
    }

    @Transactional
    public MedicationPlan create(long userId, MedicationPlanRequest req) {
        MedicationPlan p = new MedicationPlan();
        p.setUserId(userId);
        p.setMemberId(memberService.resolveCurrent(userId));
        apply(p, req);
        mapper.insert(p);
        return p;
    }

    @Transactional
    public MedicationPlan update(long userId, long id, MedicationPlanRequest req) {
        MedicationPlan p = requireOwned(userId, id);
        apply(p, req);
        mapper.updateById(p);
        return p;
    }

    @Transactional
    public void delete(long userId, long id) {
        requireOwned(userId, id);
        mapper.deleteById(id);
    }

    private MedicationPlan requireOwned(long userId, long id) {
        MedicationPlan p = mapper.selectById(id);
        Long memberId = memberService.resolveCurrent(userId);
        if (p == null || !p.getUserId().equals(userId)
                || !java.util.Objects.equals(p.getMemberId(), memberId)) {
            throw new BizException(40401, "用药计划不存在");
        }
        return p;
    }

    private void apply(MedicationPlan p, MedicationPlanRequest req) {
        String times = normalizeTimes(req.times());
        if (req.startDate() != null && req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new BizException(40001, "结束日期不能早于开始日期");
        }
        p.setDrugName(req.drugName().trim());
        p.setDose(StringUtils.hasText(req.dose()) ? req.dose().trim() : null);
        p.setTimes(times);
        p.setStartDate(req.startDate());
        p.setEndDate(req.endDate());
        p.setEnabled(req.enabled() == null || req.enabled());
    }

    /** 校验并归一化 HH:mm 列表：去重、按时间排序，非法格式直接拒绝。 */
    static String normalizeTimes(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BizException(40001, "服药时间不能为空");
        }
        java.util.TreeSet<LocalTime> parsed = new java.util.TreeSet<>();
        for (String part : raw.split("[,，;；\\s]+")) {
            String s = part.trim();
            if (s.isEmpty()) continue;
            try {
                parsed.add(LocalTime.parse(s));
            } catch (DateTimeParseException e) {
                throw new BizException(40001, "服药时间格式应为 HH:mm，例如 08:00,20:00");
            }
        }
        if (parsed.isEmpty()) {
            throw new BizException(40001, "服药时间不能为空");
        }
        return parsed.stream()
                .map(t -> String.format("%02d:%02d", t.getHour(), t.getMinute()))
                .collect(java.util.stream.Collectors.joining(","));
    }
}
