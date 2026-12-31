/* ------------------------------------------------------------------
 * 预约预览卡 —— 只盯一件事：卡片**不再直接下单**。
 *
 * 之前这里是「确认挂号」按钮，点了就调 POST /api/bookings 占号。
 * 问题是一个点错就无法回滚，而且用户没得选时段。现在改成「去挂号」，
 * 把人带到挂号页去挑时段再确认。这个测试就是防止有人把它改回去。
 * ------------------------------------------------------------------ */

import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { BookingPreviewCard, EventRenderer, TurnView } from './EventRenderer';
import type { StreamEvent } from '../hooks/useEventStream';

const PREORDER = {
  preorderId: 'Z2-JFL:心血管内科:2026-11-18T08:30:00',
  hospitalCode: 'Z2-JFL',
  hospital: '解放路院区',
  department: '心血管内科',
  doctor: '心血管内科 · 演示医生A',
  slot: '2026-11-18T08:30:00',
  holdExpiresAt: '',
};

function renderCard() {
  return render(
    <MemoryRouter>
      <BookingPreviewCard preorder={PREORDER} />
    </MemoryRouter>,
  );
}

afterEach(() => cleanup());

describe('预约预览卡', () => {
  it('按钮是「去挂号」，不再有直接下单的「确认挂号」', () => {
    renderCard();

    expect(screen.getByText('去挂号')).toBeTruthy();
    expect(screen.queryByText('确认挂号')).toBeNull();
    expect(screen.queryByText('正在预约…')).toBeNull();
  });

  it('跳转链接带上院区、科室、日期、时段', () => {
    renderCard();

    const link = screen.getByRole('link', { name: '去挂号' });
    const href = link.getAttribute('href') ?? '';

    expect(href.startsWith('/booking?')).toBe(true);
    expect(href).toContain('hospital=Z2-JFL');
    expect(href).toContain('department=' + encodeURIComponent('心血管内科'));
    expect(href).toContain('date=2026-11-18');
    expect(href).toContain('slot=' + encodeURIComponent('2026-11-18T08:30:00'));
  });

  it('带推荐科室时，链接里带上推荐列表（挂号页据此做可切换范围）', () => {
    render(
      <MemoryRouter>
        <BookingPreviewCard
          preorder={{
            ...PREORDER,
            departmentOptions: ['心血管内科', '消化内科'],
          }}
        />
      </MemoryRouter>,
    );

    const href = screen.getByRole('link', { name: '去挂号' }).getAttribute('href') ?? '';
    expect(href).toContain(
      'departments=' + encodeURIComponent('心血管内科,消化内科'),
    );
  });

  it('明说不占号，避免用户以为点了就约上了', () => {
    renderCard();
    expect(screen.getByText('到挂号页挑时段再确认，这里不会直接占号')).toBeTruthy();
  });
});

