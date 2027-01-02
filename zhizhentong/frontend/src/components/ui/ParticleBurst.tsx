/* ------------------------------------------------------------------
 * ParticleBurst —— Apple Watch 圆环闭环风格光波 + 微光绽放反馈
 *
 * 用于服药打卡（「已服用」）和全天服药满档（如 3/3）两个正向节点。
 * celebrate 模式额外叠加一层柔和扩散光环波纹（animate-ring-expand）。
 * 零外部依赖，780ms 后自动卸载 DOM；prefers-reduced-motion 下隐藏。
 * ------------------------------------------------------------------ */

import { useEffect, useState, type CSSProperties } from 'react';
import { cn } from '../../lib/utils';

export interface ParticleBurstProps {
  /** 每次递增且 > 0 时触发一轮粒子绽放 */
  burstKey: number;
  /** soft: 8 颗小微点（单次打卡）；celebrate: 16 颗微光点 + 圆环扩散光波 */
  intensity?: 'soft' | 'celebrate';
  className?: string;
}

interface BurstSpec {
  bx: string;
  by: string;
  size: number;
  rot: string;
  delay: number;
  colorClass: string;
  glow?: boolean;
}

const SOFT_SPECS: readonly BurstSpec[] = [
  { bx: '-22px', by: '-16px', size: 4, rot: '-25deg', delay: 0, colorClass: 'bg-brand-500' },
  { bx: '0px', by: '-26px', size: 5, rot: '10deg', delay: 18, colorClass: 'bg-brand-300', glow: true },
  { bx: '22px', by: '-14px', size: 4, rot: '30deg', delay: 14, colorClass: 'bg-accent' },
  { bx: '26px', by: '4px', size: 3.5, rot: '45deg', delay: 32, colorClass: 'bg-brand-400' },
  { bx: '14px', by: '18px', size: 3.5, rot: '15deg', delay: 28, colorClass: 'bg-green-500' },
  { bx: '-14px', by: '16px', size: 3.5, rot: '-35deg', delay: 24, colorClass: 'bg-brand-400' },
  { bx: '-26px', by: '2px', size: 4, rot: '-18deg', delay: 10, colorClass: 'bg-accent' },
  { bx: '9px', by: '-22px', size: 3.5, rot: '50deg', delay: 36, colorClass: 'bg-green-500' },
];

const CELEBRATE_SPECS: readonly BurstSpec[] = Array.from({ length: 16 }, (_, i) => {
  const angle = (Math.PI * 2 * i) / 16 - Math.PI / 2;
  const radius = i % 2 === 0 ? 48 : 34;
  const colors = ['bg-brand-400', 'bg-brand-300', 'bg-accent', 'bg-green-500'];
  return {
    bx: `${Math.round(Math.cos(angle) * radius)}px`,
    by: `${Math.round(Math.sin(angle) * radius)}px`,
    size: i % 3 === 0 ? 6 : 4,
    rot: `${i * 22.5 - 90}deg`,
    delay: (i % 4) * 26,
    colorClass: colors[i % colors.length]!,
    glow: i % 2 === 0,
  };
});

export function ParticleBurst({ burstKey, intensity = 'soft', className }: ParticleBurstProps) {
  const [activeKey, setActiveKey] = useState(0);

  useEffect(() => {
    if (burstKey <= 0) return;
    setActiveKey(burstKey);
    const timer = window.setTimeout(() => {
      setActiveKey((cur) => (cur === burstKey ? 0 : cur));
    }, 780);
    return () => window.clearTimeout(timer);
  }, [burstKey]);

  if (activeKey === 0) return null;

  const specs = intensity === 'celebrate' ? CELEBRATE_SPECS : SOFT_SPECS;

  return (
    <span
      key={activeKey}
      aria-hidden="true"
      className={cn(
        'particle-burst pointer-events-none absolute left-1/2 top-1/2 z-20 h-0 w-0 motion-reduce:hidden no-print',
        className,
      )}
    >
      {intensity === 'celebrate' ? (
        <span className="particle-ring absolute left-0 top-0 h-14 w-14 animate-ring-expand rounded-full border-2 border-brand-400/70" />
      ) : null}
      {specs.map((p, i) => {
        const style: CSSProperties = {
          width: `${p.size}px`,
          height: `${p.size}px`,
          animationDelay: `${p.delay}ms`,
          ['--bx' as string]: p.bx,
          ['--by' as string]: p.by,
          ['--rot' as string]: p.rot,
        };
        return (
          <span
            key={i}
            style={style}
            className={cn(
              'particle-burst-dot absolute left-0 top-0 rounded-full',
              p.glow && 'shadow-[0_0_8px_rgb(var(--brand-300)/0.75)]',
              p.colorClass,
            )}
          />
        );
      })}
    </span>
  );
}

export default ParticleBurst;
