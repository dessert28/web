/* ------------------------------------------------------------------
 * 排队估算卡 —— 「我还要等多久」
 *
 * ============ 它解决什么 ============
 *
 * 患者在院外的第二个焦虑点：到得太早白等，到得太晚过号。
 * 这个卡回答两个问题：
 *   "前面还有几个人"（有依据，不是猜）
 *   "现在要不要出发"（可执行的建议）
 *
 * ============ 必须诚实的三件事 ============
 *
 * 1. **这不是院方实时叫号**。真实叫号数据在院方系统里，
 *    我们只有预约人数，所以只能估算。
 *    disclaimer 必须显示 —— 让患者照着估算决定出发时间是会误事的。
 *
 * 2. **算不准时要明说**。就诊不在今天、预约时间已过，
 *    这两种情况 confidence = LOW，界面直接显示"无法估算"，
 *    而不是给一个看起来精确的假数字。
 *
 * 3. **给出数字的来由**。显示"该科室平均每人 60 分钟"，
 *    否则患者看到"还要等 120 分钟"会觉得莫名其妙。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useState } from 'react';
import { getQueueEstimate, type QueueInfo } from '../lib/api';

export interface QueueEstimateCardProps {
  orderId: number;
}

/** 可信度 → 视觉。LOW 用琥珀色提醒，其余用中性色，避免到处是警示 */
const CONFIDENCE_META: Record<string, { label: string; tone: string }> = {
  HIGH: { label: '估算较可靠', tone: 'text-gray-500' },
  MEDIUM: { label: '估算参考值', tone: 'text-gray-500' },
  LOW: { label: '无法估算', tone: 'text-amber-700' },
};

export function QueueEstimateCard({ orderId }: QueueEstimateCardProps) {
  const [info, setInfo] = useState<QueueInfo | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const r = await getQueueEstimate(orderId);
    if (r.ok) {
      setInfo(r.data);
      setError(null);
    } else {
      setError(
        r.failure.kind === 'unreachable'
          ? '排队服务未启动'
          : r.failure.kind === 'unauthorized'
            ? '登录已失效'
            : r.failure.message,
      );
    }
    setLoading(false);
  }, [orderId]);

  useEffect(() => {
    void load();
    /*
     * 院方实时队列 15 秒刷新一次；本地估算 3 分钟一次即可。
     * 页面隐藏时由浏览器节流/切回可见时重新拉一次。
     */
    const interval = info?.estimate.source === 'HIS' ? 15_000 : 180_000;
    const timer = setInterval(() => void load(), interval);
    return () => clearInterval(timer);
  }, [load, info?.estimate.source]);

  useEffect(() => {
    const onVisible = () => {
      if (document.visibilityState === 'visible') void load();
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => document.removeEventListener('visibilitychange', onVisible);
  }, [load]);

  if (loading) {
    return <div className="h-20 animate-pulse rounded-xl bg-gray-100" />;
  }

  if (error || !info) {
    return (
      <div className="rounded-xl border border-gray-200 bg-surface p-3 text-xs text-gray-400">
        {error ?? '暂时查不到排队情况'}
      </div>
    );
  }

  const e = info.estimate;
  const meta = CONFIDENCE_META[e.confidence] ?? CONFIDENCE_META.MEDIUM!;
  const unreliable = e.confidence === 'LOW' || !e.reasonable;
  const isHis = e.source === 'HIS';
  const isCalled = e.state === 'CALLED';
  const isMissed = e.state === 'MISSED';

  return (
    <section
      aria-label="排队情况"
      className="overflow-hidden rounded-2xl border border-gray-200/80 bg-surface shadow-apple"
    >
      <div className="flex flex-wrap items-center gap-2 border-b border-gray-100 px-3.5 py-2.5">
        <h2 className="text-xs font-medium text-gray-700">排队情况</h2>
        {isHis && !e.stale ? (
          <span className="inline-flex items-center gap-1.5 text-xs font-medium text-done">
            <span className="relative flex h-2 w-2" aria-hidden="true">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-green-500/60 motion-reduce:hidden" />
              <span className="relative inline-flex h-2 w-2 rounded-full bg-green-500" />
            </span>
            院方实时
          </span>
        ) : (
          <span className={`text-xs ${meta.tone}`}>
            · {isHis ? '院方实时' : meta.label}
          </span>
        )}
        {isHis && e.stale ? (
          <span className="rounded-full bg-amber-50 px-2 py-0.5 text-2xs text-amber-800">
            数据可能已过期
          </span>
        ) : null}
        {e.queueNo ? (
          <span className="ml-auto rounded-full bg-brand-50 px-2 py-0.5 text-2xs font-medium text-brand-700">
            排队号 {e.queueNo}
          </span>
        ) : null}
      </div>

      <div className="px-3.5 py-3">
        {isHis && (isCalled || isMissed) ? (
          <p
            className={
              'mb-2 flex animate-scale-in items-center gap-2 rounded-xl px-3 py-2 text-sm font-medium ' +
              (isCalled ? 'bg-done-soft text-done' : 'bg-amber-50 text-amber-800')
            }
          >
            {isCalled ? (
              <span className="relative flex h-2.5 w-2.5 shrink-0" aria-hidden="true">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-green-500/65 motion-reduce:hidden" />
                <span className="relative inline-flex h-2.5 w-2.5 rounded-full bg-done-solid" />
              </span>
            ) : null}
            {isCalled ? '已叫号，请立即前往诊室' : '已过号，请到分诊台咨询'}
          </p>
        ) : null}
        {isHis ? (
          <div className="mb-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-gray-600">
            {e.currentCalledNo ? <span>当前叫号：{e.currentCalledNo}</span> : null}
            {e.room ? <span>诊室：{e.room}</span> : null}
            {e.updatedAt ? (
              <span className="text-gray-400">更新：{e.updatedAt.slice(5, 16).replace('T', ' ')}</span>
            ) : null}
          </div>
        ) : null}
        {unreliable ? (
          /* 不可靠时不给大数字 —— 一个精确的假数字比不给数字更危险 */
          <p className="text-sm leading-relaxed text-amber-800">{e.reason}</p>
        ) : (
          <>
            <div className="flex items-baseline gap-5">
              <div>
                <span
                  key={`ahead-${e.aheadCount}`}
                  className="inline-block animate-fade-up text-2xl font-semibold tabular-nums text-gray-900"
                >
                  {e.aheadCount}
                </span>
                <span className="ml-1 text-xs text-gray-500">人在前面</span>
              </div>
              <div>
                <span
                  key={`wait-${e.waitMinutes}`}
                  className="inline-block animate-fade-up text-2xl font-semibold tabular-nums text-gray-900"
                >
                  {e.waitMinutes}
                </span>
                <span className="ml-1 text-xs text-gray-500">分钟</span>
              </div>
            </div>
            <p className="mt-1.5 text-xs leading-relaxed text-gray-500">
              {e.reason}
              <span className="text-gray-400">
                （该科室平均每人 {info.minutesPerPatient} 分钟）
              </span>
            </p>
          </>
        )}

        {/* 建议单独强调：这是患者真正要的行动 */}
        <p className="mt-2 rounded-xl bg-brand-50 px-3 py-2 text-xs leading-relaxed text-brand-800">
          {e.advice}
        </p>

        {/* 免责说明常驻，不可关闭 —— 见文件头第 1 点 */}
        <p className="mt-1.5 text-xs leading-relaxed text-gray-400">{e.disclaimer}</p>
      </div>
    </section>
  );
}

export default QueueEstimateCard;
