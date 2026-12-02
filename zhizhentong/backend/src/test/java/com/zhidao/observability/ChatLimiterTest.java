package com.zhidao.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 三层限流的判定顺序、边界与租约语义。
 *
 * <p>时钟是注入的：日额度按天重置、重试秒数这些行为都跟时间强相关，
 * 用真实时钟写出来的测试要么跑 24 小时，要么只能断言"大概"。
 */
class ChatLimiterTest {

    private final AtomicLong now = new AtomicLong(1_700_000_000_000L);

    private ChatLimiter limiter(int perIp, int daily, int concurrent) {
        return new ChatLimiter("test", perIp, daily, concurrent, false, now::get);
    }

    @Test
    @DisplayName("单 IP：第 21 次被挡，前 20 次放行")
    void perIpWindow() {
        ChatLimiter l = limiter(20, 0, 0);
        for (int i = 0; i < 20; i++) {
            ChatLimiter.Lease lease = l.enter("1.1.1.1");
            assertThat(lease.ok()).as("第 %d 次应放行", i + 1).isTrue();
        }
        ChatLimiter.Lease blocked = l.enter("1.1.1.1");
        assertThat(blocked.ok()).isFalse();
        assertThat(blocked.reason()).isEqualTo(ChatLimiter.REASON_RATE);
    }

    @Test
    @DisplayName("重试秒数取「最早那次过期还要多久」，不是固定 60")
    void retryAfterIsExact() {
        ChatLimiter l = limiter(3, 0, 0);
        l.enter("ip");
        now.addAndGet(1_000); // 第一次发生在 1 秒前
        l.enter("ip");
        l.enter("ip");
        ChatLimiter.Lease blocked = l.enter("ip");
        assertThat(blocked.ok()).isFalse();
        // 最早那次还有 59 秒过期：(60000 - 1000 + 999) / 1000 = 59
        assertThat(blocked.retryAfterSec()).isEqualTo(59);
        assertThat(blocked.retryAfterSec()).isLessThan(60);
    }

    @Test
    @DisplayName("一个 IP 被挡不影响另一个 IP")
    void ipsAreIndependent() {
        ChatLimiter l = limiter(2, 0, 0);
        l.enter("a");
        l.enter("a");
        assertThat(l.enter("a").ok()).isFalse();
        assertThat(l.enter("b").ok()).isTrue();
    }

    @Test
    @DisplayName("滑窗会滑动：60 秒后额度恢复")
    void windowSlides() {
        ChatLimiter l = limiter(2, 0, 0);
        l.enter("ip");
        l.enter("ip");
        assertThat(l.enter("ip").ok()).isFalse();
        now.addAndGet(60_001);
        assertThat(l.enter("ip").ok()).isTrue();
    }

    @Test
    @DisplayName("日额度用尽 → quota，且 reason 不是 rate")
    void dailyQuota() {
        ChatLimiter l = limiter(1_000, 2, 0);
        assertThat(l.enter("a").ok()).isTrue();
        assertThat(l.enter("b").ok()).isTrue();
        ChatLimiter.Lease blocked = l.enter("c");
        assertThat(blocked.ok()).isFalse();
        // 并发/单 IP 都没满，被挡只能是因为日额度 —— 提示语才不会误导用户
        assertThat(blocked.reason()).isEqualTo(ChatLimiter.REASON_QUOTA);
        assertThat(blocked.message()).contains("明日");
    }

    @Test
    @DisplayName("跨天自动归零")
    void quotaResetsNextDay() {
        ChatLimiter l = limiter(1_000, 1, 0);
        assertThat(l.enter("a").ok()).isTrue();
        assertThat(l.enter("a").ok()).isFalse();
        now.addAndGet(24 * 3600 * 1000L);
        assertThat(l.enter("a").ok()).isTrue();
    }

    @Test
    @DisplayName("并发上限：名额没还就进不来，还了就进得来")
    void concurrencyGate() {
        ChatLimiter l = limiter(0, 0, 1);
        ChatLimiter.Lease first = l.enter("a");
        assertThat(first.ok()).isTrue();

        ChatLimiter.Lease second = l.enter("b");
        assertThat(second.ok()).isFalse();
        assertThat(second.reason()).isEqualTo(ChatLimiter.REASON_CONCURRENCY);

        first.close();
        assertThat(l.enter("b").ok()).isTrue();
    }

    @Test
    @DisplayName("租约重复 close 只还一次，不会把并发数减成负数")
    void leaseCloseIsIdempotent() {
        ChatLimiter l = limiter(0, 0, 1);
        ChatLimiter.Lease lease = l.enter("a");
        lease.close();
        lease.close();
        lease.close();

        // 如果真的减了三次，inflight 会是 -2，后面这条会"永远有空位"——测不出来。
        // 所以再占一个名额，确认此时确实是满的。
        ChatLimiter.Lease again = l.enter("a");
        assertThat(again.ok()).isTrue();
        assertThat(l.enter("b").ok()).isFalse();
        again.close();
    }

    @Test
    @DisplayName("判定顺序：并发先于额度先于单 IP")
    void orderOfReasons() {
        // 三个条件同时满足时，报出来的必须是第一个（最便宜、最贴近真实原因）
        ChatLimiter l = limiter(1, 1, 1);
        ChatLimiter.Lease held = l.enter("ip");   // 占满并发 + 用掉额度 + 用掉单 IP
        assertThat(held.ok()).isTrue();
        assertThat(l.enter("ip").reason()).isEqualTo(ChatLimiter.REASON_CONCURRENCY);
    }

    @Test
    @DisplayName("被拒绝的请求不占用额度")
    void rejectedDoesNotConsume() {
        ChatLimiter l = limiter(1, 10, 0);
        l.enter("ip");
        for (int i = 0; i < 5; i++) {
            assertThat(l.enter("ip").ok()).isFalse();
        }
        assertThat(l.stats().get("usedToday")).isEqualTo(1L);
    }

    @Test
    @DisplayName("stats 只给聚合值")
    void statsShape() {
        ChatLimiter l = limiter(5, 100, 3);
        l.enter("a");
        var s = l.stats();
        assertThat(s).containsKeys("inflight", "usedToday", "dailyQuota", "ips");
        assertThat(s.get("dailyQuota")).isEqualTo(100);
        assertThat(s.get("ips")).isEqualTo(1);
    }

    @Test
    @DisplayName("桶数量超阈值时清理过期 IP，不会无限增长")
    void sweepExpiredBuckets() {
        ChatLimiter l = limiter(5, 0, 0);
        List<String> ips = new ArrayList<>();
        for (int i = 0; i < 5_100; i++) {
            ips.add("10.0." + (i / 256) + "." + (i % 256));
        }
        for (String ip : ips) {
            l.enter(ip);
        }
        int before = (int) l.stats().get("ips");
        assertThat(before).isGreaterThan(5_000);

        // 时间越过窗口后再进一个新 IP，会触发 sweep，把 5100 个过期桶全清掉
        now.addAndGet(120_000);
        l.enter("192.168.0.1");
        int after = (int) l.stats().get("ips");
        assertThat(after).isLessThan(before);
        assertThat(after).isLessThan(100);
    }
}
