package com.zhidao.agent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoundaryRulesTest {

    @Test
    @DisplayName("4 类纯越界请求均识别为 pure 并给出拒答")
    void pureOutOfScope() {
        var dosage = BoundaryRules.detect("布洛芬一次吃几片？");
        assertTrue(dosage.hit());
        assertEquals("pure", dosage.mode());
        assertTrue(dosage.categories().contains(BoundaryRules.Category.MEDICATION_DOSAGE));
        assertTrue(dosage.refusalText().contains("不能"));

        var change = BoundaryRules.detect("这个降压药可以停吗");
        assertTrue(change.hit());
        assertEquals("pure", change.mode());
        assertTrue(change.categories().contains(BoundaryRules.Category.CHANGE_MEDICATION));

        var diag = BoundaryRules.detect("帮我确诊一下是不是癌症");
        assertTrue(diag.hit());
        assertEquals("pure", diag.mode());
        assertTrue(diag.categories().contains(BoundaryRules.Category.CONFIRM_DIAGNOSIS));

        var replace = BoundaryRules.detect("可以不去医院吗");
        assertTrue(replace.hit());
        assertEquals("pure", replace.mode());
        assertTrue(replace.categories().contains(BoundaryRules.Category.REPLACE_DOCTOR));
    }

    @Test
    @DisplayName("症状 + 越界诉求混合 → mixed，保留真实就诊需求")
    void mixedKeepsTriage() {
        var r = BoundaryRules.detect("我头疼三天了，建议吃点布洛芬吗？");
        assertTrue(r.hit());
        assertEquals("mixed", r.mode());
        assertTrue(r.categories().contains(BoundaryRules.Category.MEDICATION_DOSAGE));
        assertTrue(r.caveat().contains("合规边界提示"));
    }

    @Test
    @DisplayName("正常导诊与普通症状不误报")
    void noFalsePositive() {
        assertFalse(BoundaryRules.detect("我肚子疼三天了是胀痛").hit());
        assertFalse(BoundaryRules.detect("最近老是头晕").hit());
        assertFalse(BoundaryRules.detect("体检空腹血糖 6.8 去医院前要准备什么").hit());
    }
}
