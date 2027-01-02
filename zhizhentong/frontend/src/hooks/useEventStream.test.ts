/* ------------------------------------------------------------------
 * useEventStream 单元测试
 *
 * 覆盖：
 *   1. parseFrames 半帧拼接、注释行与多行 data 处理
 *   2. restoreTurns 按 turnId 配对与孤儿消息保留
 *   3. lowScoreStreak 随 review_trace (retry / pass) 递增与归零
 *   4. history 滑动窗口仅保留脱敏后的 question 与回复、最多 6 条（3 轮）
 *   5. 离线暂存 pendingOffline 与恢复联网后 resendOffline / dismissOffline
 *   6. reset() 清空 turns、session slots/round、lowScoreStreak、history 与 pendingOffline
 * ------------------------------------------------------------------ */

import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { compressHistoryEvicted, parseFrames, restoreTurns, useEventStream } from './useEventStream';
import type { ChatHistoryItem } from '../lib/api';

const mockGetChatHistory = vi.fn<() => Promise<{ ok: true; data: ChatHistoryItem[] }>>();
const mockClearChatHistory = vi.fn<(sessionId: string) => Promise<void>>();
const mockCurrentToken = vi.fn<() => string | null>(() => null);
const mockGetSelectedMemberId = vi.fn<() => string>(() => '0');

vi.mock('../lib/api', () => ({
  getChatHistory: (...args: []) => mockGetChatHistory(...args),
  clearChatHistory: (sessionId: string) => mockClearChatHistory(sessionId),
  currentToken: () => mockCurrentToken(),
  getSelectedMemberId: () => mockGetSelectedMemberId(),
}));

interface ChatRequestBody {
  turnId: string;
  sessionId: string;
  text: string;
  question: string;
  facts?: Record<string, unknown>;
  knownSlots: Record<string, unknown>;
  round: number;
  lowScoreStreak: number;
  history: Array<{ role: 'user' | 'assistant'; text: string; ts: number }>;
  memorySummary?: string;
}

/** 构造返回 SSE 帧流的假 Response */
function createSseResponse(chunks: string[]): Response {
  const encoder = new TextEncoder();
  let index = 0;
  const stream = new ReadableStream<Uint8Array>({
    pull(controller) {
      if (index < chunks.length) {
        controller.enqueue(encoder.encode(chunks[index]));
        index += 1;
      } else {
        controller.close();
      }
    },
  });
  return new Response(stream, {
    status: 200,
    headers: { 'Content-Type': 'text/event-stream' },
  });
}

function encodeEvents(events: Array<Record<string, unknown>>): string[] {
  return [
    events
      .map((evt) => `event: ${String(evt.type ?? 'message')}\ndata: ${JSON.stringify(evt)}\n\n`)
      .join(''),
  ];
}

function parseChatBody(call: unknown[]): ChatRequestBody {
  const init = call[1] as RequestInit | undefined;
  return JSON.parse(String(init?.body ?? '{}')) as ChatRequestBody;
}

describe('parseFrames', () => {
  it('能把跨两次读取切开的半帧拼回完整帧，并跳过注释行', () => {
    const chunk1 = ': keepalive\n\nevent: token\ndata: {"type":"token",';
    const chunk2 = '"text":"你好"}\n\n';

    const [frames1, rest1] = parseFrames(chunk1);
    expect(frames1).toEqual([]);
    expect(rest1).toBe('event: token\ndata: {"type":"token",');

    const [frames2, rest2] = parseFrames(rest1 + chunk2);
    expect(rest2).toBe('');
    expect(frames2).toEqual([{ event: 'token', data: '{"type":"token","text":"你好"}' }]);
  });

  it('忽略纯注释块与空块，支持多行 data', () => {
    const raw = ': ping\n\n\n\nevent: custom\ndata: line1\ndata: line2\n\n';
    const [frames, rest] = parseFrames(raw);
    expect(rest).toBe('');
    expect(frames).toEqual([{ event: 'custom', data: 'line1\nline2' }]);
  });
});

