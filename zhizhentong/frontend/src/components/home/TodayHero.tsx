/* ------------------------------------------------------------------
 * 首页英雄区
 *
 * ============ 它承担的是"第一句话" ============
 *
 * 打开 App 的第一屏要回答两个问题：这是干什么的、我今天该做什么。
 * 所以这一张卡里塞了三层，从上到下依次降低视觉权重：
 *   1. 身份行 —— 「Hi」+ 日期胶囊。斜体衬线是整页唯一一处非医疗笔触，
 *      它让人先放松下来，再看下面的信息；
 *   2. 一句自述 + 一句今天的具体情况；
 *   3. 六个快捷入口和底部那行进度 / 主行动。
 *
 * ============ "华丽"的边界 ============
 *
 * 华丽不等于满屏渐变。大面积渐变 + 白字是老人最难读的组合：
 * 渐变中段的明度不可控，字压在哪个色阶上全看运气。
 * 所以这里只做三件事：
 *   · 右上角一团很淡的青绿光晕（hero-glow，不铺满整卡）
 *   · 标题区保持纯底色，最高对比度留给最该读的那句话
 *   · 一个能看懂的核心数字（今天几档药、记了几档），而不是五个数字
 *
 * ============ 不编名字 ============
 *
 * PatientProfile 里没有姓名字段。写"张阿姨，下午好"就是假数据 ——
 * 演示时被问一句"这名字哪来的"就没法答。所以问候只有一个「Hi」，
 * 具体是谁由日期和这一页的内容自己说明。
 * ------------------------------------------------------------------ */

import { Link } from 'react-router-dom';
import { buttonClass } from '../ui/Button';
import { AmbientParticles } from '../ui/AmbientParticles';
import { ParticleBurst } from '../ui/ParticleBurst';
import { ArrowRightIcon } from '../ui/icons';
import { usePointerGlow } from '../../hooks/usePointerGlow';
import { QuickActions } from './QuickActions';

export interface TodayHeroProps {
  now: Date;
  /** 今天有几个服药时间点 */
  slotsTotal: number;
  /** 一共几种药 */
  medCount: number;
  /** 已记录服用 / 已跳过 */
  taken: number;
  skipped: number;
  /** 今日待办条数 */
  todayCount: number;
  /** 今天有没有任何安排 */
  hasAnything: boolean;
  /** 是否已经上传过记录（决定主行动文案） */
  hasRecords: boolean;
  /** 今天是否要去医院（决定主行动文案） */
  hasVisitToday: boolean;
  /** 有没有未来的预约 */
  hasUpcomingBooking: boolean;
  /** 全天服药记录完成时递增，触发进度环粒子庆祝 */
  celebrateKey?: number;
}

/** 月份 / 日拆开渲染：月小日大，一眼认出今天几号 */
function dateParts(now: Date): { month: string; day: string } {
  return { month: `${now.getMonth() + 1}月`, day: String(now.getDate()) };
}

