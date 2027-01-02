/* ------------------------------------------------------------------
 * 患者端频道二级导航栏
 *
 * 将原来挤在「我的」里的 10+ 页面按就诊心智收编到三大频道：
 *   · 导诊（AI 导诊 / 在线咨询）
 *   · 就医（预约挂号 / 医院医生 / 到院导航 / 预约评价 / 院内服务）
 *   · 档案（跨院病历 / 健康管家 / 就诊摘要 / 随访消息）
 *
 * 组件挂载在 AppShell 的 <Outlet /> 之外，同频道内切换路由时保持挂载，
 * 配合 ResizeObserver 与弹簧曲线实现丝滑的毛玻璃滑块过渡。
 * 「我的」下属子页则渲染一条轻量的「返回我的」链接。
 * ------------------------------------------------------------------ */

import { useCallback, useLayoutEffect, useRef, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ChevronLeftIcon } from './ui/icons';
import {
  getChannelForPath,
  isMineSubPath,
  matchesPathPrefix,
  type PatientChannelKey,
} from './patient-nav';

export default function ChannelTabBar() {
  const { pathname } = useLocation();
  const channel = getChannelForPath(pathname);
  const mineSub = !channel && isMineSubPath(pathname);

  const trackRef = useRef<HTMLDivElement>(null);
  const linkRefs = useRef<Partial<Record<string, HTMLAnchorElement | null>>>({});
  const prevChannelRef = useRef<PatientChannelKey | null>(null);

  const activeIdx = channel
    ? Math.max(
        0,
        channel.tabs.findIndex((t) => matchesPathPrefix(pathname, t.to)),
      )
    : -1;
  const activeTo = channel && activeIdx >= 0 ? channel.tabs[activeIdx]!.to : null;

  const [pill, setPill] = useState<{
    left: number;
    width: number;
    ready: boolean;
    animate: boolean;
  }>({
    left: 0,
    width: 0,
    ready: false,
    animate: false,
  });

  const measurePill = useCallback(
    (animate: boolean) => {
      const trackEl = trackRef.current;
      const targetEl = activeTo ? linkRefs.current[activeTo] : null;
      if (!trackEl || !targetEl || targetEl.offsetWidth === 0) {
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
    [activeTo],
  );

  useLayoutEffect(() => {
    const sameChannel = prevChannelRef.current === (channel?.key ?? null);
    prevChannelRef.current = channel?.key ?? null;
    measurePill(sameChannel);

    const trackEl = trackRef.current;
    if (!trackEl || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => measurePill(false));
    ro.observe(trackEl);
    return () => ro.disconnect();
  }, [channel?.key, measurePill]);

  if (channel) {
    return (
      <nav aria-label={channel.ariaLabel} className="mb-3 print:hidden">
        <div className="overflow-x-auto rounded-xl bg-gray-100/85 p-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
          <div ref={trackRef} className="relative flex min-w-max items-center sm:min-w-0">
            <span
              aria-hidden="true"
              data-channel-pill="true"
              data-active-idx={activeIdx}
              style={{
                width: `${pill.width}px`,
                transform: `translate3d(${pill.left}px, 0, 0)`,
              }}
              className={
                'pointer-events-none absolute bottom-0 left-0 top-0 rounded-lg bg-surface shadow-apple ' +
                (pill.ready ? 'opacity-100 ' : 'opacity-0 ') +
                (pill.animate ? 'transition-[transform,width] duration-300 ease-spring' : '')
              }
            />
            {channel.tabs.map(({ to, label, Icon }) => {
              const active = matchesPathPrefix(pathname, to);
              return (
                <Link
                  key={to}
                  to={to}
                  ref={(el) => {
                    linkRefs.current[to] = el;
                  }}
                  aria-current={active ? 'page' : undefined}
                  className={
                    'relative z-10 flex shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-1.5 text-xs transition-[color,background-color,transform] duration-200 ease-apple active:scale-[0.97] sm:flex-1 sm:px-2 sm:text-sm ' +
                    (active
                      ? pill.ready
                        ? 'font-semibold text-brand-700'
                        : 'bg-surface font-semibold text-brand-700 shadow-apple'
                      : 'text-gray-500 hover:text-gray-900')
                  }
                >
                  <Icon size={15} />
                  <span>{label}</span>
                </Link>
              );
            })}
          </div>
        </div>
      </nav>
    );
  }

  if (mineSub) {
    return (
      <div className="mb-3 print:hidden">
        <Link
          to="/mine"
          className="group -ml-1 inline-flex items-center gap-0.5 rounded-lg py-1 pr-2 text-xs font-medium text-gray-500 transition-colors hover:text-brand-700"
        >
          <ChevronLeftIcon
            size={15}
            className="transition-transform duration-150 ease-apple group-hover:-translate-x-0.5"
          />
          返回我的
        </Link>
      </div>
    );
  }

  return null;
}
