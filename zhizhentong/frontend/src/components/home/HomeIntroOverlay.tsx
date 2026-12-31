/* ------------------------------------------------------------------
 * HomeIntroOverlay —— 真实「智诊通」圆角十字新芽图标矢量生长进场动效
 *
 * 根因修复（相对初版）：
 *   1. 通过 createPortal 直挂 document.body，脱离父级 transform 包含块与路由早退
 *   2. 纯净不透明舞台底色（#f4faf8 / dark #0b1513），拒绝半透明毛玻璃叠闪烁骨架屏
 *   3. 零 filter: blur() 在图标与字标上，矢量轮廓全程锐利
 *   4. StrictMode 安全：useState 初始化器纯读取 playedInSession，结束/跳过时才置 true
 *   5. 用 SVG <mask> 沿真实 /logo-mark.svg 的十字、新芽、露珠坐标一笔生长显影
 *
 * 播放策略：
 *   · 首次打开 / 刷新首页（F5）自动播放，单页内切回首页不重复打扰
 *   · URL 带 ?intro=1 可强制重播；首页点击左上角 Logo 也可通过 replaySignal 重播
 *   · 轻触任意处或按 Escape 可立即丝滑跳过
 *   · prefers-reduced-motion: reduce 时直接跳过不渲染
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useId, useRef, useState, type CSSProperties } from 'react';
import { createPortal } from 'react-dom';

const HOLD_MS = 1750;
const EXIT_MS = 480;

/** 本次浏览器标签页生命周期内是否已播完（仅在退出/跳过时置 true，兼容 StrictMode） */
let playedInSession = false;

/** 仅用于单元测试复位会话标记 */
export function resetHomeIntroForTest(): void {
  playedInSession = false;
}