describe('restoreTurns', () => {
  it('按 turnId 配对问答，并保留没有回复的孤儿 user turn', () => {
    const items: ChatHistoryItem[] = [
      { id: 1, turnId: 't1', role: 'user', content: '头疼三天了', createdAt: '2026-01-01T00:00:00Z' },
      { id: 2, turnId: 't2', role: 'user', content: '没有回复的问题', createdAt: '2026-01-01T00:00:01Z' },
      { id: 3, turnId: 't1', role: 'assistant', content: '建议挂神经内科', createdAt: '2026-01-01T00:00:02Z' },
      { id: 4, turnId: 't3', role: 'assistant', content: '被截断的孤儿回复', createdAt: '2026-01-01T00:00:03Z' },
    ];

    const turns = restoreTurns(items);
    expect(turns).toHaveLength(3);
    expect(turns[0]).toMatchObject({
      turnId: 't1',
      userText: '头疼三天了',
      text: '建议挂神经内科',
      status: 'done',
    });
    expect(turns[1]).toMatchObject({
      turnId: 't2',
      userText: '没有回复的问题',
      text: '',
      status: 'done',
    });
    expect(turns[2]).toMatchObject({
      turnId: 't3',
      userText: '',
      text: '被截断的孤儿回复',
      status: 'done',
    });
  });
});

