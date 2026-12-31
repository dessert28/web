/* ------------------------------------------------------------------
 * 到院页「选哪一单」的纯逻辑测试。
 *
 * 回归：种子里那条「刚刚完成的复诊记录」（Z2-JFL-RECENT，
 * visit_time = 启动时刻、status = COMPLETED）曾被当成当前就诊单，
 * 导致页面显示一条已完成的历史单，导航直接落到第 4 步「收费窗口」。
 * ------------------------------------------------------------------ */

import { describe, expect, it } from 'vitest';
import { pickCurrentOrder } from './VisitPage';
import type { BookingOrder } from '../lib/api';

function order(overrides: Partial<BookingOrder> = {}): BookingOrder {
  return {
    id: 1,
    hospitalCode: 'Z2-JFL',
    department: '内分泌科',
    visitTime: '2026-12-27T08:30:00',
    status: 'CONFIRMED',
    externalOrderNo: null,
    remark: null,
    ...overrides,
  };
}

const NOW = new Date('2026-12-26T20:17:00').getTime();

describe('pickCurrentOrder', () => {
  it('跳过刚刚完成的复诊单，选下一次未结束的预约', () => {
    const recentCompleted = order({
      id: 3,
      visitTime: '2026-12-26T20:10:15',
      status: 'COMPLETED',
    });
    const tomorrow = order({ id: 1, visitTime: '2026-12-27T08:30:00', status: 'CONFIRMED' });
    const nextWeek = order({ id: 2, visitTime: '2027-01-03T14:00:00', status: 'CREATED' });

    const picked = pickCurrentOrder([recentCompleted, tomorrow, nextWeek], NOW);
    expect(picked?.id).toBe(1);
  });

  it('没有未结束的预约时返回 null，而不是拿已完成单凑数', () => {
    const recentCompleted = order({
      id: 3,
      visitTime: '2026-12-26T20:10:15',
      status: 'COMPLETED',
    });
    expect(pickCurrentOrder([recentCompleted], NOW)).toBeNull();
  });

  it('已取消的单不参与选择', () => {
    const cancelled = order({ id: 4, visitTime: '2026-12-27T08:30:00', status: 'CANCELLED' });
    const nextWeek = order({ id: 2, visitTime: '2027-01-03T14:00:00', status: 'CONFIRMED' });
    expect(pickCurrentOrder([cancelled, nextWeek], NOW)?.id).toBe(2);
  });

  it('12 小时以前且仍未结束的预约不再作为当前就诊', () => {
    const old = order({ id: 5, visitTime: '2026-12-26T07:00:00', status: 'CONFIRMED' });
    expect(pickCurrentOrder([old], NOW)).toBeNull();
  });

  it('12 小时内、刚过预约时间的未结束预约仍然优先', () => {
    const justPast = order({ id: 6, visitTime: '2026-12-26T19:00:00', status: 'CONFIRMED' });
    const tomorrow = order({ id: 1, visitTime: '2026-12-27T08:30:00', status: 'CONFIRMED' });
    expect(pickCurrentOrder([tomorrow, justPast], NOW)?.id).toBe(6);
  });
});
