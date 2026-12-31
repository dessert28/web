/* ------------------------------------------------------------------
 * SubPageHeader —— 资料区的统一页头（返回 + 标题 + iOS 分段弹簧滑块）
 *
 * ============ 跨路由滑动白块 ============
 *
 * /records、/health、/summary 是三个独立路由。每次切换都会重新挂载
 * SubPageHeader。通过模块级记录 lastTabIdx，滑块从上一个 Tab 位置
 * 起步并在下一帧按苹果弹簧曲线滑向当前 Tab，达成原生 iOS Segmented
 * Control 般的跨页连贯手感。
 * ------------------------------------------------------------------ */

import { useEffect, useState, type ComponentType, type ReactNode } from 'react';
import { Link, useLocation } from 'react-router-dom';
import {
  ChevronLeftIcon,
  HeartIcon,
  RecordsIcon,
  SheetIcon,
  type IconProps,
} from './icons';

interface Tab {
  to: string;
  label: string;
  Icon: ComponentType<IconProps>;
}

const TABS: Tab[] = [
  { to: '/records', label: '病历', Icon: RecordsIcon },
  { to: '/health', label: '健康管家', Icon: HeartIcon },
  { to: '/summary', label: '摘要', Icon: SheetIcon },
];

/** 记录上一个选中的分页索引，实现跨路由平滑滑行 */
let lastTabIdx: number | null = null;

/** 仅用于单元测试复位跨页滑块记忆 */
export function resetSubHeaderTabForTest(): void {
  lastTabIdx = null;
}

export interface SubPageHeaderProps {
  title: ReactNode;
  subtitle?: ReactNode;
  /** 右侧操作（打印、复制这类） */
  action?: ReactNode;
}

export function SubPageHeader({ title, subtitle, action }: SubPageHeaderProps) {
  const { pathname } = useLocation();
  const activeIdx = Math.max(
    0,
    TABS.findIndex((t) => pathname === t.to || pathname.startsWith(`${t.to}/`)),
  );

  // 若跨页切换且有上一页记录，先落在上一格，下一帧弹簧滑入当前格
  const [slideIdx, setSlideIdx] = useState<number>(() =>
    lastTabIdx !== null && lastTabIdx !== activeIdx ? lastTabIdx : activeIdx,
  );
  const [shouldAnimate, setShouldAnimate] = useState<boolean>(
    () => lastTabIdx !== null && lastTabIdx !== activeIdx,
  );

  useEffect(() => {
    const prev = lastTabIdx;
    lastTabIdx = activeIdx;
    if (prev !== null && prev !== activeIdx) {
      setShouldAnimate(true);
      const raf = window.requestAnimationFrame(() => {
        setSlideIdx(activeIdx);
      });
      return () => window.cancelAnimationFrame(raf);
    }
    setSlideIdx(activeIdx);
    setShouldAnimate(false);
    return undefined;
  }, [activeIdx]);

  return (
    <div className="mb-4">
      {/* 返回。写「我的」而不是「返回」：让人知道会回到哪，比一个箭头可靠 */}
      <Link
        to="/mine"
        className="group -ml-1 inline-flex items-center gap-0.5 rounded-lg py-1 pr-2 text-xs font-medium text-gray-500 transition-colors hover:text-brand-700"
      >
        <ChevronLeftIcon
          size={15}
          className="transition-transform duration-150 ease-apple group-hover:-translate-x-0.5"
        />
        我的
      </Link>

      <div className="mt-1">
        <h1 className="text-xl font-semibold tracking-tight text-gray-900">{title}</h1>
        {subtitle ? (
          <p className="mt-1.5 text-sm leading-relaxed text-gray-500">{subtitle}</p>
        ) : null}
        {action ? <div className="mt-2.5 flex flex-wrap gap-2">{action}</div> : null}
      </div>

      {/* 吸顶毛玻璃分段切换槽（iOS Segmented Control） */}
      <nav
        aria-label="健康档案分页"
        className="apple-glass sticky top-[var(--app-header-h)] z-10 -mx-4 mt-3 border-b border-gray-200/70 px-4 py-2"
      >
        <div className="relative grid grid-cols-3 rounded-xl bg-gray-100/85 p-1">
          <span
            aria-hidden="true"
            data-segment-idx={slideIdx}
            style={{
              width: 'calc((100% - 0.5rem) / 3)',
              transform: `translate3d(${slideIdx * 100}%, 0, 0)`,
            }}
            className={
              'pointer-events-none absolute bottom-1 left-1 top-1 rounded-lg bg-surface shadow-apple ' +
              (shouldAnimate ? 'transition-transform duration-300 ease-spring' : '')
            }
          />
          {TABS.map(({ to, label, Icon }, idx) => {
            const active = idx === activeIdx;
            return (
              <Link
                key={to}
                to={to}
                aria-current={active ? 'page' : undefined}
                className={
                  'relative z-10 flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-sm transition-[color,transform] duration-200 ease-apple active:scale-[0.97] ' +
                  (active
                    ? 'font-semibold text-brand-700'
                    : 'text-gray-500 hover:text-gray-900')
                }
              >
                <Icon size={15} />
                <span className="whitespace-nowrap">{label}</span>
              </Link>
            );
          })}
        </div>
      </nav>
    </div>
  );
}

export default SubPageHeader;
