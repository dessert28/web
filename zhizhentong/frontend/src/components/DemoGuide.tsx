/* ------------------------------------------------------------------
 * 演示导览 —— 给评委和第一次打开的人一条 2 分钟路径
 *
 * 产品最有价值的东西（红线短路、跨院重复检查、到院路径、一页纸摘要）
 * 分散在四个页面里。没有导览时，评委必须自己猜"该点哪里"；
 * 有了导览，四张卡片既是功能地图，也是可点的演示脚本。
 *
 * 这是纯前端浮层：不写 localStorage、不自动弹出，
 * 不打断患者"我今天要吃什么药"的第一诉求。
 * ------------------------------------------------------------------ */

import { useEffect, type ComponentType } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRightIcon,
  ChatIcon,
  PinIcon,
  RecordsIcon,
  SheetIcon,
  type IconProps,
} from './ui/icons';

interface DemoStep {
  title: string;
  desc: string;
  cta: string;
  to: string;
  Icon: ComponentType<IconProps>;
  iconClass: string;
}

const STEPS: DemoStep[] = [
  {
    title: 'AI 导诊',
    desc: '四类示例一次看清：急症红线短路、信息不足追问、直接分诊、越界安全改写。',
    cta: '去试试 →',
    to: '/chat',
    Icon: ChatIcon,
    iconClass: 'bg-brand-50 text-brand-700',
  },
  {
    title: '跨院重复检查',
    desc: '两家医院的同类检查被本地归一并提示；只提醒，不替医生下结论。',
    cta: '看病历 →',
    to: '/records',
    Icon: RecordsIcon,
    iconClass: 'bg-alert-soft text-alert',
  },
  {
    title: '到院怎么走',
    desc: '从签到、综合服务中心到检查顺序，把"进医院之后"拆成可执行步骤。',
    cta: '看到院 →',
    to: '/visit',
    Icon: PinIcon,
    iconClass: 'bg-appt-soft text-appt',
  },
  {
    title: '给医生的一页纸',
    desc: '把跨院记录压成一页，支持打印和复制，换医院也能直接出示。',
    cta: '看摘要 →',
    to: '/summary',
    Icon: SheetIcon,
    iconClass: 'bg-clinical-soft text-clinical',
  },
];

export interface DemoGuideProps {
  open: boolean;
  onClose: () => void;
}

export function DemoGuide({ open, onClose }: DemoGuideProps) {
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
      <div
        aria-hidden="true"
        className="absolute inset-0 bg-gray-900/45 backdrop-blur-sm"
        onClick={onClose}
      />
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="demo-guide-title"
        className="relative max-h-[88dvh] w-full max-w-lg overflow-y-auto rounded-3xl border border-gray-200 bg-surface p-5 shadow-lift"
      >
        <div className="flex items-start gap-3">
          <div className="min-w-0 flex-1">
            <span className="text-2xs font-bold uppercase tracking-[0.16em] text-brand-700">
              QUICK TOUR
            </span>
            <h2 id="demo-guide-title" className="mt-1 text-xl font-bold tracking-tight text-gray-900">
              2 分钟看懂智诊通
            </h2>
            <p className="mt-1 text-xs leading-relaxed text-gray-600">
              四个入口，看到它和挂号 App 真正不一样的地方。点卡片直接跳转。
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="关闭导览"
            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-gray-200 text-lg leading-none text-gray-500 transition-colors hover:bg-gray-100 hover:text-gray-900"
          >
            ×
          </button>
        </div>

        <div className="mt-4 grid gap-2 sm:grid-cols-2">
          {STEPS.map(({ title, desc, cta, to, Icon, iconClass }, i) => (
            <Link
              key={to}
              to={to}
              onClick={onClose}
              className="group flex min-w-0 gap-2.5 rounded-2xl border border-gray-200 bg-gray-50/50 p-3 transition-all duration-150 hover:-translate-y-px hover:border-brand-300 hover:bg-brand-50/40 hover:shadow-card"
            >
              <span
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${iconClass}`}
              >
                <Icon size={18} />
              </span>
              <span className="min-w-0 flex-1">
                <span className="flex items-center gap-1.5">
                  <span className="truncate text-sm font-semibold text-gray-900">
                    {i + 1}. {title}
                  </span>
                  <ArrowRightIcon
                    size={12}
                    className="ml-auto shrink-0 text-brand-600 opacity-0 transition-opacity group-hover:opacity-100"
                  />
                </span>
                <span className="mt-1 block text-xs leading-relaxed text-gray-600">{desc}</span>
                <span className="mt-1.5 block text-2xs font-medium text-accent-strong">{cta}</span>
              </span>
            </Link>
          ))}
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-gray-100 pt-3 text-2xs leading-relaxed text-gray-500">
          <span>演示账号：demo / doctor / admin，密码均为 demo1234</span>
          <span>按 Esc 关闭</span>
        </div>
      </div>
    </div>
  );
}

export default DemoGuide;