describe('EventRenderer', () => {
  it('tool_result 带 html 时渲染服务端卡片 HTML', () => {
    const event: StreamEvent = {
      type: 'tool_result',
      name: 'knowledge_search',
      result: { hits: [] },
      ok: true,
      html: '<div data-testid="sources-card">参考文献：《高血压防治指南》</div>',
    };

    render(<EventRenderer event={event} />);
    const card = screen.getByTestId('sources-card');
    expect(card.textContent).toBe('参考文献：《高血压防治指南》');
  });

  it('tool_result 不带 html 时不渲染任何内容', () => {
    const event: StreamEvent = {
      type: 'tool_result',
      name: 'knowledge_search',
      result: { hits: [] },
      ok: true,
    };

    const { container } = render(<EventRenderer event={event} />);
    expect(container.firstChild).toBeNull();
  });

  it('plan 步骤聚合进「AI 处理过程」折叠块，decision 映射为中文并展示 reason', () => {
    const cases: Array<[StreamEvent & { type: 'plan' }, string]> = [
      [
        {
          type: 'plan',
          decision: 'triage',
          reason: '患者主诉胸闷气短，需先分诊评估',
          agents: ['triage'],
        },
        '调度（分诊）：患者主诉胸闷气短，需先分诊评估',
      ],
      [
        {
          type: 'plan',
          decision: 'retrieve',
          reason: '需要检索用药规范',
          agents: ['retrieval'],
        },
        '调度（循证检索）：需要检索用药规范',
      ],
      [
        {
          type: 'plan',
          decision: 'schedule',
          reason: '患者明确要求挂号',
          agents: ['scheduler'],
        },
        '调度（号源排程）：患者明确要求挂号',
      ],
      [
        {
          type: 'plan',
          decision: 'multi',
          reason: '需先分诊再查询号源',
          agents: ['triage', 'scheduler'],
        },
        '调度（协同调度）：需先分诊再查询号源',
      ],
      [
        {
          type: 'plan',
          decision: 'done',
          reason: '常规礼貌寒暄直接回复',
          agents: [],
        },
        '调度（常规回应）：常规礼貌寒暄直接回复',
      ],
    ];

    for (const [event, expected] of cases) {
      const { container } = render(
        <TurnView userText="我不舒服" text="" status="done" events={[event]} />,
      );
      const details = container.querySelector('details');
      expect(details).toBeTruthy();
      expect(details?.open).toBe(false);
      expect(details?.querySelector('summary')?.textContent).toContain('AI 处理过程 · 1 步');
      expect(screen.getByText(expected)).toBeTruthy();
      cleanup();
    }
  });

  it('plan 的 reason 为空时仅展示中文 decision；未知 decision 回退原值', () => {
    const { container } = render(
      <TurnView
        userText="我不舒服"
        text=""
        status="done"
        events={[{ type: 'plan', decision: 'triage', reason: '   ', agents: ['triage'] }]}
      />,
    );
    expect(container.querySelector('details')).toBeTruthy();
    expect(screen.getByText('调度：分诊')).toBeTruthy();
    cleanup();

    render(
      <TurnView
        userText="我不舒服"
        text=""
        status="done"
        events={[
          {
            type: 'plan',
            decision: 'custom_step' as unknown as 'triage',
            reason: '自定义步骤',
            agents: [],
          },
        ]}
      />,
    );
    expect(screen.getByText('调度（custom_step）：自定义步骤')).toBeTruthy();
  });

  it('clarify 带 options 时渲染快捷选项按钮并响应点击', () => {
    const onQuickReply = vi.fn();
    const event: StreamEvent = {
      type: 'clarify',
      question: '这个情况大概多久了？',
      missing: ['时长'],
      options: ['今天刚出现', '2-3 天了'],
    };

    render(<EventRenderer event={event} onQuickReply={onQuickReply} />);

    expect(screen.getByText('这个情况大概多久了？')).toBeTruthy();
    const btn1 = screen.getByRole('button', { name: '今天刚出现' });
    const btn2 = screen.getByRole('button', { name: '2-3 天了' });
    expect(btn1.getAttribute('type')).toBe('button');

    fireEvent.click(btn2);
    expect(onQuickReply).toHaveBeenCalledTimes(1);
    expect(onQuickReply).toHaveBeenCalledWith('2-3 天了');
  });

  it('quickReplyDisabled 为 true 时禁用快捷选项并阻止回调', () => {
    const onQuickReply = vi.fn();
    const event: StreamEvent = {
      type: 'clarify',
      question: '具体是哪个位置不舒服？',
      missing: ['部位'],
      options: ['头部', '胸口'],
    };

    render(
      <EventRenderer event={event} onQuickReply={onQuickReply} quickReplyDisabled />,
    );

    const btn = screen.getByRole('button', { name: '头部' }) as HTMLButtonElement;
    expect(btn.disabled).toBe(true);
    fireEvent.click(btn);
    expect(onQuickReply).not.toHaveBeenCalled();
  });
});

