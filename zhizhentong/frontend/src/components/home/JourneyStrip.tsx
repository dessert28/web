/* ------------------------------------------------------------------
 * 就诊三段旅程 —— 把 README 里的核心差异化搬到第一屏
 *
 * 评委只有 2 分钟，不会去翻文档里「我们不是又一个挂号 App」这句话。
 * 所以把它做成一眼能扫完的三段卡片：去之前 / 在院内 / 回家后。
 * 每段都点得到对应页面，叙事和演示路径是同一条。
 *
 * 视觉上刻意不用大色块：三段是并列关系，不是三个警告。
 * 只有图标底色区分语义，文字全部保持正文色，老人也不会误读成状态。
 * ------------------------------------------------------------------ */

import type { ComponentType } from 'react';
import { Link } from 'react-router-dom';
import { ChatIcon, HeartIcon, PinIcon, type IconProps } from '../ui/icons';

interface Step {
  no: string;
  title: string;
  desc: string;
  to: string;
  Icon: ComponentType<IconProps>;
  iconClass: string;
}

const STEPS: Step[] = [
  {
    no: '01',
    title: '去之前',
    desc: '说清症状，AI 判断科室与准备事项',
    to: '/chat',
    Icon: ChatIcon,
    iconClass: 'bg-brand-50 text-brand-700',
  },
  {
    no: '02',
    title: '在院内',
    desc: '签到、导航、检查顺序，少跑冤枉路',
    to: '/visit',
    Icon: PinIcon,
    iconClass: 'bg-appt-soft text-appt',
  },
  {
    no: '03',
    title: '回家后',
    desc: '看懂报告、记住复查，跨院不漏项',
    to: '/records',
    Icon: HeartIcon,
    iconClass: 'bg-clinical-soft text-clinical',
  },
];

export function JourneyStrip() {
  return (
    <section
      aria-label="智诊通如何陪你走完一次就诊"
      className="rounded-2xl border border-gray-200/80 bg-surface p-3.5 shadow-card"
    >
      <div className="mb-2.5 flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
        <span className="text-2xs font-bold tracking-wide text-brand-700">
          三段就诊管理
        </span>
        <span className="text-xs text-gray-500">把一次就诊拆成三段，做一生连续的跨院管理</span>
      </div>

      <div className="grid grid-cols-3 gap-1.5">
        {STEPS.map(({ no, title, desc, to, Icon, iconClass }) => (
          <Link
            key={no}
            to={to}
            className="group min-w-0 rounded-xl border border-gray-100 bg-gray-50/60 p-2 transition-all duration-150 hover:-translate-y-px hover:border-brand-200 hover:bg-brand-50/50 hover:shadow-card"
          >
            <div className="flex items-center gap-1.5">
              <span
                className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-lg ${iconClass}`}
              >
                <Icon size={13} />
              </span>
              <span className="truncate text-xs font-semibold text-gray-900 sm:text-sm">{title}</span>
              <span className="ml-auto hidden text-2xs tabular-nums text-gray-400 sm:inline">
                {no}
              </span>
            </div>
            <p className="mt-1.5 text-2xs leading-snug text-gray-600 sm:text-xs">{desc}</p>
          </Link>
        ))}
      </div>

      <p className="mt-2.5 border-t border-gray-100 pt-2 text-2xs leading-relaxed text-gray-500">
        文本病历原文留在本机；拍照 / 语音识别前单独提示。不需要医院之间先互通。
        <Link to="/privacy" className="ml-1 font-medium text-brand-700 underline underline-offset-2">
          了解隐私边界
        </Link>
      </p>
    </section>
  );
}

export default JourneyStrip;
