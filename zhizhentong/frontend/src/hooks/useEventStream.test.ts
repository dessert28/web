import { describe, expect, it } from 'vitest';
import { compressHistoryEvicted, MAX_SUMMARY_CHARS, type Turn } from './useEventStream';

function turn(i: number): Turn {
  return {
    turnId: `t${i}`,
    userText: `问题${i}`,
    events: [],
    text: `回答${i}`,
    status: 'done',
  };
}

describe('useEventStream 会话记忆压缩', () => {
  it('不超过窗口时不生成摘要', () => {
    expect(compressHistoryEvicted([turn(1), turn(2)], 6)).toBe('');
  });

  it('超出窗口时只压缩被挤出的旧轮次，且不超过 240 字', () => {
    const turns = Array.from({ length: 10 }, (_, i) =>
      turn(i + 1),
    );
    const summary = compressHistoryEvicted(turns, 6);
    expect(summary).toContain('问题1');
    expect(summary).not.toContain('问题10');
    expect(summary.length).toBeLessThanOrEqual(MAX_SUMMARY_CHARS);
  });

  it('超长历史被截断并加省略号', () => {
    const long = { ...turn(1), text: '很长的回答'.repeat(100) };
    const summary = compressHistoryEvicted([long, turn(2)], 1);
    expect(summary.length).toBeLessThanOrEqual(MAX_SUMMARY_CHARS);
    expect(summary.endsWith('…')).toBe(true);
  });
});
