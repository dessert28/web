package com.zhidao.agent.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** RRF（Reciprocal Rank Fusion），k=60。 */
public final class RrfFusion {

    public static final int DEFAULT_K = 60;

    private RrfFusion() {
    }

    public record Ranked(String docId, double score) {
    }

    public record Fused(String docId, double rrfScore, Map<String, Integer> ranks) {
    }

    public static List<Fused> fuse(Map<String, List<Ranked>> lists) {
        return fuse(lists, DEFAULT_K);
    }

    public static List<Fused> fuse(Map<String, List<Ranked>> lists, int k) {
        Map<String, Map<String, Integer>> rankMap = new LinkedHashMap<>();
        Map<String, Double> scores = new LinkedHashMap<>();
        if (lists != null) {
            for (Map.Entry<String, List<Ranked>> channel : lists.entrySet()) {
                List<Ranked> items = channel.getValue();
                if (items == null) continue;
                for (int i = 0; i < items.size(); i++) {
                    Ranked item = items.get(i);
                    if (item == null || item.docId() == null) continue;
                    Map<String, Integer> ranks = rankMap.computeIfAbsent(
                            item.docId(), id -> new LinkedHashMap<>());
                    if (ranks.containsKey(channel.getKey())) continue;
                    int rank = i + 1;
                    ranks.put(channel.getKey(), rank);
                    scores.merge(item.docId(), 1.0 / (k + rank), Double::sum);
                }
            }
        }
        List<Fused> out = new ArrayList<>();
        for (Map.Entry<String, Double> e : scores.entrySet()) {
            out.add(new Fused(e.getKey(), e.getValue(), rankMap.get(e.getKey())));
        }
        out.sort(Comparator.comparingDouble(Fused::rrfScore).reversed());
        return out;
    }
}
