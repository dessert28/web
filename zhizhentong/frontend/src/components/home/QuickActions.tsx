/* ------------------------------------------------------------------
 * 首页快捷入口
 *
 * ============ 分组与频道体系 100% 对齐 ============
 *
 * 患者端一级导航已梳理为「首页 / 导诊 / 就医 / 档案 / 我的」。
 * 首页英雄区这里的快捷入口与三大业务频道严格对应（总计 8 项，2+2+4）：
 *   · 导诊：AI 导诊 · 在线咨询
 *   · 就医：医院医生 · 预约挂号
 *   · 档案：跨院病历 · 健康管家 · 给医生的一页纸 · 随访消息
 *
 * 只有第一项用实心色标：它代表"今天最该做的那件事"。
 * 其余都只做"轻量提示"，真正的重点留给英雄区右下角的主按钮。
 * ------------------------------------------------------------------ */

import type { ComponentType } from 'react';
import { Link } from 'react-router-dom';
import {
  CalendarCheckIcon,
  ChatIcon,
  ChevronRightIcon,
  GuideIcon,
  HeartIcon,
  RecordsIcon,
  SheetIcon,
  UserIcon,
  type IconProps,
} from '../ui/icons';

interface QuickItem {
  to: string;
  label: string;
  Icon: ComponentType<IconProps>;
  /** 实心色标：全组只有一个 */
  primary?: boolean;
}

const GROUPS: Array<{ title: string; items: QuickItem[] }> = [
  {
    title: '导诊',
    items: [
      { to: '/chat', label: 'AI 导诊', Icon: ChatIcon, primary: true },
      { to: '/consult', label: '在线咨询', Icon: UserIcon },
    ],
  },
  {
    title: '就医',
    items: [
      { to: '/directory', label: '医院医生', Icon: GuideIcon },
      { to: '/booking', label: '预约挂号', Icon: CalendarCheckIcon },
    ],
  },
  {
    title: '档案',
    items: [
      { to: '/records', label: '跨院病历', Icon: RecordsIcon },
      { to: '/health', label: '健康管家', Icon: HeartIcon },
      { to: '/summary', label: '给医生的一页纸', Icon: SheetIcon },
      { to: '/care', label: '随访消息', Icon: ChatIcon },
    ],
  },
];

export function QuickActions() {
  return (
    <div className="relative mt-4 space-y-2.5">
      {GROUPS.map((group) => (
        <div key={group.title}>
          <div className="mb-1 text-2xs font-medium tracking-wide text-gray-500">{group.title}</div>
          <div className="grid grid-cols-2 gap-2">
            {group.items.map(({ to, label, Icon, primary }) => (
              <Link
                key={to}
                to={to}
                className={
                  'group flex items-center gap-2 rounded-xl border px-3 py-2.5 text-sm font-medium transition-[transform,border-color,box-shadow,color] duration-200 ease-spring hover:-translate-y-0.5 hover:shadow-apple active:scale-[0.98] ' +
                  (primary
                    ? 'border-accent/40 bg-accent-soft/90 text-accent-strong hover:border-accent'
                    : 'border-gray-200/80 bg-surface/90 text-gray-800 hover:border-brand-300 hover:text-brand-700')
                }
              >
                <span
                  className={
                    'flex h-8 w-8 shrink-0 items-center justify-center rounded-lg transition-transform duration-200 group-hover:scale-105 ' +
                    (primary
                      ? 'bg-accent text-white'
                      : 'bg-brand-50 text-brand-700 group-hover:bg-brand-100')
                  }
                >
                  <Icon size={16} />
                </span>
                <span className="min-w-0 leading-snug">{label}</span>
                <ChevronRightIcon
                  size={12}
                  className="ml-auto hidden shrink-0 text-brand-500 opacity-0 transition-all duration-150 group-hover:translate-x-0.5 group-hover:opacity-100 sm:block"
                />
              </Link>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}

export default QuickActions;
