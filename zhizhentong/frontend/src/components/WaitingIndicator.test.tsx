import { act, cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { WaitingIndicator } from './WaitingIndicator';
import type { StreamEvent } from '../hooks/useEventStream';

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe('WaitingIndicator', () => {
  it('初始态高亮「意图规划」，显示「正在理解你的问题…」', () => {
    render(<WaitingIndicator events={[]} />);
    expect(screen.getByText('正在理解你的问题…')).toBeTruthy();

    const step1 = screen.getByText('意图规划').closest('[data-state]');
    const step2 = screen.getByText('分诊 / 检索').closest('[data-state]');
    const step3 = screen.getByText('安全自审').closest('[data-state]');
    expect(step1?.getAttribute('data-state')).toBe('active');
    expect(step2?.getAttribute('data-state')).toBe('pending');
    expect(step3?.getAttribute('data-state')).toBe('pending');
  });

  it('收到 plan 事件后推进到「分诊 / 检索」', () => {
    const events: StreamEvent[] = [
      { type: 'plan', decision: 'triage', reason: '描述了症状', agents: ['triage'] },
    ];
    render(<WaitingIndicator events={events} />);
    expect(screen.getByText('正在分析你的情况…')).toBeTruthy();

    expect(screen.getByText('意图规划').closest('[data-state]')?.getAttribute('data-state')).toBe(
      'done',
    );
    expect(
      screen.getByText('分诊 / 检索').closest('[data-state]')?.getAttribute('data-state'),
    ).toBe('active');
  });

  it('收到 review_trace 事件后推进到「安全自审」', () => {
    const events: StreamEvent[] = [
      { type: 'plan', decision: 'triage', reason: '描述了症状', agents: ['triage'] },
      {
        type: 'review_trace',
        scores: { safety: 1, accuracy: 0.9, completeness: 0.9, groundedness: 0.9 },
        action: 'pass',
      },
    ];
    render(<WaitingIndicator events={events} />);
    expect(screen.getByText('正在自检…')).toBeTruthy();

    expect(screen.getByText('分诊 / 检索').closest('[data-state]')?.getAttribute('data-state')).toBe(
      'done',
    );
    expect(screen.getByText('安全自审').closest('[data-state]')?.getAttribute('data-state')).toBe(
      'active',
    );
  });

  it('等待满 10 秒后出现耐心提示文案', () => {
    vi.useFakeTimers();
    render(<WaitingIndicator events={[]} />);
    expect(screen.queryByText(/这次比平时慢一些/)).toBeNull();

    act(() => {
      vi.advanceTimersByTime(10_000);
    });
    expect(screen.getByText(/这次比平时慢一些/)).toBeTruthy();
    expect(screen.getByText('（10 秒）')).toBeTruthy();
  });

  it('液态渐变进度轨随阶段推进宽度（33% -> 66% -> 100%）', () => {
    const { container, rerender } = render(<WaitingIndicator events={[]} />);
    expect((container.querySelector('[data-progress-step="0"]') as HTMLElement | null)?.style.width).toBe('33%');

    rerender(
      <WaitingIndicator
        events={[{ type: 'plan', decision: 'triage', reason: '症状', agents: ['triage'] }]}
      />,
    );
    expect((container.querySelector('[data-progress-step="1"]') as HTMLElement | null)?.style.width).toBe('66%');

    rerender(
      <WaitingIndicator
        events={[
          { type: 'plan', decision: 'triage', reason: '症状', agents: ['triage'] },
          {
            type: 'review_trace',
            scores: { safety: 1, accuracy: 0.9, completeness: 0.9, groundedness: 0.9 },
            action: 'pass',
          },
        ]}
      />,
    );
    expect((container.querySelector('[data-progress-step="2"]') as HTMLElement | null)?.style.width).toBe('100%');
  });
});
