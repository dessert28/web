/* ------------------------------------------------------------------
 * 应用外壳：顶部栏 + 内容区
 *
 * ============ 导航从 7 项收到 5 项 ============
 *
 * 改版前是「今日 / 问诊 / 挂号 / 到院 / 健康管家 / 我的病历 / 就诊摘要」，
 * 七个入口平铺。问题是它们不在同一个层级上：
 *   · 问诊、挂号、到院 是**动作**，随时会用；
 *   · 健康管家、病历、摘要 是**资料**，是"我去翻一下"才去的。
 * 平铺的结果是顶栏挤到必须横滑，而横滑意味着最后两项等于不存在。
 *
 * 患者端一级导航改为 5 大频道：首页 / 导诊 / 就医 / 档案 / 我的。
 * 频道内部的子页切换交由 ChannelTabBar 统一承载，
 * 「我的」则彻底瘦身回归个人身份、偏好设置、通知与隐私。
 *
 * ============ 顶栏为什么只放图标 ============
 *
 * 五个导航项 + 三个控件在 672px 里刚好；再塞"标准/大/特大"三个字的
 * 字号按钮就必然溢出（132% 字号下尤其明显）。
 * 所以字号改成**单按钮循环**（标准→大→特大），当前档位写在
 * aria-label 与 title 里；三档的显式选择放在「我的 → 字体大小」，
 * 需要慢慢调的人在那里能一次看全三个选项。
 * ------------------------------------------------------------------ */

import { Suspense, useCallback, useLayoutEffect, useRef, useState } from 'react';
import { Link, Navigate, Outlet, useLocation } from 'react-router-dom';
import Logo from './components/ui/Logo';
import { currentRole, isSignedOut } from './lib/api';
import DemoGuide from './components/DemoGuide';
import { HomeIntroOverlay } from './components/home/HomeIntroOverlay';
import MemberSwitcher from './components/MemberSwitcher';
import { GearIcon, GuideIcon, MoonIcon, SunIcon, TypeIcon } from './components/ui/icons';
import { TEXT_SCALE_OPTIONS } from './hooks/useTextScale';
import { UiPrefsProvider, useUiPrefs } from './hooks/ui-prefs';
import OfflineBanner from './components/OfflineBanner';
import DemoDataBanner from './components/home/DemoDataBanner';
import { useJudgeMode } from './hooks/useJudgeMode';
import ChannelTabBar from './components/ChannelTabBar';
import PatientTabBar from './components/PatientTabBar';
import { PATIENT_NAV as NAV, isPatientNavActive as isActive } from './components/patient-nav';

/**
 * Provider 必须在 App 之外：顶栏和页面里都要读同一份字号/主题，
 * 而 App 自己是顶栏的渲染者，没法读到自己提供的 context。
 */
export default function App() {
  return (
    <UiPrefsProvider>
      <AppShell />
    </UiPrefsProvider>
  );
}

