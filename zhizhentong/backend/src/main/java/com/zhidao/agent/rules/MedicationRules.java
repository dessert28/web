package com.zhidao.agent.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 用药/过敏文字核对 —— 逐条移植 zhidao frontend/server/agents/rules/medication.ts。
 *
 * <p>只做保守的文字比对，不下结论：
 * <ol>
 *   <li>候选药是否命中已记录过敏原（allergy_exact）</li>
 *   <li>是否命中同族/交叉过敏提示表（allergy_cross，提示告知医生核实，不说禁用）</li>
 *   <li>候选药是否与在用药物同名/同成分（duplicate_medication）</li>
 *   <li>档案内同名药物重复登记（duplicate_current）</li>
 * </ol>
 * 不判断相互作用、不建议停药换药，也不输出剂量。
 */
public final class MedicationRules {

    private MedicationRules() {
    }

    public record MedicationWarning(String code, String title, String detail) {
    }

    public record MedicationCheckResult(
            List<MedicationWarning> warnings,
            String normalizedCandidate,
            String disclaimer) {
    }

    private record CrossFamily(Pattern allergenKey, List<String> relatedDrugs) {
    }

    private static final String DISCLAIMER =
            "以上仅基于你填写的药名做文字比对，不判断药物相互作用，也不建议用药、停药或换药；具体请咨询医生或药师。";

    private static final List<CrossFamily> ALLERGY_CROSS_FAMILIES = List.of(
            new CrossFamily(Pattern.compile("青霉素|阿莫西林|氨苄西林"),
                    List.of("青霉素", "阿莫西林", "氨苄西林", "哌拉西林", "苯唑西林", "头孢")),
            new CrossFamily(Pattern.compile("头孢"),
                    List.of("头孢克肟", "头孢呋辛", "头孢拉定", "头孢氨苄", "头孢地尼", "头孢", "青霉素")),
            new CrossFamily(Pattern.compile("磺胺"),
                    List.of("磺胺", "复方新诺明", "磺胺嘧啶", "塞来昔布")),
            new CrossFamily(Pattern.compile("阿司匹林|解热镇痛|NSAID|非甾体", Pattern.CASE_INSENSITIVE),
                    List.of("阿司匹林", "布洛芬", "双氯芬酸", "洛索洛芬", "美洛昔康", "吲哚美辛")),
            new CrossFamily(Pattern.compile("碘|造影剂"),
                    List.of("碘对比剂", "碘造影剂", "造影剂", "增强CT"))
    );

    private static final Pattern PARENS = Pattern.compile("[（(].*?[)）]");
    private static final Pattern FORM_SUFFIX =
            Pattern.compile("(肠溶片|缓释片|分散片|片|胶囊|颗粒|口服液|注射液)$");

    /** 去空格、去括号、最多剥两级剂型后缀（与 TS norm() 一致）。 */
    static String norm(String s) {
        if (s == null) return "";
        String out = s.trim().toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "");
        out = PARENS.matcher(out).replaceAll("");
        out = FORM_SUFFIX.matcher(out).replaceFirst("");
        out = FORM_SUFFIX.matcher(out).replaceFirst("");
        return out;
    }

    public static MedicationCheckResult check(List<String> allergies,
                                              List<String> currentMedications,
                                              String candidateInput) {
        List<MedicationWarning> warnings = new ArrayList<>();
        String candidateRaw = candidateInput == null ? "" : candidateInput.trim();
        String candidate = candidateRaw.isEmpty() ? "" : norm(candidateRaw);

        List<String> allergyList = new ArrayList<>();
        if (allergies != null) {
            for (String a : allergies) {
                if (a != null && !a.trim().isEmpty()) allergyList.add(a.trim());
            }
        }
        List<String> medList = new ArrayList<>();
        if (currentMedications != null) {
            for (String m : currentMedications) {
                if (m != null && !m.trim().isEmpty()) medList.add(m.trim());
            }
        }

        if (!candidateRaw.isEmpty()) {
            for (String allergen : allergyList) {
                String a = norm(allergen);
                if (candidate.equals(a) || candidate.contains(a) || a.contains(candidate)) {
                    warnings.add(new MedicationWarning(
                            "allergy_exact",
                            "候选药与过敏记录「" + allergen + "」同名/相关",
                            "你的记录里对「" + allergen + "」过敏。请把这一点主动告知医生或药师，由他们判断是否适合使用。"));
                    continue;
                }
                for (CrossFamily family : ALLERGY_CROSS_FAMILIES) {
                    if (!family.allergenKey().matcher(allergen).find()) continue;
                    String related = null;
                    for (String d : family.relatedDrugs()) {
                        if (d.equals(allergen)) continue;
                        String dn = norm(d);
                        if (!dn.isEmpty() && (candidate.contains(dn) || dn.contains(candidate))) {
                            related = d;
                            break;
                        }
                    }
                    if (related != null) {
                        warnings.add(new MedicationWarning(
                                "allergy_cross",
                                "候选药「" + candidateRaw + "」可能与过敏记录「" + allergen + "」同族/相关",
                                "存在交叉过敏风险的可能是「" + related
                                        + "」。这只是文字提示，是否使用请务必先向医生或药师说明你的过敏史再决定。"));
                        break;
                    }
                }
            }

            String dupCurrent = null;
            for (String m : medList) {
                if (norm(m).equals(candidate)) {
                    dupCurrent = m;
                    break;
                }
            }
            if (dupCurrent != null) {
                warnings.add(new MedicationWarning(
                        "duplicate_medication",
                        "候选药与你正在用的「" + dupCurrent + "」同名/同成分",
                        "请让医生或药师核对是否重复用药；不要自行停药、减量或换药。"));
            }
        }

        // 档案内同名药物重复：仅做文字去重提示
        Map<String, String> seen = new LinkedHashMap<>();
        for (String m : medList) {
            String key = norm(m);
            if (key.isEmpty()) continue;
            String prev = seen.get(key);
            if (prev != null) {
                if (warnings.stream().noneMatch(w -> "duplicate_current".equals(w.code()))) {
                    warnings.add(new MedicationWarning(
                            "duplicate_current",
                            "档案里有多条同名/同成分在用药：" + prev,
                            "可能是不同医院重复登记。就诊时请把完整药盒或清单给医生/药师核对。"));
                }
            } else {
                seen.put(key, m);
            }
        }

        return new MedicationCheckResult(
                List.copyOf(warnings),
                candidate.isEmpty() ? null : candidate,
                DISCLAIMER);
    }
}
