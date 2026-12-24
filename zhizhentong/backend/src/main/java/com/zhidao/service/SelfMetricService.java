package com.zhidao.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.common.BizException;
import com.zhidao.dto.SelfMetricRequest;
import com.zhidao.entity.SelfMetric;
import com.zhidao.mapper.SelfMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** 患者自测指标：仅本人/当前家庭成员可见。 */
@Service
@RequiredArgsConstructor
public class SelfMetricService {

    private static final Set<String> TYPES = Set.of("BP", "GLUCOSE", "WEIGHT", "TEMP");

    private final SelfMetricMapper mapper;
    private final FamilyMemberService memberService;

    public List<SelfMetric> list(long userId) {
        Long memberId = memberService.resolveCurrent(userId);
        return mapper.selectList(new LambdaQueryWrapper<SelfMetric>()
                .eq(SelfMetric::getUserId, userId)
                .isNull(memberId == null, SelfMetric::getMemberId)
                .eq(memberId != null, SelfMetric::getMemberId, memberId)
                .orderByDesc(SelfMetric::getMeasuredAt)
                .orderByDesc(SelfMetric::getId));
    }

    @Transactional
    public SelfMetric create(long userId, SelfMetricRequest req) {
        String type = req.metricType().trim().toUpperCase();
        if (!TYPES.contains(type)) {
            throw new BizException(40001, "指标类型只能是 BP / GLUCOSE / WEIGHT / TEMP");
        }
        if (req.measuredAt().isAfter(LocalDate.now())) {
            throw new BizException(40001, "测量日期不能是未来");
        }
        if ("BP".equals(type)) {
            if (req.value2() == null) throw new BizException(40001, "血压需要收缩压和舒张压");
            if (req.value1() <= 0 || req.value2() <= 0 || req.value1() <= req.value2()) {
                throw new BizException(40001, "血压数值不合理（收缩压应大于舒张压）");
            }
        }
        SelfMetric m = new SelfMetric();
        m.setUserId(userId);
        m.setMemberId(memberService.resolveCurrent(userId));
        m.setMetricType(type);
        m.setValue1(req.value1());
        m.setValue2("BP".equals(type) ? req.value2() : null);
        m.setUnit(defaultUnit(type, req.unit()));
        m.setMeasuredAt(req.measuredAt());
        m.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        mapper.insert(m);
        return m;
    }

    @Transactional
    public void delete(long userId, long id) {
        SelfMetric m = mapper.selectById(id);
        Long memberId = memberService.resolveCurrent(userId);
        if (m == null || !m.getUserId().equals(userId)
                || !java.util.Objects.equals(m.getMemberId(), memberId)) {
            throw new BizException(40401, "自测记录不存在");
        }
        mapper.deleteById(id);
    }

    private String defaultUnit(String type, String unit) {
        if (unit != null && !unit.isBlank()) return unit.trim();
        return switch (type) {
            case "BP" -> "mmHg";
            case "GLUCOSE" -> "mmol/L";
            case "WEIGHT" -> "kg";
            case "TEMP" -> "℃";
            default -> "";
        };
    }
}
