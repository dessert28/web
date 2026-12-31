/* ------------------------------------------------------------------
 * Stat —— Apple Health 风格统计小卡（带阻尼数字递增）
 *
 * 健康管家顶部那三格与管理后台概览四格共用此组件。
 * 当 value 为有限数字时，在真实浏览器下以 450ms 三次阻尼曲线平滑递增；
 * 在 jsdom（无 IntersectionObserver）或 prefers-reduced-motion 下直接渲染目标值，
 * 保证无障碍与同步测试断言零延迟准确。
 * ------------------------------------------------------------------ */

import { useEffect, useRef, useState, type ReactNode } from 'react';
import { cn } from '../../lib/utils';
import { TONE_TEXT, type Tone } from './tokens';

export interface StatProps {
  label: ReactNode;
  value: ReactNode;
  hint?: ReactNode;
  /** 数字的颜色。默认中性 —— 只有"异常"才该让数字变色 */
  tone?: Tone;
  className?: string;
}

const TONE_NUM: Partial<Record<Tone, string>> = {
  alert: 'text-alert',
  clinical: 'text-clinical',
  critical: 'text-critical',
  done: 'text-done',
  brand: 'text-brand-700',
};

function canAnimateNumber(): boolean {
  if (typeof window === 'undefined') return false;
  if (typeof IntersectionObserver === 'undefined') return false;
  if (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  ) {
    return false;
  }
  return true;
}

function CountUpNumber({ target }: { target: number }) {
  const isInt = Number.isInteger(target);
  const [display, setDisplay] = useState<number>(() => (canAnimateNumber() ? 0 : target));
  const prevRef = useRef<number>(canAnimateNumber() ? 0 : target);

  useEffect(() => {
    if (!canAnimateNumber()) {
      prevRef.current = target;
      setDisplay(target);
      return;
    }

    const from = prevRef.current;
    if (from === target) {
      setDisplay(target);
      return;
    }

    const duration = 450;
    const start = performance.now();
    let raf = 0;

    const tick = (now: number) => {
      const t = Math.min(1, (now - start) / duration);
      // easeOutCubic 阻尼收敛
      const eased = 1 - Math.pow(1 - t, 3);
      const next = from + (target - from) * eased;
      setDisplay(isInt ? Math.round(next) : Number(next.toFixed(1)));
      if (t < 1) {
        raf = window.requestAnimationFrame(tick);
      } else {
        prevRef.current = target;
        setDisplay(target);
      }
    };

    raf = window.requestAnimationFrame(tick);
    return () => window.cancelAnimationFrame(raf);
  }, [target, isInt]);

  return <>{display}</>;
}

export function Stat({ label, value, hint, tone = 'neutral', className }: StatProps) {
  const numeric = typeof value === 'number' && Number.isFinite(value);

  return (
    <div
      className={cn(
        'rounded-2xl border border-gray-200/80 bg-surface p-3.5 shadow-apple transition-transform duration-200 ease-apple hover:-translate-y-0.5',
        className,
      )}
    >
      <div className="text-xs text-gray-500">{label}</div>
      <div
        className={cn(
          'mt-1 text-2xl font-semibold tabular-nums',
          TONE_NUM[tone] ?? TONE_TEXT.neutral,
        )}
      >
        {numeric ? <CountUpNumber target={value} /> : value}
      </div>
      {hint ? <div className="mt-0.5 text-xs leading-relaxed text-gray-500">{hint}</div> : null}
    </div>
  );
}
