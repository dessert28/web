/* ------------------------------------------------------------------
 * AmbientParticles —— Apple 光学景深散景光斑（Optical Bokeh Motes）
 *
 * ============ 为什么去掉连线粒子 ============
 *
 * 连线蜘蛛网是 2018 年的旧科技感视觉；Apple 的质感来自**多层光学景深**：
 *   · 远景层（depth 0）：大径极淡柔焦 bokeh，慢慢呼吸漂浮
 *   · 中景层（depth 1）：半透柔光球，对角线缓慢上浮 + 轻微正弦摇摆
 *   · 近景层（depth 2）：细腻微光点，随鼠标产生 ±6px 阻尼视差（visionOS 景深感）
 *
 * 全程零外部依赖，兼容浅/深色切换、后台暂停、prefers-reduced-motion、
 * 打印隐藏以及 jsdom 单测安全降级。
 * ------------------------------------------------------------------ */

import { useEffect, useRef } from 'react';
import { cn } from '../../lib/utils';

export interface AmbientParticlesProps {
  variant?: 'hero' | 'auth';
  className?: string;
}

interface BokehMote {
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  alpha: number;
  depth: 0 | 1 | 2;
  colorIdx: 0 | 1 | 2;
  phase: number;
  swayAmp: number;
  swaySpeed: number;
}

function readRgbVar(name: string, fallback: string): string {
  try {
    const raw = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
    const parts = raw.split(/\s+/).filter(Boolean);
    if (parts.length === 3) return `${parts[0]}, ${parts[1]}, ${parts[2]}`;
  } catch {
    // 忽略异常，回退默认三元组
  }
  return fallback;
}

function readPalette(): [string, string, string] {
  return [
    readRgbVar('--brand-400', '45, 212, 191'),
    readRgbVar('--appt-solid', '37, 99, 235'),
    readRgbVar('--accent', '176, 81, 46'),
  ];
}

function seedMotes(count: number, width: number, height: number, variant: 'hero' | 'auth'): BokehMote[] {
  const motes: BokehMote[] = [];
  for (let i = 0; i < count; i++) {
    const depth: 0 | 1 | 2 = i % 5 === 0 ? 0 : i % 3 === 0 ? 2 : 1;
    // hero 模式优先分布在右上与中上部留白区，避开标题文字和主按钮
    const biasTopRight = variant === 'hero' && i % 4 !== 0;
    const x = biasTopRight
      ? width * (0.4 + Math.random() * 0.6)
      : Math.random() * width;
    const y = biasTopRight
      ? height * (0.04 + Math.random() * 0.62)
      : Math.random() * height;

    const r =
      depth === 0
        ? (variant === 'hero' ? 16 : 22) + Math.random() * 14
        : depth === 1
          ? (variant === 'hero' ? 7 : 9) + Math.random() * 6
          : 2.2 + Math.random() * 2.8;

    const alpha =
      depth === 0
        ? 0.08 + Math.random() * 0.06
        : depth === 1
          ? 0.1 + Math.random() * 0.09
          : 0.22 + Math.random() * 0.18;

    const colorIdx: 0 | 1 | 2 = i % 6 === 0 ? 2 : i % 3 === 0 ? 1 : 0;

    motes.push({
      x,
      y,
      vx: (Math.random() - 0.35) * (depth === 0 ? 0.05 : depth === 1 ? 0.09 : 0.12),
      vy: -(0.04 + Math.random() * (depth === 0 ? 0.05 : depth === 1 ? 0.1 : 0.14)),
      r,
      alpha,
      depth,
      colorIdx,
      phase: Math.random() * Math.PI * 2,
      swayAmp: depth === 0 ? 6 : depth === 1 ? 10 : 12,
      swaySpeed: 0.00035 + Math.random() * 0.00035,
    });
  }
  return motes;
}