describe('TurnView', () => {
  it('status 为 streaming 时即使已有 text 也持续显示 WaitingIndicator', () => {
    render(
      <TurnView
        userText="我头疼"
        text="已收到你的描述，"
        events={[{ type: 'plan', decision: 'triage', reason: '分诊', agents: ['triage'] }]}
        status="streaming"
      />,
    );

    expect(screen.getByText('已收到你的描述，')).toBeTruthy();
    expect(screen.getByText('正在分析你的情况…')).toBeTruthy();
    cleanup();

    render(
      <TurnView
        userText="我头疼"
        text="已收到你的描述，建议神经内科。"
        events={[{ type: 'plan', decision: 'triage', reason: '分诊', agents: ['triage'] }]}
        status="done"
      />,
    );

    expect(screen.queryByText('正在分析你的情况…')).toBeNull();
  });

  it('TurnView 透传 onQuickReply 与 quickReplyDisabled 给 clarify 卡片', () => {
    const onQuickReply = vi.fn();
    render(
      <TurnView
        userText="我不舒服"
        text=""
        status="done"
        onQuickReply={onQuickReply}
        quickReplyDisabled={false}
        events={[
          {
            type: 'clarify',
            question: '具体是哪个位置不舒服？',
            missing: ['部位'],
            options: ['头部', '上腹部'],
          },
        ]}
      />,
    );

    fireEvent.click(screen.getByRole('button', { name: '上腹部' }));
    expect(onQuickReply).toHaveBeenCalledWith('上腹部');
  });

  it('有科室推荐但缺少 booking_preview_card 且已结束时，展示兜底「去挂号」入口', () => {
    render(
      <MemoryRouter>
        <TurnView
          userText="今天刚出现"
          text="建议优先挂「神经内科」。"
          status="done"
          events={[
            {
              type: 'department_card',
              departments: [
                { name: '神经内科', confidence: 0.72, reason: '症状指向神经系统' },
                { name: '全科医学科', confidence: 0.4, reason: '备选评估' },
                { name: '门诊导诊台', confidence: 0.4, reason: '导诊分流' },
              ],
            },
          ]}
        />
      </MemoryRouter>,
    );

    const link = screen.getByRole('link', { name: '去挂号' });
    const href = link.getAttribute('href') ?? '';
    expect(href).toContain('/booking?');
    expect(href).toContain('department=' + encodeURIComponent('神经内科'));
    expect(href).toContain('departments=' + encodeURIComponent('神经内科,全科医学科'));
    expect(href).not.toContain(encodeURIComponent('门诊导诊台'));
  });

  it('已有 booking_preview_card 时，不重复渲染兜底「去挂号」入口', () => {
    render(
      <MemoryRouter>
        <TurnView
          userText="今天刚出现"
          text="建议优先挂「心血管内科」。"
          status="done"
          events={[
            {
              type: 'department_card',
              departments: [{ name: '心血管内科', confidence: 0.8, reason: '指向心血管' }],
            },
            {
              type: 'booking_preview_card',
              preorder: PREORDER,
            },
          ]}
        />
      </MemoryRouter>,
    );

    expect(screen.getAllByRole('link', { name: '去挂号' })).toHaveLength(1);
  });

  it('过程轨迹按序列出 plan/tool_call/retry，retry 带 alert 安全高亮', () => {
    const { container } = render(
      <TurnView
        userText="我头疼，建议吃点布洛芬吗"
        text="我先核对一下你的用药记录。"
        status="done"
        events={[
          {
            type: 'plan',
            decision: 'retrieve',
            reason: '需要检索用药规范',
            agents: ['retrieval'],
          },
          {
            type: 'tool_call',
            name: 'knowledge_search',
            args: { query: '布洛芬 禁忌' },
          },
          {
            type: 'retry',
            reason: '缺少用药冲突核对',
            from: 'reviewer',
            to: 'triage',
            round: 2,
          },
        ]}
      />,
    );

    expect(container.querySelector('details')).toBeTruthy();
    expect(screen.getByText('AI 处理过程 · 3 步')).toBeTruthy();
    expect(screen.getByText('调度（循证检索）：需要检索用药规范')).toBeTruthy();
    expect(screen.getByText('调用工具 knowledge_search')).toBeTruthy();
    expect(screen.getByText('{"query":"布洛芬 禁忌"}')).toBeTruthy();

    const retryStep = screen.getByText('自检未通过 · 第 2 次重试');
    expect(retryStep.className).toContain('text-alert');
    const dot = retryStep.parentElement?.querySelector('span[aria-hidden="true"]');
    expect(dot?.className).toContain('bg-alert-solid');
  });

  it('RAG 检索结果在轨迹中列出依据条数与来源标题', () => {
    const { container } = render(
      <TurnView
        userText="肺结节怎么复查"
        text="按报告建议的时间复查。"
        status="done"
        events={[
          {
            type: 'tool_result',
            name: 'hybrid_search',
            ok: true,
            result: {
              count: 2,
              sources: [
                { docId: 'kb-027', title: '胸部 CT 发现肺结节的随访与就诊' },
                { docId: 'kb-009', title: '慢性病复诊的间隔建议' },
              ],
            },
          },
        ]}
      />,
    );

    expect(container.querySelector('details')).toBeTruthy();
    expect(screen.getByText('AI 处理过程 · 1 步')).toBeTruthy();
    expect(screen.getByText(/检索到 2 条循证依据/)).toBeTruthy();
    expect(
      screen.getByText(/胸部 CT 发现肺结节的随访与就诊、慢性病复诊的间隔建议/),
    ).toBeTruthy();
  });
});
