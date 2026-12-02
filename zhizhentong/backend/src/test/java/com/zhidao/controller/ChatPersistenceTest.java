package com.zhidao.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhidao.agent.ChatRequest;
import com.zhidao.entity.ChatMessage;
import com.zhidao.entity.SysUser;
import com.zhidao.mapper.ChatMessageMapper;
import com.zhidao.mapper.SysUserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 每轮对话落库 —— 迁移后一直缺的那一段。
 *
 * <p>症状很隐蔽：对话本身完全正常，但只要刷新页面，聊天记录就是空的。
 * 落库能力（{@code ChatService.append}）一直都在，只是编排器从没调用过。
 *
 * <p><b>为什么直接调 Controller 而不走 MockMvc</b>：SseEmitter 是异步响应，
 * MockMvc 默认的 PrintingResultHandler 会在异步期间去遍历响应头，
 * 抛 ConcurrentModificationException —— 那是测试框架的问题，不是被测代码的。
 * 这里只关心"有没有写库"，绕过这一层反而更贴近单元边界。
 *
 * <p>落库发生在 SSE 的推送线程里，调用返回时未必写完 ——
 * 用轮询等，而不是 sleep 一个拍脑袋的数字。
 */
@SpringBootTest
class ChatPersistenceTest {

    @Autowired
    private ChatController controller;

    @Autowired
    private ChatMessageMapper chatMapper;

    @Autowired
    private SysUserMapper userMapper;

    private long demoUserId() {
        SysUser u = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "demo"));
        assertThat(u).as("种子数据里的演示账号应当在").isNotNull();
        return u.getId();
    }

    /** userId 为 null 表示匿名访问（不带令牌） */
    private void chat(Long userId, String text, String sessionId) {
        ChatRequest req = new ChatRequest();
        req.setText(text);
        req.setSessionId(sessionId);
        req.setTurnId("t-" + System.nanoTime());
        if (userId != null) {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(userId, null, List.of()));
        }
        try {
            controller.chat(req, new MockHttpServletRequest());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private List<ChatMessage> rows(String sessionId) {
        return chatMapper.selectList(new LambdaQueryWrapper<ChatMessage>()
                .eq(ChatMessage::getSessionId, sessionId)
                .orderByAsc(ChatMessage::getId));
    }

    private List<ChatMessage> awaitRows(String sessionId, int expected) throws InterruptedException {
        for (int i = 0; i < 80; i++) {
            List<ChatMessage> rows = rows(sessionId);
            if (rows.size() >= expected) {
                return rows;
            }
            Thread.sleep(50);
        }
        return rows(sessionId);
    }

    @Test
    @DisplayName("登录用户一轮对话落两条，turn_id 相同、角色正确")
    void savesTurnForLoggedInUser() throws Exception {
        String sid = "persist-ok-" + System.nanoTime();
        chat(demoUserId(), "我咳嗽好几天了", sid);

        List<ChatMessage> rows = awaitRows(sid, 2);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getRole()).isEqualTo(ChatMessage.ROLE_USER);
        assertThat(rows.get(0).getContent()).contains("咳嗽");
        assertThat(rows.get(1).getRole()).isEqualTo(ChatMessage.ROLE_ASSISTANT);
        assertThat(rows.get(1).getContent()).isNotBlank();
        // 配对键必须一致，否则前端还原对话时会整体错行
        assertThat(rows.get(0).getTurnId()).isNotNull();
        assertThat(rows.get(0).getTurnId()).isEqualTo(rows.get(1).getTurnId());
    }

    @Test
    @DisplayName("匿名用户不落库（导诊匿名可用，但没有身份就不写，也不伪造 demo 账号）")
    void anonymousIsSkipped() throws Exception {
        String sid = "persist-anon-" + System.nanoTime();
        chat(null, "我咳嗽好几天了", sid);
        Thread.sleep(800);
        assertThat(rows(sid)).isEmpty();
    }

    @Test
    @DisplayName("红线短路只留用户那句话，不留空气泡")
    void redFlagSavesOnlyUserMessage() throws Exception {
        String sid = "persist-red-" + System.nanoTime();
        chat(demoUserId(), "胸口疼得厉害", sid);

        awaitRows(sid, 1);
        Thread.sleep(300);
        List<ChatMessage> rows = rows(sid);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getRole()).isEqualTo(ChatMessage.ROLE_USER);
    }

    @Test
    @DisplayName("没有 sessionId 就无从还原成一段对话，不写")
    void noSessionIdIsSkipped() throws Exception {
        long uid = demoUserId();
        long before = chatMapper.selectCount(null);

        ChatRequest req = new ChatRequest();
        req.setText("我咳嗽好几天了");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(uid, null, List.of()));
        try {
            controller.chat(req, new MockHttpServletRequest());
        } finally {
            SecurityContextHolder.clearContext();
        }
        Thread.sleep(800);
        // 前后总行数不变 = 一条都没写（并发写不进这个断言，因为本类用例串行执行）
        assertThat(chatMapper.selectCount(null)).isEqualTo(before);
    }

    @Test
    @DisplayName("落库前再脱敏一次：手机号不能原样进库")
    void redactsBeforePersisting() throws Exception {
        String sid = "persist-pii-" + System.nanoTime();
        chat(demoUserId(), "我咳嗽好几天了，有事打 13800138000", sid);

        List<ChatMessage> rows = awaitRows(sid, 1);
        assertThat(rows).isNotEmpty();
        assertThat(rows.get(0).getContent())
                .doesNotContain("13800138000")
                .contains("138");
    }
}
