package com.zhidao.adapter;

import com.zhidao.his.HisSignature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 院区接入契约与真实签名实现的一致性。
 *
 * <p>契约通过 /api/bookings/integration-contract 对外暴露，医院按它实现验签；
 * 这里锁住签名头与签名串描述，避免契约再次停留在旧协议上。
 */
@DisplayName("院区接入契约：签名说明与 HisSignature 一致")
class HospitalIntegrationContractTest {

    @Test
    @DisplayName("认证头齐全，时间戳为秒级并带 X-Nonce")
    void authHeadersMatchImplementation() {
        Map<String, String> headers = headerDescriptions();

        assertThat(headers.keySet()).containsExactly(
                "X-App-Key", "X-Timestamp", "X-Nonce", "X-Signature", "Content-Type");
        assertThat(headers.get("X-Timestamp")).contains("秒级").doesNotContain("毫秒");
        assertThat(headers.get("X-Timestamp")).contains("5 分钟");
        assertThat(HisSignature.TIMESTAMP_TOLERANCE_SECONDS).isEqualTo(300);
        assertThat(headers.get("X-Nonce")).contains("一次性");
        assertThat(headers.get("X-Signature"))
                .contains("METHOD\\nPATH\\nTIMESTAMP\\nNONCE\\nSHA256(body)")
                .doesNotContain("appKey + timestamp + body");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> headerDescriptions() {
        Map<String, Object> auth = (Map<String, Object>) HospitalIntegrationContract.describe().get("auth");
        List<Map<String, Object>> headers = (List<Map<String, Object>>) auth.get("headers");
        return headers.stream().collect(
                java.util.stream.Collectors.toMap(
                        h -> (String) h.get("name"),
                        h -> (String) h.get("desc"),
                        (a, b) -> a,
                        java.util.LinkedHashMap::new));
    }
}
