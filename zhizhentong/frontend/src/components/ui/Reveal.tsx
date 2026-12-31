/* ------------------------------------------------------------------
 * Reveal —— Apple.com 风格滚动平滑浮现
 *
 * 首次进入视口时淡入 + 轻微上移 + 极淡去模糊（520ms），只触发一次。
 * jsdom / 不支持 IntersectionObserver / 开启 prefers-reduced-motion 时
 * 初始直接可见，保证无障碍与测试无闪烁延迟。
 * ------------------------------------------------------------------ */

import { useEffect, useRef, useState, type ReactNode } from 'react';
import { cn } from '../../lib/utils';

export interface RevealProps {
  children: ReactNode;
  /** 错峰延迟（ms） */
  delay?: number;
  className?: string;
}

function shouldShowImmediately(): boolean {
  if (typeof window === 'undefined') return true;
  if (typeof IntersectionObserver === 'undefined') return true;
  if (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  ) {
    return true;
  }
  return false;
}

export function Reveal({ children, delay = 0, className }: RevealProps) {
  const ref = useRef<HTMLDivElement>(null);
  const [visible, setVisible] = useState<boolean>(() => shouldShowImmediately());

  useEffect(() => {
    if (visible) return;
    const el = ref.current;
    if (!el || typeof IntersectionObserver === 'undefined') {
      setVisible(true);
      return;
    }

    const io = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          setVisible(true);
          io.disconnect();
        }
      },
      { threshold: 0.08, rootMargin: '0px 0px -24px 0px' },
    );

    io.observe(el);
    return () => io.disconnect();
  }, [visible]);

  return (
    <div
      ref={ref}
      data-visible={visible ? 'true' : 'false'}
      style={delay > 0 ? { transitionDelay: `${delay}ms` } : undefined}
      className={cn('apple-reveal', className)}
    >
      {children}
    </div>
  );
}

export default Reveal;