function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined') return true;
  return (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

function shouldPlayOnMount(): boolean {
  if (typeof window === 'undefined' || prefersReducedMotion()) return false;
  try {
    if (new URLSearchParams(window.location.search).get('intro') === '1') return true;
  } catch {
    // 忽略异常，回退会话标记判断
  }
  return !playedInSession;
}

/* 与 public/logo-mark.svg 的 viewBox="23.3 5.9 152.0 152.0" 精确对齐的生长蒙版路径 */
const CROSS_CENTERLINE =
  'M 122 106 L 146 106 C 160 106 166 96 166 82 C 166 68 160 58 146 58 L 125 58 L 125 34 C 125 20 114 13 99 13 C 84 13 74 20 74 34 L 74 58 L 52 58 C 38 58 32 68 32 82 C 32 96 38 106 52 106 L 74 106 L 74 130 C 74 144 84 151 99 151 C 114 151 124 144 124 124';

const LEAF_CENTERLINE =
  'M 74 52 C 76 70 84 82 95 88 C 102 74 118 67 137 74 C 136 88 120 97 96 89 C 102 102 114 112 124 122';

interface DewMote {
  mx: string;
  my: string;
  size: number;
  delay: number;
  color: string;
}

/** 10 颗取自图标原版三段渐变的微光露珠 */
const DEW_MOTES: readonly DewMote[] = [
  { mx: '-112px', my: '-68px', size: 7, delay: 420, color: '#1a9aba' },
  { mx: '-46px', my: '-118px', size: 5, delay: 500, color: '#1e98a6' },
  { mx: '42px', my: '-116px', size: 6, delay: 540, color: '#409c88' },
  { mx: '112px', my: '-64px', size: 8, delay: 480, color: '#8ab062' },
  { mx: '126px', my: '12px', size: 6, delay: 620, color: '#e3d144' },
  { mx: '98px', my: '86px', size: 7, delay: 580, color: '#c2c44d' },
  { mx: '32px', my: '116px', size: 5, delay: 650, color: '#62a473' },
  { mx: '-52px', my: '108px', size: 6, delay: 600, color: '#28999d' },
  { mx: '-122px', my: '42px', size: 7, delay: 520, color: '#1a9aba' },
  { mx: '-102px', my: '-12px', size: 5, delay: 460, color: '#2499a0' },
];

type Phase = 'enter' | 'exiting' | 'done';

export interface HomeIntroOverlayProps {
  /** 递增时重新播放进场动画（如在首页点击左上角 Logo） */
  replaySignal?: number;
}

export function HomeIntroOverlay({ replaySignal = 0 }: HomeIntroOverlayProps) {
  const uid = useId().replace(/:/g, '');
  const maskId = `zhidao-logo-mask-${uid}`;
  const sparkGradId = `zhidao-logo-spark-${uid}`;
  const borderGradId = `zhidao-squircle-border-${uid}`;

  const [phase, setPhase] = useState<Phase>(() => (shouldPlayOnMount() ? 'enter' : 'done'));
  const [runId, setRunId] = useState(0);

  const prevReplayRef = useRef(replaySignal);
  const holdTimerRef = useRef<number | null>(null);
  const doneTimerRef = useRef<number | null>(null);

  const clearTimers = useCallback(() => {
    if (holdTimerRef.current !== null) {
      window.clearTimeout(holdTimerRef.current);
      holdTimerRef.current = null;
    }
    if (doneTimerRef.current !== null) {
      window.clearTimeout(doneTimerRef.current);
      doneTimerRef.current = null;
    }
  }, []);

  const dismiss = useCallback(() => {
    playedInSession = true;
    setPhase((cur) => (cur === 'enter' ? 'exiting' : cur));
  }, []);

  // 响应 replaySignal 递增（点击左上角 Logo 重播）
  useEffect(() => {
    if (replaySignal === prevReplayRef.current) return;
    prevReplayRef.current = replaySignal;
    if (replaySignal <= 0 || prefersReducedMotion()) return;
    clearTimers();
    setRunId((n) => n + 1);
    setPhase('enter');
  }, [replaySignal, clearTimers]);

  // enter 阶段：等待 HOLD_MS 后转入 exiting，并监听 Esc 跳过（兼容 StrictMode 双挂载）
  useEffect(() => {
    if (phase !== 'enter') return;

    holdTimerRef.current = window.setTimeout(() => {
      playedInSession = true;
      holdTimerRef.current = null;
      setPhase('exiting');
    }, HOLD_MS);

    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') dismiss();
    };
    window.addEventListener('keydown', onKeyDown);

    return () => {
      window.removeEventListener('keydown', onKeyDown);
      if (holdTimerRef.current !== null) {
        window.clearTimeout(holdTimerRef.current);
        holdTimerRef.current = null;
      }
    };
  }, [phase, runId, dismiss]);

  // exiting 阶段：独立管理 EXIT_MS 后彻底卸载 DOM，不会被 enter cleanup 误清
  useEffect(() => {
    if (phase !== 'exiting') return;

    doneTimerRef.current = window.setTimeout(() => {
      doneTimerRef.current = null;
      setPhase('done');
    }, EXIT_MS);

    return () => {
      if (doneTimerRef.current !== null) {
        window.clearTimeout(doneTimerRef.current);
        doneTimerRef.current = null;
      }
    };
  }, [phase, runId]);

  useEffect(() => {
    return () => clearTimers();
  }, [clearTimers]);

  if (typeof document === 'undefined' || phase === 'done') return null;

  const exiting = phase === 'exiting';

  const overlay = (
    <div
      key={runId}
      role="presentation"
      data-phase={phase}
      onClick={dismiss}
      className={
        'home-intro-overlay no-print fixed inset-0 z-[100] flex h-dvh w-screen cursor-pointer select-none flex-col items-center justify-center bg-[#f4faf8] transition-[opacity,transform] duration-[480ms] ease-apple dark:bg-[#0b1513] ' +
        (exiting ? 'pointer-events-none scale-[1.03] opacity-0' : 'scale-100 opacity-100')
      }
    >
      {/* 三瓣图标同色系工作室光晕 */}
      <div
        aria-hidden="true"
        className="intro-aurora pointer-events-none absolute h-[460px] w-[560px] max-w-[94vw] rounded-full"
      />

      {/* 无障碍与资源预检语义图片 */}
      <img src="/logo-mark.svg" alt="智诊通" className="sr-only" />

      {/* 中央立体徽章舞台（188×188） */}
      <div className="relative flex h-[220px] w-[220px] items-center justify-center">
        {/* 两圈同心圆角扩散光环 */}
        <span
          aria-hidden="true"
          className="intro-halo pointer-events-none absolute h-[188px] w-[188px] rounded-[46px] border-2 border-[#1a9aba]/35"
        />
        <span
          aria-hidden="true"
          style={{ animationDelay: '580ms' }}
          className="intro-halo pointer-events-none absolute h-[188px] w-[188px] rounded-[46px] border border-[#62a473]/35"
        />

        {/* 10 颗图标原版三色微光露珠 */}
        {DEW_MOTES.map((m, idx) => {
          const style: CSSProperties = {
            width: `${m.size}px`,
            height: `${m.size}px`,
            backgroundColor: m.color,
            boxShadow: `0 0 10px ${m.color}`,
            animationDelay: `${m.delay}ms`,
            ['--mx' as string]: m.mx,
            ['--my' as string]: m.my,
          };
          return (
            <span
              key={idx}
              aria-hidden="true"
              style={style}
              className="intro-mote pointer-events-none absolute left-1/2 top-1/2 rounded-full"
            />
          );
        })}

        {/* Apple Squircle 立体徽章底座 + 真实 /logo-mark.svg 矢量生长动画 */}
        <div
          className={
            'intro-medallion intro-sheen relative flex h-[188px] w-[188px] items-center justify-center overflow-hidden rounded-[44px] bg-white shadow-[0_2px_6px_rgba(16,40,40,0.06),0_26px_60px_-20px_rgba(26,154,186,0.28),0_12px_28px_-14px_rgba(16,40,40,0.14)] dark:bg-[#132320] ' +
            'dark:shadow-[0_4px_12px_rgba(0,0,0,0.35),0_28px_64px_-18px_rgba(26,154,186,0.22)]'
          }
        >
          {/* 细微渐变边框描边 */}
          <svg
            viewBox="0 0 188 188"
            className="pointer-events-none absolute inset-0 h-full w-full"
            aria-hidden="true"
          >
            <defs>
              <linearGradient id={borderGradId} x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stopColor="#1a9aba" stopOpacity="0.55" />
                <stop offset="50%" stopColor="#409c88" stopOpacity="0.35" />
                <stop offset="100%" stopColor="#e3d144" stopOpacity="0.55" />
              </linearGradient>
            </defs>
            <rect
              x="2"
              y="2"
              width="184"
              height="184"
              rx="42"
              fill="none"
              stroke={`url(#${borderGradId})`}
              strokeWidth="2"
              className="intro-stroke-path"
            />
          </svg>

          {/* 核心：144×144 真实 Logo 矢量生长动画（十字 → 新芽 → 露珠涟漪 → 边缘补全） */}
          <svg
            viewBox="23.3 5.9 152.0 152.0"
            className="relative z-10 h-[144px] w-[144px]"
            aria-hidden="true"
          >
            <defs>
              <mask id={maskId} maskUnits="userSpaceOnUse" x="20" y="0" width="160" height="165">
                <rect x="20" y="0" width="160" height="165" fill="#000" />
                {/* 1. 圆角医疗十字一笔生长 */}
                <path
                  d={CROSS_CENTERLINE}
                  pathLength={100}
                  fill="none"
                  stroke="#fff"
                  strokeWidth="19"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  className="logo-mask-cross"
                />
                {/* 2. 中心藤蔓与生命新芽抽枝 */}
                <path
                  d={LEAF_CENTERLINE}
                  pathLength={100}
                  fill="none"
                  stroke="#fff"
                  strokeWidth="19"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  className="logo-mask-leaf"
                />
                {/* 3. 左上生命露珠弹性点亮 */}
                <circle cx="83.6" cy="46.45" r="8" fill="#fff" className="logo-dew-pop" />
                {/* 4. 收尾补全 100% 亚像素轮廓 */}
                <rect x="20" y="0" width="160" height="165" fill="#fff" className="logo-mask-fill" />
              </mask>

              <linearGradient id={sparkGradId} x1="0%" y1="0%" x2="100%" y2="0%">
                <stop offset="0%" stopColor="#1a9aba" />
                <stop offset="50%" stopColor="#409c88" />
                <stop offset="100%" stopColor="#e3d144" />
              </linearGradient>
            </defs>

            {/* 蒙版驱动真实 /logo-mark.svg 显影 */}
            <image
              href="/logo-mark.svg"
              x="23.3"
              y="5.9"
              width="152"
              height="152"
              mask={`url(#${maskId})`}
            />

            {/* 细流光引导线（同步描边后柔和消隐） */}
            <path
              d={CROSS_CENTERLINE}
              pathLength={100}
              fill="none"
              stroke={`url(#${sparkGradId})`}
              strokeWidth="2.4"
              strokeLinecap="round"
              strokeLinejoin="round"
              className="logo-guide-spark"
            />
            <path
              d={LEAF_CENTERLINE}
              pathLength={100}
              fill="none"
              stroke={`url(#${sparkGradId})`}
              strokeWidth="2.2"
              strokeLinecap="round"
              strokeLinejoin="round"
              style={{ animationDelay: '380ms' }}
              className="logo-guide-spark"
            />

            {/* 左上露珠双圈水波涟漪 */}
            <circle
              cx="83.6"
              cy="46.45"
              r="7"
              fill="none"
              stroke="#1a9aba"
              strokeWidth="1.8"
              className="logo-dew-ripple"
            />
            <circle
              cx="83.6"
              cy="46.45"
              r="7"
              fill="none"
              stroke="#409c88"
              strokeWidth="1.2"
              style={{ animationDelay: '900ms' }}
              className="logo-dew-ripple"
            />
          </svg>
        </div>
      </div>

      {/* 高对比清晰字标（无 blur，锐利到位） */}
      <div className="relative mt-6 flex flex-col items-center px-6 text-center">
        <div className="intro-wordmark bg-gradient-to-r from-[#1a9aba] via-[#2c9999] to-[#76aa6a] bg-clip-text text-3xl font-bold tracking-[0.1em] text-transparent">
          智诊通
        </div>
        <p
          className="mt-2 animate-fade-up text-sm font-medium text-gray-600 dark:text-gray-300"
          style={{ animationDelay: '620ms' }}
        >
          把散落在各家医院的病历，收回到你自己手里
        </p>
      </div>

      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          dismiss();
        }}
        className="mt-8 animate-fade-in rounded-full px-3.5 py-1 text-2xs tracking-wide text-gray-400 transition-colors hover:text-gray-600 dark:hover:text-gray-200"
        style={{ animationDelay: '780ms' }}
      >
        轻触任意处进入
      </button>
    </div>
  );

  return createPortal(overlay, document.body);
}

export default HomeIntroOverlay;
