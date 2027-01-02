import { describe, expect, it } from 'vitest';
import { activeBookings, actionableReminders, isReminderActionable } from './reminders';
import type { BookingOrder, ReminderTask } from './api';

const NOW = new Date('2027-01-01T20:00:00');

function booking(over: Partial<BookingOrder>): BookingOrder {
  return {
    id: 1,
    hospitalCode: 'Z2-JFL',
    department: '内分泌科',
    visitTime: '2027-01-02T08:30:00',
    status: 'CONFIRMED',
    externalOrderNo: null,
    remark: null,
    ...over,
  };
}

function reminder(over: Partial<ReminderTask>): ReminderTask {
  return {
    id: 1,
    refType: 'BOOKING',
    refId: 1,
    title: '明天早上空腹抽血，今晚 22 点后禁食',
    detail: null,
    reason: null,
    dueAt: '2027-01-01T20:00:00',
    status: 'PENDING',
    ...over,
  };
}

describe('提醒与预约的有效性', () => {
  it('关联预约还在未来：提醒保留', () => {
    const r = reminder({});
    expect(isReminderActionable(r, [booking({})], NOW)).toBe(true);
  });

  it('关联预约已经过去：提醒不再展示', () => {
    const r = reminder({ refId: 1 });
    const b = booking({ id: 1, visitTime: '2026-12-31T08:30:00' });
    expect(actionableReminders([r], [b], NOW)).toEqual([]);
  });

  it('关联预约已取消或已完成：提醒不再展示', () => {
    for (const status of ['CANCELLED', 'COMPLETED']) {
      const r = reminder({ refId: 1 });
      const b = booking({ id: 1, status });
      expect(isReminderActionable(r, [b], NOW)).toBe(false);
    }
  });

  it('非预约类提醒过期后仍保留', () => {
    const r = reminder({ refType: 'RECORD', refId: null, dueAt: '2026-11-01T09:00:00' });
    expect(isReminderActionable(r, [], NOW)).toBe(true);
  });

  it('找不到关联预约时保留提醒，避免接口降级误藏', () => {
    const r = reminder({ refId: 999 });
    expect(isReminderActionable(r, [booking({ id: 1 })], NOW)).toBe(true);
  });

  it('activeBookings 只保留未取消、未完成且未过期的预约', () => {
    const list = [
      booking({ id: 1, visitTime: '2027-01-02T08:30:00' }),
      booking({ id: 2, visitTime: '2026-12-31T09:00:00' }),
      booking({ id: 3, status: 'CANCELLED' }),
      booking({ id: 4, status: 'COMPLETED' }),
      booking({ id: 5, visitTime: '2027-01-01T21:00:00', status: 'CREATED' }),
    ];
    expect(activeBookings(list, NOW).map((b) => b.id)).toEqual([1, 5]);
  });
});