function AppShell() {
  const { pathname } = useLocation();
  const { scale, setScale, resolvedTheme: resolved, themeMode: mode, toggleTheme: toggle } =
    useUiPrefs();
  /** 评审模式（?judge=1）才展示演示导览与模型设置，日常患者界面不暴露开发工具 */
  const judge = useJudgeMode();
  const [guideOpen, setGuideOpen] = useState(false);
  const [introReplay, setIntroReplay] = useState(0);

  /* iOS / macOS 滑动毛玻璃导航胶囊 */
  const navRef = useRef<HTMLElement>(null);
  const linkRefs = useRef<Partial<Record<string, HTMLAnchorElement | null>>>({});
  const [pill, setPill] = useState<{ left: number; width: number; ready: boolean; animate: boolean }>({
    left: 0,
    width: 0,
    ready: false,
    animate: false,
  });

  const activeNavTo = NAV.find((n) => isActive(pathname, n.to))?.to ?? null;

  const measurePill = useCallback(
    (animate: boolean) => {
      const navEl = navRef.current;
      const targetEl = activeNavTo ? linkRefs.current[activeNavTo] : null;
      if (!navEl || !targetEl || targetEl.offsetWidth === 0) {
        setPill((prev) => (prev.ready ? { ...prev, ready: false, animate: false } : prev));
        return;
      }
      setPill((prev) => ({
        left: targetEl.offsetLeft,
        width: targetEl.offsetWidth,
        ready: true,
        animate: animate && prev.ready,
      }));
    },
    [activeNavTo],
  );

  useLayoutEffect(() => {
    measurePill(true);
    const navEl = navRef.current;
    if (!navEl || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => measurePill(false));
    ro.observe(navEl);
    return () => ro.disconnect();
  }, [measurePill, scale]);

  /*
   * 退出后的兜底守卫。
   * 「我的」页退出时会主动 navigate('/login')，这一层是给"后退按钮回到
   * 主应用"和"直接输入地址"准备的：只要用户明确退出了，就不能再被
   * ensureLogin 悄悄登回去。登录/注册/协议页是 App 的兄弟路由，不受影响。
   */
  if (isSignedOut()) return <Navigate to="/login" replace />;

  /*
   * 按角色决定首页落在哪。
   *
   * 管理员登录后停在患者首页是错的体验：他会先看到"今天要吃什么药"，
   * 然后自己去顶栏找一个不存在的后台入口。医生的同理。
   *
   * 这一层不是权限：改前端只能改自己看到什么，改不了接口能返回什么。
   * 工作台里已经没有"回患者端"的链接（两个 Shell 的品牌区各自回本端
   * 首页），所以这里不需要任何绕过标记 —— 唯一的例外是"我的"页里
   * 明确点角色入口时，本来就是去 /admin 或 /doctor，不经过 "/"。
   */
  const role = currentRole();
  if (role === 'ADMIN' && pathname === '/') {
    return <Navigate to="/admin" replace />;
  }
  if (role === 'DOCTOR' && pathname === '/') {
    return <Navigate to="/doctor" replace />;
  }

  /*
   * 工作台（管理端 / 医生端）不套患者端外壳。
   *
   * 患者端是 672px 单列流，服务于"焦虑状态下看一屏"；后台要的是
   * 宽表格、并排图表、侧栏导航。共用一个 <main> 的宽度上限，
   * 等于让后台永远活在手机宽度里 —— 这里直接交出去，由各自的
   * Shell 决定骨架。
   */
  if (pathname.startsWith('/admin') || pathname.startsWith('/doctor')) {
    return (
      <>
        <DemoDataBanner />
        <OfflineBanner />
        <Suspense
          fallback={<div className="py-20 text-center text-sm text-gray-400">载入中…</div>}
        >
          <div key={pathname} className="flex flex-1 flex-col animate-route-enter">
            <Outlet />
          </div>
        </Suspense>
      </>
    );
  }

  /*
   * 单按钮循环切档。
   * 顺序固定为 标准 → 大 → 特大 → 标准：只有三档，绕一圈就能回来，
   * 不会像"只放大"那样把人卡在特大档出不去。
   */
  const scaleIndex = TEXT_SCALE_OPTIONS.findIndex((o) => o.value === scale);
  const nextScale = TEXT_SCALE_OPTIONS[(scaleIndex + 1) % TEXT_SCALE_OPTIONS.length] ?? TEXT_SCALE_OPTIONS[0]!;
  const scaleLabel = TEXT_SCALE_OPTIONS[scaleIndex]?.label ?? '标准';

  const wide =
    pathname === '/' ||
    pathname === '/records' ||
    pathname === '/summary' ||
    pathname === '/health' ||
    pathname === '/care';

  return (
    <div className="flex min-h-dvh flex-col pb-[var(--app-tabbar-h)]">
      {pathname === '/' ? <HomeIntroOverlay replaySignal={introReplay} /> : null}
      <DemoDataBanner />
      <OfflineBanner />
      <header className="apple-glass sticky top-0 z-20 border-b border-gray-200/70 pt-[env(safe-area-inset-top)] transition-colors">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-2.5 pl-[max(1rem,env(safe-area-inset-left,0px))] pr-[max(1rem,env(safe-area-inset-right,0px))]">
          <Link
            to="/"
            onClick={() => {
              if (pathname === '/') setIntroReplay((n) => n + 1);
            }}
            aria-label="智诊通 · 回到首页"
            className="group flex h-14 shrink-0 items-center gap-2 whitespace-nowrap"
          >
            <span className="transition-transform duration-200 ease-spring group-hover:scale-105 group-active:scale-95">
              <Logo size={36} />
            </span>
            <span className="hidden text-sm font-semibold tracking-wide text-gray-900 sm:inline">
              智诊通
            </span>
          </Link>

          {/*
            手机（<640px）：顶栏只留控件行，导航交给底部 Tab 栏，
            拇指热区即可到达，也不再挤占顶栏宽度。
            桌面（≥640px）：回到单行，保留横滑 + 右侧渐隐兜底。
            选中胶囊采用 iOS / macOS 弹簧滑行毛玻璃指示器。
          */}
          <nav
            ref={navRef}
            className="relative hidden items-center gap-0.5 whitespace-nowrap sm:ml-auto sm:flex sm:min-w-0 sm:justify-start sm:overflow-x-auto sm:[mask-image:linear-gradient(to_right,black_calc(100%-18px),transparent)] sm:[scrollbar-width:none] sm:[&::-webkit-scrollbar]:hidden"
            aria-label="主导航"
          >
            {pill.ready ? (
              <span
                aria-hidden="true"
                style={{
                  width: `${pill.width}px`,
                  transform: `translate3d(${pill.left}px, 0, 0)`,
                }}
                className={
                  'pointer-events-none absolute left-0 top-1/2 h-8 -translate-y-1/2 rounded-full bg-brand-50/95 shadow-sm ring-1 ring-brand-200/70 ' +
                  (pill.animate
                    ? 'transition-[transform,width] duration-300 ease-spring'
                    : '')
                }
              />
            ) : null}
            {NAV.map((n) => {
              const active = isActive(pathname, n.to);
              return (
                <Link
                  key={n.to}
                  to={n.to}
                  ref={(el) => {
                    linkRefs.current[n.to] = el;
                  }}
                  className={
                    'relative z-10 shrink-0 rounded-full px-2.5 py-1.5 text-sm transition-[color,background-color,transform] duration-200 ease-apple active:scale-95 ' +
                    (active
                      ? pill.ready
                        ? 'font-semibold text-brand-700'
                        : 'bg-brand-50 font-semibold text-brand-700 shadow-sm ring-1 ring-brand-200/60'
                      : 'text-gray-500 hover:bg-gray-100/70 hover:text-gray-900')
                  }
                  aria-current={active ? 'page' : undefined}
                >
                  {n.label}
                </Link>
              );
            })}
          </nav>

          {/* 控件组：常驻第一行右侧，手机/桌面同一份，不与导航抢位置 */}
          <div className="ml-auto flex h-14 items-center gap-2.5">
            {/*
              演示导览：四张卡片把分散在四个页面的亮点串成一条 2 分钟路径。
              窄屏只留图标，第一行更宽松。
            */}
            <MemberSwitcher />

            {judge ? (
              <button
                type="button"
                onClick={() => setGuideOpen(true)}
                aria-label="打开演示导览"
                title="2 分钟看懂智诊通"
                className="flex h-10 shrink-0 items-center gap-1 rounded-lg border border-brand-200 bg-brand-50 px-2 text-brand-700 transition-[transform,background-color,color,border-color] duration-200 ease-apple hover:bg-brand-100 active:scale-95 sm:px-2.5"
              >
                <GuideIcon size={15} />
                <span className="hidden text-2xs font-medium sm:inline">演示导览</span>
              </button>
            ) : null}

            {/*
              字号：一个按钮循环三档。
              需要它的人不会去翻设置，翻不到就等于没有 —— 所以它必须在顶栏。
            */}
            <button
              type="button"
              onClick={() => setScale(nextScale.value)}
              aria-label={`字号：当前${scaleLabel}，点一下切到${nextScale.label}`}
              title={`字号：${scaleLabel}（点一下切到${nextScale.label}）`}
              className="flex h-10 min-w-10 shrink-0 items-center justify-center gap-0.5 rounded-lg border border-gray-200 bg-surface/85 px-2 text-gray-500 transition-[transform,background-color,color,border-color] duration-200 ease-apple hover:text-gray-900 active:scale-95"
            >
              <TypeIcon size={15} />
              <span className="text-2xs font-medium tabular-nums">{scaleLabel}</span>
            </button>

            {/*
              深色切换。只放一个图标，而不是"跟随系统/浅色/深色"三段控件 ——
              顶栏放不下，三选一留在「我的」页。
            */}
            <button
              type="button"
              onClick={toggle}
              aria-label={resolved === 'dark' ? '切换到浅色模式' : '切换到深色模式'}
              title={
                resolved === 'dark'
                  ? '切换到浅色模式'
                  : `切换到深色模式${mode === 'system' ? '（现在是跟随系统）' : ''}`
              }
              className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border border-gray-200 bg-surface/85 text-gray-500 transition-[transform,background-color,color,border-color] duration-200 ease-apple hover:text-gray-900 active:scale-95"
            >
              {resolved === 'dark' ? <SunIcon size={16} /> : <MoonIcon size={16} />}
            </button>

            {/*
              模型设置只属于评审/开发场景：日常患者顶栏只保留字号与主题。
            */}
            {judge ? (
              <Link
                to="/settings"
                aria-label="模型设置"
                title="模型设置（填 API Key）"
                aria-current={pathname === '/settings' ? 'page' : undefined}
                className={
                  'flex h-10 w-10 shrink-0 items-center justify-center rounded-lg border transition-colors ' +
                  (pathname === '/settings'
                    ? 'border-brand-300 bg-brand-50 text-brand-700'
                    : 'border-gray-200 bg-surface text-gray-500 hover:text-gray-900')
                }
              >
                <GearIcon size={16} />
              </Link>
            ) : null}
          </div>
        </div>
      </header>

      {/*
        main 用 flex-col，是为了让页面内部的 min-h-[calc(100dvh-…)] 有一个
        明确的参照：外层不给 flex 上下文，内层的 flex-1 就撑不满，
        输入区会浮在半空而不是贴在内容底部。
      */}
      <main
        className={
          'page-bg mx-auto flex w-full flex-1 flex-col py-5 pl-[max(1rem,env(safe-area-inset-left,0px))] pr-[max(1rem,env(safe-area-inset-right,0px))] ' +
          (wide ? 'max-w-6xl' : 'max-w-2xl')
        }
      >
        <ChannelTabBar />
        <Suspense
          fallback={<div className="py-20 text-center text-sm text-gray-400">载入中…</div>}
        >
          <div key={pathname} className="flex flex-1 flex-col animate-route-enter">
            <Outlet />
          </div>
        </Suspense>
      </main>

      {/*
        页脚只在「内容页」常驻。
        首页不显示：首页底部有一条悬浮的「问一句」，页脚会和它叠在一起；
        问诊页也不显示：手机上对话应该满屏。
      */}
      {pathname !== '/' && pathname !== '/chat' ? (
        <footer className="border-t border-gray-100 px-4 py-4 text-center text-xs leading-relaxed text-gray-400">
          本系统只做信息整理、风险提示与就诊准备，不提供诊断、用药或停药建议。
          <br />
          如有急症请立即拨打 120。
        </footer>
      ) : null}

      {judge ? <DemoGuide open={guideOpen} onClose={() => setGuideOpen(false)} /> : null}

      <PatientTabBar />
    </div>
  );
}
