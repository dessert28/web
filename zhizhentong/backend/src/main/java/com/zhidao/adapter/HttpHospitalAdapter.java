package com.zhidao.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhidao.his.HisSignature;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 基于 HTTP JSON 契约（{@link HospitalIntegrationContract}）的院区适配器实现。
 *
 * <p>使用 Spring {@link RestClient} 调用院方接口，所有请求均附带：
 * <ul>
 *   <li>{@code X-App-Key}：院方分配的应用标识</li>
 *   <li>{@code X-Timestamp}：秒级时间戳</li>
 *   <li>{@code X-Nonce}：请求随机串</li>
 *   <li>{@code X-Signature}：按 {@link HisSignature} 计算的 HMAC-SHA256 十六进制小写签名</li>
 * </ul>
 *
 * <p>重试策略：仅对可重试故障（5xx、网络/超时异常、契约错误码 5000）最多重试 {@code maxRetries} 次，
 * 并在下单重试时严格复用同一个 {@code requestId} 保证幂等；
 * 对号满（1003 / 409）、鉴权失败（401 / 2001）等 4xx 客户端错误不重试。
 */
@Slf4j
public class HttpHospitalAdapter implements HospitalAdapter {

    private static final DateTimeFormatter ISO_DT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(3);
    private static final int DEFAULT_MAX_RETRIES = 2;

    static final String MSG_SLOT_FULL = "该时段号源已满，请换个时间";
    static final String MSG_UNAVAILABLE = "院方接口暂时不可用，请稍后重试";
    static final String MSG_AUTH_FAILED = "院方认证失败（签名或 AppKey 无效）";

    private final String hospitalCode;
    private final String displayName;
    private final String baseUrl;
    private final String appKey;
    private final String appSecret;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final int maxRetries;
    private final String simFault;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public HttpHospitalAdapter(
            String hospitalCode,
            String displayName,
            String baseUrl,
            String appKey,
            String appSecret) {
        this(hospitalCode, displayName, baseUrl, appKey, appSecret,
                DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT, DEFAULT_MAX_RETRIES, null);
    }

    public HttpHospitalAdapter(
            String hospitalCode,
            String displayName,
            String baseUrl,
            String appKey,
            String appSecret,
            Duration connectTimeout,
            Duration readTimeout,
            int maxRetries) {
        this(hospitalCode, displayName, baseUrl, appKey, appSecret,
                connectTimeout, readTimeout, maxRetries, null);
    }

    public HttpHospitalAdapter(
            String hospitalCode,
            String displayName,
            String baseUrl,
            String appKey,
            String appSecret,
            Duration connectTimeout,
            Duration readTimeout,
            int maxRetries,
            String simFault) {
        this.hospitalCode = hospitalCode;
        this.displayName = displayName;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.appKey = appKey;
        this.appSecret = appSecret;
        this.connectTimeout = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
        this.readTimeout = readTimeout == null ? DEFAULT_READ_TIMEOUT : readTimeout;
        this.maxRetries = Math.max(0, maxRetries);
        this.simFault = simFault;
        this.objectMapper = new ObjectMapper();
        this.restClient = buildRestClient(this.connectTimeout, this.readTimeout);
    }

