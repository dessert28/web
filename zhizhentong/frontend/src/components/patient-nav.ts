/* ------------------------------------------------------------------
 * 患者端一级导航定义
 *
 * 顶栏（桌面）与底部 Tab（手机）共用同一份顺序与标签，
 * 避免两处各写一份后在改版时走样。
 * ------------------------------------------------------------------ */

import {
  CalendarCheckIcon,
  ChatIcon,
  HomeIcon,
  PinIcon,
  UserIcon,
} from './ui/icons';

export const PATIENT_NAV = [
  { to: '/', label: '首页', Icon: HomeIcon },
  { to: '/chat', label: '导诊', Icon: ChatIcon },
  { to: '/booking', label: '挂号', Icon: CalendarCheckIcon },
  { to: '/visit', label: '到院', Icon: PinIcon },
  { to: '/mine', label: '我的', Icon: UserIcon },
] as const;

/**
 * 「我的」下面挂着的子页面。
 *
 * <p>在这几页时导航要让「我的」保持选中 —— 否则用户点进病历页后
 * 五项全是灰的，会以为自己走到了导航之外。
 */
export const MINE_NAV_PATHS = [
  '/mine',
  '/server',
  '/health',
  '/records',
  '/privacy',
  '/summary',
  '/settings',
  '/family',
  '/care',
  '/directory',
  '/notices',
  '/consult',
  '/services',
  '/evaluations',
] as const;

export function isPatientNavActive(pathname: string, to: string): boolean {
  if (to === '/mine') {
    return MINE_NAV_PATHS.some((p) => pathname === p || pathname.startsWith(`${p}/`));
  }
  if (to === '/') return pathname === '/';
  // 二级路径（如 /visit/xxx）也算父项命中
  return pathname === to || pathname.startsWith(`${to}/`);
}
