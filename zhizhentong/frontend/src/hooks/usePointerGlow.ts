/* ------------------------------------------------------------------
 * usePointerGlow —— Apple.com Bento 卡片随鼠标光学高光
 *
 * 通过 requestAnimationFrame 节流直接写 CSS 变量（--mx / --my / --glow-opacity），
 * 零 React 重渲染；仅响应鼠标指针且尊重 prefers-reduced-motion。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useRef, type PointerEvent as ReactPointerEvent } from 'react';

export function usePointerGlow<T extends HTMLElement = HTMLElement>() {
  const ref = useRef<T>(null);
  const rafRef = useRef<number>(0);

  useEffect(() => {
    return () => {
      if (rafRef.current && typeof window !== 'undefined') {
        window.cancelAnimationFrame(rafRef.current);
      }
    };
  }, []);

  const onPointerMove = useCallback((e: ReactPointerEvent<T>) => {
    if (e.pointerType && e.pointerType !== 'mouse') return;
    if (
      typeof window !== 'undefined' &&
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches
    ) {
      return;
    }

    const el = ref.current;
    if (!el) return;
    const clientX = e.clientX;
    const clientY = e.clientY;

    if (rafRef.current) window.cancelAnimationFrame(rafRef.current);
    rafRef.current = window.requestAnimationFrame(() => {
      const rect = el.getBoundingClientRect();
      el.style.setProperty('--mx', `${Math.round(clientX - rect.left)}px`);
      el.style.setProperty('--my', `${Math.round(clientY - rect.top)}px`);
      el.style.setProperty('--glow-opacity', '1');
      rafRef.current = 0;
    });
  }, []);

  const onPointerLeave = useCallback(() => {
    const el = ref.current;
    if (!el) return;
    if (rafRef.current && typeof window !== 'undefined') {
      window.cancelAnimationFrame(rafRef.current);
      rafRef.current = 0;
    }
    el.style.setProperty('--glow-opacity', '0');
  }, []);

  return {
    ref,
    handlers: { onPointerMove, onPointerLeave },
  };
}