export function TodayHero({
  now,
  slotsTotal,
  medCount,
  taken,
  skipped,
  todayCount,
  hasAnything,
  hasRecords,
  hasVisitToday,
  hasUpcomingBooking,
  celebrateKey = 0,
}: TodayHeroProps) {
  const recorded = taken + skipped;
  const { month, day } = dateParts(now);
  const glow = usePointerGlow<HTMLElement>();

  /*
   * 主行动只给一个。
   *
   * 优先级按"此刻最可能想要做的事"排：今天要就诊 → 怎么走；
   * 有未来的预约 → 看一眼预约；有药没记录 → 去问诊；
   * 什么都没有 → 上传病历（这是唯一的起步动作）。
   */
  const primary = hasVisitToday
    ? { to: '/visit', label: '今天怎么走' }
    : hasUpcomingBooking
      ? { to: '/visit', label: '看我的预约' }
      : hasAnything || hasRecords
        ? { to: '/chat', label: '问 AI 导诊' }
        : { to: '/records', label: '上传第一份病历' };

  /*
   * 副标题：有数据就说数据，没数据就说能做什么。
   * 两句话长度不同但语气一样 —— 都是在回答"今天"。
   */
  const facts = [
    slotsTotal > 0 ? `今天 ${slotsTotal} 个服药时间点、${medCount} 种药` : '',
    todayCount > 0 ? `${todayCount} 项待办要确认` : '',
  ].filter(Boolean);

  const subtitle =
    hasAnything || hasRecords
      ? `${facts.join('，') || '已整理你的跨院记录'}。`
      : '把散落在各家医院的病历收回到自己手里：该挂什么科、做过哪些检查、哪些可能重复、什么时候复查，先帮你理清。';

  return (
    <section
      ref={glow.ref}
      {...glow.handlers}
      className="apple-aurora apple-spotlight relative animate-fade-up overflow-hidden rounded-3xl border border-brand-200/60 bg-surface p-5 shadow-apple"
      aria-label="今天的概况"
    >
      <AmbientParticles variant="hero" />
      <div className="relative z-10">
        {/* 身份徽标：第一眼说明这是"患者端 + 跨院健康档案"，不是又一个挂号 App */}
        <div className="mb-3 flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="inline-flex items-center gap-1.5 rounded-full bg-brand-50 px-2 py-0.5 text-2xs font-semibold tracking-wide text-brand-700 ring-1 ring-brand-200">
            <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-brand-500" />
            智诊通 · 患者端
          </span>
          <span className="text-2xs font-medium tracking-wide text-accent">
            跨院健康档案 AI 助手
          </span>
        </div>

        {/* 身份行：Hi + 日期胶囊。日期在右，和"今天"这个主题呼应 */}
        <div className="flex items-start gap-3">
          <span className="font-serif text-3xl font-bold italic leading-none tracking-tight text-brand-700">
            Hi
          </span>
          <div
            className="ml-auto shrink-0 rounded-xl bg-gradient-to-br from-brand-50 to-brand-100 px-2.5 pb-1 pt-0.5 text-center"
            aria-label={`${month}${day}日`}
          >
            <span className="block text-2xs font-semibold text-brand-700">{month}</span>
            <span className="block text-base font-bold leading-tight tabular-nums text-gray-900">
              {day}
            </span>
          </div>
        </div>

        <h1 className="mt-2.5 text-2xl font-bold leading-snug tracking-tight text-gray-900">
          把散落在各家医院的病历，收回到你自己手里。
        </h1>

        <p className="mt-1.5 text-sm font-medium leading-relaxed text-gray-700">{subtitle}</p>

        <QuickActions />

        {/* 卡底：核心数字 + 主行动。两者都在拇指热区。
            窄屏/特大档一行放不下时主行动换到下一行，不挤断文案 */}
        <div className="mt-4 flex flex-wrap items-center gap-3 border-t border-gray-200/80 pt-3.5">
          {slotsTotal > 0 ? (
            <ProgressRing taken={recorded} total={slotsTotal} celebrateKey={celebrateKey} />
          ) : null}

          <p className="min-w-[10rem] flex-1 text-xs leading-relaxed text-gray-600">
            {slotsTotal === 0 ? (
              '还没有从病历里读到用药安排'
            ) : recorded === 0 ? (
              <>
                <b className="font-semibold text-gray-900">今天有 {slotsTotal} 个服药时间点</b>
                <br />
                还没有记录
              </>
            ) : recorded >= slotsTotal ? (
              <>
                <b className="font-semibold text-gray-900">今天的药都记完了</b>
                <br />
                共 {slotsTotal} 档
              </>
            ) : (
              <>
                <b className="font-semibold text-gray-900">还有 {slotsTotal - recorded} 档没记录</b>
                <br />
                今天共 {slotsTotal} 档
              </>
            )}
          </p>

          <Link
            to={primary.to}
            className={buttonClass({
              size: 'md',
              className: 'group shrink-0 rounded-full shadow-apple transition-transform duration-200 ease-spring hover:-translate-y-0.5 active:scale-[0.97]',
            })}
          >
            {primary.label}
            <ArrowRightIcon
              size={14}
              className="transition-transform duration-150 group-hover:translate-x-0.5"
            />
          </Link>
        </div>
      </div>
    </section>
  );
}

/**
 * Apple Watch Activity Ring 风格服药进度环。
 *
 * 中心写「1/4」而不是「25%」：老人家对"四档里记了一档"的理解
 * 比百分比具体，而且分数不依赖换算；满档时触发手绘 SVG 对勾与光环波纹。
 */
function ProgressRing({
  taken,
  total,
  celebrateKey = 0,
}: {
  taken: number;
  total: number;
  celebrateKey?: number;
}) {
  const r = 19;
  const c = 2 * Math.PI * r;
  const ratio = total > 0 ? Math.min(taken / total, 1) : 0;
  const complete = total > 0 && taken >= total;
  const gradId = 'zhidao-activity-ring-grad';

  return (
    <div
      className={
        'relative h-[48px] w-[48px] shrink-0 rounded-full transition-shadow duration-700 ease-apple ' +
        (complete
          ? 'ring-4 ring-done-line/90 shadow-[0_0_16px_rgb(var(--done-solid)/0.28)]'
          : '')
      }
      role="img"
      aria-label={`今天 ${total} 档药，已记录 ${taken} 档`}
    >
      <ParticleBurst burstKey={celebrateKey} intensity="celebrate" />
      <svg
        viewBox="0 0 46 46"
        className="h-[48px] w-[48px] -rotate-90 drop-shadow-[0_0_5px_rgb(var(--brand-500)/0.28)]"
        aria-hidden="true"
      >
        <defs>
          <linearGradient id={gradId} x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor={complete ? 'rgb(var(--done-solid))' : 'rgb(var(--brand-400))'} />
            <stop offset="100%" stopColor={complete ? 'rgb(var(--brand-500))' : 'rgb(var(--brand-600))'} />
          </linearGradient>
        </defs>
        <circle cx="23" cy="23" r={r} fill="none" strokeWidth="5" className="stroke-gray-100" />
        <circle
          cx="23"
          cy="23"
          r={r}
          fill="none"
          stroke={`url(#${gradId})`}
          strokeWidth="5"
          strokeLinecap="round"
          strokeDasharray={c}
          strokeDashoffset={c * (1 - ratio)}
          className="transition-[stroke-dashoffset] duration-700 ease-apple"
        />
      </svg>
      <span
        className={
          'absolute inset-0 flex items-center justify-center text-xs font-bold tabular-nums ' +
          (complete ? 'text-done' : 'text-brand-700')
        }
      >
        {complete ? (
          <svg
            width="17"
            height="17"
            viewBox="0 0 16 16"
            fill="none"
            stroke="currentColor"
            strokeWidth="2.4"
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <path d="M3 8.5 6.5 12 13 4.5" className="check-draw-path animate-check-draw" />
          </svg>
        ) : (
          `${taken}/${total}`
        )}
      </span>
    </div>
  );
}

export default TodayHero;
