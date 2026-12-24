package com.zhidao.agent.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用药/过敏文字核对规则：5 类边界（4 种告警 + 无误报）。
 */
class MedicationRulesTest {

    private static List<String> codes(MedicationRules.MedicationCheckResult r) {
        return r.warnings().stream().map(MedicationRules.MedicationWarning::code).toList();
    }

    @Test
    @DisplayName("候选药命中过敏原（去剂型后缀）时给出 allergy_exact")
    void exactAllergy() {
        var r = MedicationRules.check(List.of("阿莫西林"), List.of(), "阿莫西林胶囊");
        assertThat(codes(r)).contains("allergy_exact");
        assertThat(r.disclaimer()).contains("不判断药物相互作用");
        assertThat(r.normalizedCandidate()).isEqualTo("阿莫西林");
    }

    @Test
    @DisplayName("青霉素过敏 + 头孢类候选药给出交叉过敏提示，文案指向医生/药师")
    void crossAllergy() {
        var r = MedicationRules.check(List.of("青霉素"), List.of(), "头孢克肟");
        assertThat(codes(r)).contains("allergy_cross");
        assertThat(r.warnings().get(0).detail()).contains("医生或药师");
        assertThat(r.warnings().get(0).title()).contains("头孢克肟");
    }

    @Test
    @DisplayName("候选药与在用药同名/同成分时提示核对重复")
    void duplicateMedication() {
        var r = MedicationRules.check(List.of(), List.of("阿司匹林肠溶片"), "阿司匹林片");
        assertThat(codes(r)).contains("duplicate_medication");
        assertThat(r.warnings().get(0).detail()).doesNotContain("停用");
    }

    @Test
    @DisplayName("档案中重复登记同名药物时提示 duplicate_current")
    void duplicateCurrent() {
        var r = MedicationRules.check(List.of(), List.of("二甲双胍片", "二甲双胍胶囊"), null);
        assertThat(codes(r)).contains("duplicate_current");
        assertThat(r.warnings().get(0).title()).contains("二甲双胍片");
    }

    @Test
    @DisplayName("无匹配时不给警告，也不臆造结论（不误报）")
    void noFalsePositive() {
        var r = MedicationRules.check(List.of("青霉素"), List.of("氨氯地平"), "布洛芬");
        assertThat(r.warnings()).isEmpty();
        assertThat(r.normalizedCandidate()).isEqualTo("布洛芬");
    }

    @Test
    @DisplayName("括号与空白归一化后再比较，且不误伤半相关药名")
    void normalizationDoesNotOvermatch() {
        var r = MedicationRules.check(List.of("青霉素"), List.of("氨氯地平"), "阿莫西林 颗粒");
        assertThat(codes(r)).contains("allergy_cross");
        var unrelated = MedicationRules.check(List.of("青霉素"), List.of(), "阿奇霉素");
        assertThat(unrelated.warnings()).isEmpty();
    }
}