    /** 返回附带测试故障注入头（{@code X-Sim-Fault}）的副本，仅用于测试 */
    public HttpHospitalAdapter withSimFault(String fault) {
        return new HttpHospitalAdapter(
                hospitalCode, displayName, baseUrl, appKey, appSecret,
                connectTimeout, readTimeout, maxRetries, fault);
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("baseUrl 不能为空");
        }
        String trimmed = raw.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }

    private static RestClient buildRestClient(Duration connectTimeout, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public String hospitalCode() {
        return hospitalCode;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Set<String> departments() {
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/departments")
                .build()
                .encode()
                .toUri();
        CallOutcome outcome = executeWithRetry(HttpMethod.GET, uri, "");
        if (!outcome.ok()) {
            log.warn("获取院区科室目录失败 hospital={} reason={}", hospitalCode, outcome.message());
            return Set.of();
        }
        JsonNode data = outcome.data();
        if (data == null || !data.isArray()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (JsonNode item : data) {
            if (item.isTextual()) {
                result.add(item.asText());
            } else if (item.isObject()) {
                boolean enabled = !item.has("enabled") || item.path("enabled").asBoolean(true);
                String name = item.path("name").asText("");
                if (enabled && !name.isBlank()) {
                    result.add(name);
                }
            }
        }
        return Set.copyOf(result);
    }

    @Override
    public boolean reportsLiveAvailability() {
        return true;
    }

    @Override
    public List<Slot> querySlots(String department, LocalDate date) {
        if (department == null || department.isBlank() || date == null) {
            return List.of();
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/slots")
                .queryParam("department", department)
                .queryParam("date", date.toString())
                .build()
                .encode()
                .toUri();
        CallOutcome outcome = executeWithRetry(HttpMethod.GET, uri, "");
        if (!outcome.ok()) {
            log.warn("查询院方号源失败 hospital={} department={} date={} reason={}",
                    hospitalCode, department, date, outcome.message());
            return List.of();
        }
        JsonNode data = outcome.data();
        if (data == null || !data.isArray()) {
            return List.of();
        }
        List<Slot> slots = new ArrayList<>();
        for (JsonNode item : data) {
            String vtRaw = item.path("visitTime").asText("");
            if (vtRaw.isBlank()) {
                continue;
            }
            LocalDateTime visitTime = LocalDateTime.parse(vtRaw, ISO_DT);
            String doctorName = item.path("doctorName").asText("普通门诊");
            int remaining = item.path("remaining").asInt(0);
            slots.add(new Slot(visitTime, doctorName, remaining));
        }
        return slots;
    }

    @Override
    public BookingResult book(String department, LocalDateTime visitTime) {
        return book(department, visitTime, UUID.randomUUID().toString());
    }

    /**
     * 使用指定的幂等键 {@code requestId} 下单。
     * 发生可重试故障时严格复用同一 {@code requestId}，避免重复占号。
     */
    public BookingResult book(String department, LocalDateTime visitTime, String requestId) {
        if (department == null || department.isBlank() || visitTime == null) {
            return BookingResult.fail("科室与就诊时间不能为空");
        }
        String effectiveRequestId = (requestId == null || requestId.isBlank())
                ? UUID.randomUUID().toString()
                : requestId;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", effectiveRequestId);
        payload.put("department", department);
        payload.put("visitTime", visitTime.format(ISO_DT));
        payload.put("patient", Map.of("name", "脱敏患者"));

        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            return BookingResult.fail("构建院方下单请求失败：" + e.getMessage());
        }

        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/bookings")
                .build()
                .encode()
                .toUri();
        CallOutcome outcome = executeWithRetry(HttpMethod.POST, uri, bodyJson);
        if (!outcome.ok()) {
            return BookingResult.fail(outcome.message());
        }

        JsonNode data = outcome.data();
        String orderNo = data == null ? "" : data.path("orderNo").asText("");
        if (orderNo.isBlank()) {
            return BookingResult.fail(MSG_UNAVAILABLE);
        }
        return BookingResult.ok(orderNo);
    }

    @Override
    public BookingResult cancel(String externalOrderNo) {
        if (externalOrderNo == null || externalOrderNo.isBlank()) {
            return BookingResult.fail("单号为空");
        }
        String bodyJson;
        try {
            bodyJson = objectMapper.writeValueAsString(Map.of("reason", "患者主动取消"));
        } catch (Exception e) {
            bodyJson = "{\"reason\":\"患者主动取消\"}";
        }

        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/bookings/{orderNo}/cancel")
                .buildAndExpand(externalOrderNo)
                .encode()
                .toUri();
        CallOutcome outcome = executeWithRetry(HttpMethod.POST, uri, bodyJson);
        if (!outcome.ok()) {
            return BookingResult.fail(outcome.message());
        }
        return BookingResult.ok(externalOrderNo);
    }

    @Override
    public Optional<QueueInfo> queryQueue(String externalOrderNo) {
        if (externalOrderNo == null || externalOrderNo.isBlank()) {
            return Optional.empty();
        }
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl + "/queue")
                .queryParam("orderNo", externalOrderNo)
                .build()
                .encode()
                .toUri();
        CallOutcome outcome = executeWithRetry(HttpMethod.GET, uri, "");
        if (!outcome.ok()) {
            log.warn("查询院方队列失败 hospital={} orderNo={} reason={}",
                    hospitalCode, externalOrderNo, outcome.message());
            return Optional.empty();
        }
        JsonNode data = outcome.data();
        if (data == null || !data.isObject()) {
            return Optional.empty();
        }
        try {
            String queueNo = data.path("queueNo").asText(null);
            String pickupCode = data.path("pickupCode").asText(queueNo);
            String state = data.path("state").asText("WAITING");
            String currentCalled = data.path("currentCalledNo").asText(null);
            Integer ahead = data.has("aheadCount") && !data.path("aheadCount").isNull()
                    ? data.path("aheadCount").asInt() : null;
            Integer wait = data.has("estimatedWaitMinutes") && !data.path("estimatedWaitMinutes").isNull()
                    ? data.path("estimatedWaitMinutes").asInt() : null;
            String room = data.path("room").asText(null);
            LocalDateTime updatedAt = null;
            String updatedRaw = data.path("updatedAt").asText("");
            if (!updatedRaw.isBlank()) {
                try {
                    updatedAt = LocalDateTime.parse(updatedRaw, ISO_DT);
                } catch (RuntimeException ignored) {
                    updatedAt = null;
                }
            }
            return Optional.of(new QueueInfo(
                    externalOrderNo, queueNo, pickupCode, state, currentCalled,
                    ahead, wait, room, updatedAt == null ? LocalDateTime.now() : updatedAt));
        } catch (RuntimeException e) {
            log.warn("解析院方队列响应失败 hospital={} orderNo={}: {}", hospitalCode, externalOrderNo, e.getMessage());
            return Optional.empty();
        }
    }

    private CallOutcome executeWithRetry(HttpMethod method, URI uri, String body) {
        String signPath = uri.getRawPath();
        if (signPath == null || signPath.isBlank()) {
            signPath = "/";
        }
        String safeBody = body == null ? "" : body;

        CallOutcome lastOutcome = CallOutcome.fail(false, MSG_UNAVAILABLE);
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            CallOutcome outcome = executeOnce(method, uri, signPath, safeBody);
            if (outcome.ok() || !outcome.retryable()) {
                return outcome;
            }
            lastOutcome = outcome;
            if (attempt < maxRetries) {
                log.warn("院方 HTTP 调用可重试失败，准备第 {} 次重试: method={} uri={} reason={}",
                        attempt + 1, method, uri, outcome.message());
            }
        }
        return lastOutcome;
    }

    private CallOutcome executeOnce(HttpMethod method, URI uri, String signPath, String body) {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String nonce = UUID.randomUUID().toString();
        String signature = HisSignature.sign(appSecret, method.name(), signPath, timestamp, nonce, body);

        try {
            RestClient.RequestBodySpec spec = restClient
                    .method(method)
                    .uri(uri)
                    .header("X-App-Key", appKey)
                    .header("X-Timestamp", timestamp)
                    .header("X-Nonce", nonce)
                    .header("X-Signature", signature);

            if (simFault != null && !simFault.isBlank()) {
                spec = spec.header("X-Sim-Fault", simFault);
            }
            if (method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH) {
                spec = spec.header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .body(body);
            }

            ResponseEntity<String> response = spec.retrieve().toEntity(String.class);
            return interpretResponse(response.getStatusCode().value(), response.getBody());
        } catch (RestClientResponseException ex) {
            return interpretResponse(
                    ex.getStatusCode().value(),
                    ex.getResponseBodyAsString(StandardCharsets.UTF_8));
        } catch (ResourceAccessException ex) {
            log.warn("院方接口网络或超时异常 uri={}: {}", uri, ex.getMessage());
            return CallOutcome.fail(true, MSG_UNAVAILABLE);
        } catch (Exception ex) {
            log.warn("院方接口调用异常 uri={}: {}", uri, ex.getMessage());
            return CallOutcome.fail(false, MSG_UNAVAILABLE);
        }
    }

    private CallOutcome interpretResponse(int httpStatus, String rawBody) {
        JsonNode root = parseJsonQuietly(rawBody);
        int code = root != null && root.has("code") ? root.path("code").asInt(-1) : -1;
        String serverMsg = root != null ? root.path("message").asText("") : "";

        // 401 或签名/AppKey 错误：不可重试
        if (httpStatus == 401 || code == 2001 || code == 40100) {
            return CallOutcome.fail(false, MSG_AUTH_FAILED);
        }
        // 1003 SLOT_FULL 或 409：号已满，不可重试
        if (code == 1003 || httpStatus == 409) {
            return CallOutcome.fail(false, MSG_SLOT_FULL);
        }
        // 5xx 或 5000 INTERNAL_ERROR：可重试
        if (httpStatus >= 500 || code == 5000) {
            return CallOutcome.fail(true, MSG_UNAVAILABLE);
        }
        // 其他 4xx 客户端错误：不可重试
        if (httpStatus >= 400 && httpStatus < 500) {
            String msg = serverMsg.isBlank() ? "院方请求被拒绝（HTTP " + httpStatus + "）" : serverMsg;
            return CallOutcome.fail(false, msg);
        }
        // HTTP 2xx，检查契约信封 code
        if (code == 0 && root != null) {
            return CallOutcome.success(root.get("data"));
        }
        String msg = serverMsg.isBlank() ? MSG_UNAVAILABLE : serverMsg;
        return CallOutcome.fail(false, msg);
    }

    private JsonNode parseJsonQuietly(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(rawBody);
        } catch (Exception ignored) {
            return null;
        }
    }

    private record CallOutcome(boolean ok, boolean retryable, JsonNode data, String message) {
        static CallOutcome success(JsonNode data) {
            return new CallOutcome(true, false, data, null);
        }

        static CallOutcome fail(boolean retryable, String message) {
            return new CallOutcome(false, retryable, null, message);
        }
    }
}