export function AmbientParticles({ variant = 'hero', className }: AmbientParticlesProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof document === 'undefined') return;
    const canvas = canvasRef.current;
    if (!canvas) return;

    let ctx: CanvasRenderingContext2D | null = null;
    try {
      ctx = canvas.getContext('2d');
    } catch {
      return;
    }
    if (!ctx) return;

    const moteCount = variant === 'hero' ? 14 : 20;
    let palette = readPalette();
    let width = 0;
    let height = 0;
    let dpr = Math.min(window.devicePixelRatio || 1, 2);
    let motes: BokehMote[] = [];
    let rafId = 0;
    let running = false;
    let disposed = false;

    // 极柔和鼠标视差目标值与当前阻尼值（±6px）
    let targetPx = 0;
    let targetPy = 0;
    let currentPx = 0;
    let currentPy = 0;

    const mql =
      typeof window.matchMedia === 'function'
        ? window.matchMedia('(prefers-reduced-motion: reduce)')
        : null;
    let reducedMotion = mql?.matches ?? false;

    const drawFrame = (timeMs: number) => {
      if (!ctx || width <= 0 || height <= 0) return;
      ctx.clearRect(0, 0, width, height);

      if (!reducedMotion) {
        currentPx += (targetPx - currentPx) * 0.05;
        currentPy += (targetPy - currentPy) * 0.05;
      }

      const t = timeMs * 0.0009;
      for (const m of motes) {
        const depthFactor = m.depth === 0 ? 0.35 : m.depth === 1 ? 0.7 : 1.0;
        const swayX = reducedMotion ? 0 : Math.sin(timeMs * m.swaySpeed + m.phase) * m.swayAmp;
        const breathe = reducedMotion ? 1 : 0.78 + 0.22 * Math.sin(t + m.phase);
        const drawX = m.x + swayX + currentPx * depthFactor;
        const drawY = m.y + currentPy * depthFactor;
        const rgb = palette[m.colorIdx];
        const a = m.alpha * breathe;

        if (m.depth === 2) {
          // 近景微光点：核心亮、外晕极柔
          const grad = ctx.createRadialGradient(drawX, drawY, 0, drawX, drawY, m.r * 2.4);
          grad.addColorStop(0, `rgba(${rgb}, ${a.toFixed(4)})`);
          grad.addColorStop(0.45, `rgba(${rgb}, ${(a * 0.38).toFixed(4)})`);
          grad.addColorStop(1, `rgba(${rgb}, 0)`);
          ctx.fillStyle = grad;
          ctx.beginPath();
          ctx.arc(drawX, drawY, m.r * 2.4, 0, Math.PI * 2);
          ctx.fill();
        } else {
          // 远/中景光学散景圆斑
          const grad = ctx.createRadialGradient(drawX, drawY, 0, drawX, drawY, m.r);
          grad.addColorStop(0, `rgba(${rgb}, ${(a * 0.9).toFixed(4)})`);
          grad.addColorStop(0.55, `rgba(${rgb}, ${(a * 0.42).toFixed(4)})`);
          grad.addColorStop(1, `rgba(${rgb}, 0)`);
          ctx.fillStyle = grad;
          ctx.beginPath();
          ctx.arc(drawX, drawY, m.r, 0, Math.PI * 2);
          ctx.fill();
        }
      }
    };

    const step = (timeMs: number) => {
      if (disposed || !running) return;
      for (const m of motes) {
        m.x += m.vx;
        m.y += m.vy;

        const pad = m.r + 16;
        if (m.x < -pad) m.x = width + pad;
        else if (m.x > width + pad) m.x = -pad;
        if (m.y < -pad) m.y = height + pad;
        else if (m.y > height + pad) m.y = -pad;
      }
      drawFrame(timeMs);
      rafId = window.requestAnimationFrame(step);
    };

    const stopLoop = () => {
      running = false;
      if (rafId) {
        window.cancelAnimationFrame(rafId);
        rafId = 0;
      }
    };

    const startLoop = () => {
      if (disposed || running || reducedMotion || document.hidden) return;
      running = true;
      rafId = window.requestAnimationFrame(step);
    };

    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      const nextW = Math.max(0, Math.floor(rect.width));
      const nextH = Math.max(0, Math.floor(rect.height));
      if (nextW === 0 || nextH === 0) return;

      dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = nextW;
      height = nextH;
      canvas.width = Math.floor(width * dpr);
      canvas.height = Math.floor(height * dpr);
      ctx?.setTransform(dpr, 0, 0, dpr, 0, 0);

      if (motes.length === 0) {
        motes = seedMotes(moteCount, width, height, variant);
      } else {
        for (const m of motes) {
          m.x = Math.min(Math.max(m.x, 0), width);
          m.y = Math.min(Math.max(m.y, 0), height);
        }
      }
      drawFrame(0);
    };

    resize();
    startLoop();

    let ro: ResizeObserver | null = null;
    if (typeof ResizeObserver !== 'undefined') {
      ro = new ResizeObserver(resize);
      ro.observe(canvas);
    }

    const onPointerMove = (e: PointerEvent) => {
      if (reducedMotion || (e.pointerType && e.pointerType !== 'mouse')) return;
      const vw = window.innerWidth || 1;
      const vh = window.innerHeight || 1;
      targetPx = (e.clientX / vw - 0.5) * 12;
      targetPy = (e.clientY / vh - 0.5) * 12;
    };
    window.addEventListener('pointermove', onPointerMove, { passive: true });

    const onVisibility = () => {
      if (document.hidden) stopLoop();
      else startLoop();
    };
    document.addEventListener('visibilitychange', onVisibility);

    const onMotionChange = (e: MediaQueryListEvent) => {
      reducedMotion = e.matches;
      if (reducedMotion) {
        targetPx = 0;
        targetPy = 0;
        currentPx = 0;
        currentPy = 0;
        stopLoop();
        drawFrame(0);
      } else {
        startLoop();
      }
    };
    mql?.addEventListener?.('change', onMotionChange);

    // 浅/深色切换即时同步色板
    const mo =
      typeof MutationObserver !== 'undefined'
        ? new MutationObserver(() => {
            palette = readPalette();
            drawFrame(0);
          })
        : null;
    mo?.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] });

    return () => {
      disposed = true;
      stopLoop();
      ro?.disconnect();
      mo?.disconnect();
      window.removeEventListener('pointermove', onPointerMove);
      document.removeEventListener('visibilitychange', onVisibility);
      mql?.removeEventListener?.('change', onMotionChange);
    };
  }, [variant]);

  return (
    <canvas
      ref={canvasRef}
      aria-hidden="true"
      className={cn(
        'ambient-particles pointer-events-none absolute inset-0 h-full w-full no-print',
        className,
      )}
    />
  );
}

export default AmbientParticles;
