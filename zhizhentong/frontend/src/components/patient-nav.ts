/* ------------------------------------------------------------------
 * 患者端一级导航与频道二级导航定义
 *
 * 顶栏（桌面）与底部 Tab（手机）共用同一份顺序与标签，
 * 避免两处各写一份后在改版时走样。
 * 频道二级栏（ChannelTabBar）与激活判断也从这里读取唯一数据源。
 * ------------------------------------------------------------------ */

import type { ComponentType } from 'react';
import {
  CalendarCheckIcon,
  ChatIcon,
  CheckIcon,
  GuideIcon,
  HeartIcon,
  HomeIcon,
  PinIcon,
  RecordsIcon,
  SheetIcon,
  UserIcon,
  type IconProps,
} from './ui/icons';

export interface PatientChannelTab {
  to: string;
  label: string;
  Icon: ComponentType<IconProps>;
}

export const PATIENT_NAV = [
  { to: '/', label: '首页', Icon: HomeIcon },
  { to: '/chat', label: '导诊', Icon: ChatIcon },
  { to: '/booking', label: '就医', Icon: CalendarCheckIcon },
  { to: '/records', label: '档案', Icon: RecordsIcon },
  { to: '/mine', label: '我的', Icon: UserIcon },
] as const;

export const CONSULT_TABS: readonly PatientChannelTab[] = [
  { to: '/chat', label: 'AI 导诊', Icon: ChatIcon },
  { to: '/consult', label: '在线咨询', Icon: UserIcon },
];

export const MEDICAL_TABS: readonly PatientChannelTab[] = [
  { to: '/booking', label: '预约挂号', Icon: CalendarCheckIcon },
  { to: '/directory', label: '医院医生', Icon: GuideIcon },
  { to: '/visit', label: '到院导航', Icon: PinIcon },
  { to: '/evaluations', label: '预约评价', Icon: CheckIcon },
  { to: '/services', label: '院内服务', Icon: HeartIcon },
];

export const RECORDS_TABS: readonly PatientChannelTab[] = [
  { to: '/records', label: '跨院病历', Icon: RecordsIcon },
  { to: '/health', label: '健康管家', Icon: HeartIcon },
  { to: '/summary', label: '就诊摘要', Icon: SheetIcon },
  { to: '/care', label: '随访消息', Icon: ChatIcon },
];

export type PatientChannelKey = 'consult' | 'medical' | 'records';

export interface PatientChannelConfig {
  key: PatientChannelKey;
  navTo: string;
  ariaLabel: string;
  tabs: readonly PatientChannelTab[];
}

export const PATIENT_CHANNELS: readonly PatientChannelConfig[] = [
  { key: 'consult', navTo: '/chat', ariaLabel: '导诊频道分页', tabs: CONSULT_TABS },
  { key: 'medical', navTo: '/booking', ariaLabel: '就医频道分页', tabs: MEDICAL_TABS },
  { key: 'records', navTo: '/records', ariaLabel: '档案频道分页', tabs: RECORDS_TABS },
];

/** 「我的」下属二级页面（需显示「返回我的」轻导航） */
export const MINE_SUB_PATHS = [
  '/family',
  '/notices',
  '/privacy',
  '/settings',
] as const;

/** 「我的」一级导航激活路径（包含 /mine 本身及其全部下属页面） */
export const MINE_NAV_PATHS = ['/mine', ...MINE_SUB_PATHS] as const;

export function matchesPathPrefix(pathname: string, prefix: string): boolean {
  if (prefix === '/') return pathname === '/';
  return pathname === prefix || pathname.startsWith(`${prefix}/`);
}

export function getChannelForPath(pathname: string): PatientChannelConfig | null {
  for (const channel of PATIENT_CHANNELS) {
    if (channel.tabs.some((tab) => matchesPathPrefix(pathname, tab.to))) {
      return channel;
    }
  }
  return null;
}

export function isMineSubPath(pathname: string): boolean {
  return MINE_SUB_PATHS.some((p) => matchesPathPrefix(pathname, p));
}

export function isPatientNavActive(pathname: string, to: string): boolean {
  if (to === '/') return pathname === '/';
  if (to === '/mine') {
    return MINE_NAV_PATHS.some((p) => matchesPathPrefix(pathname, p));
  }
  const channel = PATIENT_CHANNELS.find((c) => c.navTo === to);
  if (channel) {
    return channel.tabs.some((tab) => matchesPathPrefix(pathname, tab.to));
  }
  return matchesPathPrefix(pathname, to);
}