describe('useEventStream', () => {
  let online = true;
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    online = true;
    localStorage.clear();
    mockGetChatHistory.mockResolvedValue({ ok: true, data: [] });
    mockClearChatHistory.mockResolvedValue(undefined);
    mockCurrentToken.mockReturnValue(null);
    mockGetSelectedMemberId.mockReturnValue('0');

    vi.spyOn(window.navigator, 'onLine', 'get').mockImplementation(() => online);

    fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('跳过畸形 JSON 帧而不中断本轮流式解析', async () => {
    fetchMock.mockResolvedValueOnce(
      createSseResponse([
        'event: token\ndata: {bad json\n\n',
        'event: token\ndata: {"type":"token","text":"正常回复"}\n\n',
        'event: done\ndata: {"type":"done","turnId":"t1","elapsedMs":10,"degraded":false}\n\n',
      ]),
    );

    const { result } = renderHook(() => useEventStream());
    await act(async () => {
      await result.current.send({ text: '头晕' });
    });

    expect(result.current.turns).toHaveLength(1);
    expect(result.current.turns[0]?.status).toBe('done');
    expect(result.current.turns[0]?.text).toBe('正常回复');
  });

  it('登录态且选择家庭成员时向 /api/chat 附带 Authorization 与 X-Member-Id', async () => {
    mockCurrentToken.mockReturnValue('user-token-xyz');
    mockGetSelectedMemberId.mockReturnValue('5');
    fetchMock.mockResolvedValueOnce(
      createSseResponse(
        encodeEvents([{ type: 'done', turnId: 't-auth', elapsedMs: 5, degraded: false }]),
      ),
    );

    const { result } = renderHook(() => useEventStream());
    await act(async () => {
      await result.current.send({ text: '头晕' });
    });

    const init = fetchMock.mock.calls[0]?.[1] as RequestInit | undefined;
    expect(init?.headers).toEqual({
      'Content-Type': 'application/json',
      Authorization: 'Bearer user-token-xyz',
      'X-Member-Id': '5',
    });
  });

  it('根据 review_trace 的 retry / pass 递增和重置 lowScoreStreak', async () => {
    fetchMock
      .mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            {
              type: 'review_trace',
              scores: { safety: 3, relevance: 3, completeness: 3, tone: 3 },
              action: 'retry',
            },
            { type: 'token', text: '第一次回复' },
            { type: 'done', turnId: 't1', elapsedMs: 10, degraded: false },
          ]),
        ),
      )
      .mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            {
              type: 'review_trace',
              scores: { safety: 2, relevance: 2, completeness: 2, tone: 2 },
              action: 'retry',
            },
            { type: 'token', text: '第二次回复' },
            { type: 'done', turnId: 't2', elapsedMs: 10, degraded: false },
          ]),
        ),
      )
      .mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            {
              type: 'review_trace',
              scores: { safety: 5, relevance: 5, completeness: 5, tone: 5 },
              action: 'pass',
            },
            { type: 'token', text: '第三次回复' },
            { type: 'done', turnId: 't3', elapsedMs: 10, degraded: false },
          ]),
        ),
      )
      .mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            { type: 'token', text: '第四次回复' },
            { type: 'done', turnId: 't4', elapsedMs: 10, degraded: false },
          ]),
        ),
      );

    const { result } = renderHook(() => useEventStream());

    await act(async () => {
      await result.current.send({ text: '问题1' });
    });
    await act(async () => {
      await result.current.send({ text: '问题2' });
    });
    await act(async () => {
      await result.current.send({ text: '问题3' });
    });
    await act(async () => {
      await result.current.send({ text: '问题4' });
    });

    expect(fetchMock).toHaveBeenCalledTimes(4);
    expect(parseChatBody(fetchMock.mock.calls[0] ?? []).lowScoreStreak).toBe(0);
    expect(parseChatBody(fetchMock.mock.calls[1] ?? []).lowScoreStreak).toBe(1);
    expect(parseChatBody(fetchMock.mock.calls[2] ?? []).lowScoreStreak).toBe(2);
    expect(parseChatBody(fetchMock.mock.calls[3] ?? []).lowScoreStreak).toBe(0);
  });

  it('history 仅包含脱敏后的 question 与回复，且上限为 6 条（3 轮）', async () => {
    for (let i = 1; i <= 5; i += 1) {
      fetchMock.mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            { type: 'token', text: `回复${i}` },
            { type: 'done', turnId: `t${i}`, elapsedMs: 10, degraded: false },
          ]),
        ),
      );
    }

    const { result } = renderHook(() => useEventStream());

    await act(async () => {
      await result.current.send({
        text: '我叫张三，电话13812345678，头疼',
        context: '【我的健康档案】30岁；慢病：高血压',
      });
    });

    for (let i = 2; i <= 5; i += 1) {
      await act(async () => {
        await result.current.send({ text: `第${i}轮症状` });
      });
    }

    const secondReq = parseChatBody(fetchMock.mock.calls[1] ?? []);
    expect(secondReq.history).toHaveLength(2);
    expect(secondReq.history[0]?.role).toBe('user');
    // 不含未脱敏手机号，也不含 context 档案前缀
    expect(secondReq.history[0]?.text).not.toContain('13812345678');
    expect(secondReq.history[0]?.text).not.toContain('我的健康档案');
    expect(secondReq.history[1]?.role).toBe('assistant');
    expect(secondReq.history[1]?.text).toBe('回复1');

    // 第 5 轮发出时，history 仅保留最近 3 轮（第 2、3、4 轮）共 6 条
    const fifthReq = parseChatBody(fetchMock.mock.calls[4] ?? []);
    expect(fifthReq.history).toHaveLength(6);
    expect(fifthReq.history.map((item) => item.text)).toEqual([
      '第2轮症状',
      '回复2',
      '第3轮症状',
      '回复3',
      '第4轮症状',
      '回复4',
    ]);
  });

  it('第 5 轮请求携带 6 条窗口与脱敏后的被淘汰 memorySummary，reset() 后清空省略该字段', async () => {
    for (let i = 1; i <= 6; i += 1) {
      fetchMock.mockResolvedValueOnce(
        createSseResponse(
          encodeEvents([
            { type: 'token', text: `回复${i}：建议按需完善检查` },
            { type: 'done', turnId: `t${i}`, elapsedMs: 10, degraded: false },
          ]),
        ),
      );
    }

    const { result } = renderHook(() => useEventStream());

    // 第 1 轮带未脱敏 PII 与健康档案 context，完成 4 轮后共 8 条记录 -> 最早 2 条被挤出到 memorySummary
    await act(async () => {
      await result.current.send({
        text: '我叫张三，电话13812345678，头疼',
        context: '【我的健康档案】30岁；慢病：高血压',
      });
    });

    for (let i = 2; i <= 4; i += 1) {
      await act(async () => {
        await result.current.send({ text: `第${i}轮症状` });
      });
    }

    // 前 4 轮发出时窗口尚未满 6 条（第 4 轮发出时正好 6 条），尚未触发淘汰
    expect(parseChatBody(fetchMock.mock.calls[3] ?? []).memorySummary).toBeUndefined();

    // 完成 4 轮后发下一轮，携带 6 条最近窗口与第 1 轮淘汰后的脱敏 memorySummary
    await act(async () => {
      await result.current.send({ text: '第5轮症状' });
    });

    const afterEvictReq = parseChatBody(fetchMock.mock.calls[4] ?? []);
    expect(afterEvictReq.history).toHaveLength(6);
    expect(afterEvictReq.memorySummary).toBeTruthy();
    expect(afterEvictReq.memorySummary!.length).toBeLessThanOrEqual(240);
    expect(afterEvictReq.memorySummary).toContain('头疼');
    expect(afterEvictReq.memorySummary).toContain('回复1');
    expect(afterEvictReq.memorySummary).not.toContain('张三');
    expect(afterEvictReq.memorySummary).not.toContain('13812345678');
    expect(afterEvictReq.memorySummary).not.toContain('我的健康档案');

    // reset() 后清空 summaryRef，下一轮请求不再携带 memorySummary
    act(() => {
      result.current.reset();
    });

    await act(async () => {
      await result.current.send({ text: '重置后的新问题' });
    });

    const afterResetReq = parseChatBody(fetchMock.mock.calls[5] ?? []);
    expect(afterResetReq.history).toEqual([]);
    expect(afterResetReq.memorySummary).toBeUndefined();
    expect('memorySummary' in afterResetReq).toBe(false);
  });

  it('compressHistoryEvicted 裁剪单条长度并在超过 240 字时淘汰最旧摘要片段', () => {
    const longEvicted = Array.from({ length: 10 }, (_, idx) => ({
      role: (idx % 2 === 0 ? 'user' : 'assistant') as 'user' | 'assistant',
      text: `片段${idx}：${'内容'.repeat(30)}`,
      ts: idx,
    }));

    const summary = compressHistoryEvicted('患者：最旧问句', longEvicted);
    expect(summary.length).toBeLessThanOrEqual(240);
    expect(summary).not.toContain('最旧问句');
    expect(summary).toContain('片段9');
  });

  it('离线时暂存脱敏后的消息到 pendingOffline，联网后调用 resendOffline 发送并清空', async () => {
    online = false;
    const { result } = renderHook(() => useEventStream());

    await act(async () => {
      await result.current.send({
        text: '联系13812345678，发烧两天',
        context: '【我的健康档案】慢病：哮喘',
        facts: { allergies: ['青霉素'] },
        knownSlots: { symptom: '发烧' },
        round: 2,
      });
    });

    expect(fetchMock).not.toHaveBeenCalled();
    expect(result.current.pendingOffline).not.toBeNull();
    expect(result.current.pendingOffline?.question).not.toContain('13812345678');
    expect(result.current.pendingOffline?.text).toContain('我的健康档案');
    expect(result.current.pendingOffline?.text).not.toContain('13812345678');
    expect(result.current.pendingOffline?.knownSlots).toEqual({ symptom: '发烧' });
    expect(result.current.pendingOffline?.round).toBe(2);
    expect(result.current.turns[0]?.events).toEqual([
      {
        type: 'caveat',
        text: '当前处于离线状态：你的描述已在本机完成隐私脱敏，恢复联网后请重新发送获取 AI 分诊建议。',
      },
    ]);

    // 恢复联网后一键重发
    online = true;
    fetchMock.mockResolvedValueOnce(
      createSseResponse(
        encodeEvents([
          { type: 'token', text: '建议挂呼吸内科' },
          { type: 'done', turnId: 't-resend', elapsedMs: 12, degraded: false },
        ]),
      ),
    );

    const expectedQuestion = result.current.pendingOffline?.question ?? '';
    const expectedText = result.current.pendingOffline?.text ?? '';

    await act(async () => {
      await result.current.resendOffline();
    });

    expect(result.current.pendingOffline).toBeNull();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const req = parseChatBody(fetchMock.mock.calls[0] ?? []);
    expect(req.text).toBe(expectedText);
    expect(req.question).toBe(expectedQuestion);
    expect(req.facts).toEqual({ allergies: ['青霉素'] });
    expect(req.knownSlots).toEqual({ symptom: '发烧' });
    expect(req.round).toBe(2);

    // 界面追加了一轮可见的已脱敏用户气泡
    expect(result.current.turns).toHaveLength(2);
    expect(result.current.turns[1]?.userText).toBe(expectedQuestion);
    expect(result.current.turns[1]?.text).toBe('建议挂呼吸内科');
  });

  it('dismissOffline 可以取消暂存消息', async () => {
    online = false;
    const { result } = renderHook(() => useEventStream());

    await act(async () => {
      await result.current.send({ text: '肚子疼' });
    });
    expect(result.current.pendingOffline).not.toBeNull();

    act(() => {
      result.current.dismissOffline();
    });
    expect(result.current.pendingOffline).toBeNull();
  });

  it('reset() 清空 turns、session slots/round、lowScoreStreak、history 与 pendingOffline', async () => {
    fetchMock.mockResolvedValueOnce(
      createSseResponse(
        encodeEvents([
          {
            type: 'review_trace',
            scores: { safety: 2, relevance: 2, completeness: 2, tone: 2 },
            action: 'retry',
          },
          { type: 'token', text: '请补充持续时间' },
          {
            type: 'done',
            turnId: 't1',
            elapsedMs: 15,
            degraded: false,
            session: { slots: { symptom: '头晕' }, round: 2 },
          },
        ]),
      ),
    );

    const { result } = renderHook(() => useEventStream());

    await act(async () => {
      await result.current.send({ text: '头晕' });
    });

    // 再离线暂存一条，确保 reset 会一并清掉 pendingOffline
    online = false;
    await act(async () => {
      await result.current.send({ text: '补充一下' });
    });
    expect(result.current.pendingOffline).not.toBeNull();
    expect(result.current.turns).toHaveLength(2);

    act(() => {
      result.current.reset();
    });

    expect(result.current.turns).toEqual([]);
    expect(result.current.pendingOffline).toBeNull();
    expect(mockClearChatHistory).toHaveBeenCalledTimes(1);

    // 重置后恢复在线发新一轮，所有跨轮状态应已归零
    online = true;
    fetchMock.mockResolvedValueOnce(
      createSseResponse(
        encodeEvents([
          { type: 'token', text: '新对话回复' },
          { type: 'done', turnId: 't2', elapsedMs: 10, degraded: false },
        ]),
      ),
    );

    await act(async () => {
      await result.current.send({ text: '全新的问题' });
    });

    const req = parseChatBody(fetchMock.mock.calls[1] ?? []);
    expect(req.knownSlots).toEqual({});
    expect(req.round).toBe(0);
    expect(req.lowScoreStreak).toBe(0);
    expect(req.history).toEqual([]);
    expect(req.memorySummary).toBeUndefined();
  });
});
