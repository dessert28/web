package com.zhidao.service;

import com.zhidao.agent.rag.Bm25Search;
import com.zhidao.agent.rules.MedicationRules;
import com.zhidao.dto.MedicationCheckRequest;
import com.zhidao.entity.PatientProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用药/过敏核对服务：规则比对 + 知识库科普来源（Top2）。
 *
 * <p>不判断药物相互作用、不建议用药/停药/换药；所有结论交由医生或药师。
 */
@Service
@RequiredArgsConstructor
public class MedicationCheckService {

    private static final int SOURCE_LIMIT = 2;
    private static final int SNIPPET_MAX = 160;

    private final PatientService patientService;
    private final Bm25Search bm25Search;

    public Map<String, Object> check(long userId, MedicationCheckRequest req) {
        PatientProfile profile = patientService.getProfile(userId);
        List<String> allergies = req != null && req.allergies() != null
                ? req.allergies()
                : patientService.parseJsonList(profile.getAllergyJson());
        List<String> currentMeds = req != null && req.currentMedications() != null
                ? req.currentMedications()
                : patientService.parseJsonList(profile.getMedicationJson());
        String candidate = req == null ? null : req.candidate();

        MedicationRules.MedicationCheckResult result =
                MedicationRules.check(allergies, currentMeds, candidate);

        List<Map<String, String>> sources = new ArrayList<>();
        String query = candidate == null || candidate.isBlank() ? "用药 过敏 核对" : candidate.trim();
        for (Bm25Search.SearchHit hit : bm25Search.search(query, SOURCE_LIMIT)) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("docId", hit.getDoc().getDocId());
            m.put("title", hit.getDoc().getTitle());
            String content = hit.getDoc().getContent() == null ? "" : hit.getDoc().getContent();
            m.put("snippet", content.length() <= SNIPPET_MAX ? content : content.substring(0, SNIPPET_MAX) + "…");
            sources.add(m);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("warnings", result.warnings());
        out.put("normalizedCandidate", result.normalizedCandidate());
        out.put("disclaimer", result.disclaimer());
        out.put("sources", sources);
        return out;
    }
}
