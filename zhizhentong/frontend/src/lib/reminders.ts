/* ------------------------------------------------------------------
 * 提醒与预约的有效性判断
 *
 * 病历页与首页各自拉取 reminders / bookings。如果两页判断口径不一致，
 * 同一件事会在一页显示、另一页不显示 —— 预约过期后还挂着「明天抽血」
 * 的提醒，比没有这条提醒更让人困惑。这里收口成一份纯函数。
 * ------------------------------------------------------------------ */

import type { BookingOrder, ReminderTask } from './api';

const ACTIVE_BOOKING_STATUS: Record<string, true> = {
  CREATED: true,
  CONFIRMED: true,
};

/** 预约仍是「要去」的：状态未取消/未完成，且就诊时间还没过 */
export function isActiveBooking(b: BookingOrder, now: Date): boolean {
  return (
    ACTIVE_BOOKING_STATUS[b.status] === true && new Date(b.visitTime).getTime() >= now.getTime()
  );
}

/**
 * 关联预约的提醒只在预约仍有效时才有意义。
 *
 * <p>复查类提醒（refType=RECORD）不受此限制：过期意味着更该做。
 * 找不到关联预约时保留提醒，避免接口降级把正常提醒一起藏掉。
 */
export function isReminderActionable(
  reminder: ReminderTask,
  bookings: readonly BookingOrder[],
  now: Date,
): boolean {
  if (reminder.refType !== 'BOOKING' || reminder.refId == null) return true;
  const linked = bookings.find((b) => b.id === reminder.refId);
  if (!linked) return true;
  return isActiveBooking(linked, now);
}

export function actionableReminders(
  reminders: readonly ReminderTask[],
  bookings: readonly BookingOrder[],
  now: Date,
): ReminderTask[] {
  return reminders.filter((r) => isReminderActionable(r, bookings, now));
}

/** 进行中的预约：已取消、已完成、或就诊时间已过的不算 */
export function activeBookings(bookings: readonly BookingOrder[], now: Date): BookingOrder[] {
  return bookings.filter((b) => isActiveBooking(b, now));
}
