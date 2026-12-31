/* ------------------------------------------------------------------
 * 纯展示型 Agent 卡片 —— 客户端渲染版
 *
 * zhidao 竞赛版由 Node BFF 用 React renderToString 生成 HTML 随 SSE 下发；
 * web 版本的 AI 编排在 Spring Boot 里，没有 React 运行时，事件 html 恒为
 * 空。这里按 zhidao 的渲染组件（frontend/server/render/registry.tsx）逐项
 * 还原视觉，供 EventRenderer 在缺少 html 时本地渲染。
 * ------------------------------------------------------------------ */

import type { Department, RedFlag, ReviewerPayload, Source, TimelineTask } from '@shared/types/contract';

/* ============================ 科室推荐卡 ============================ */

export function DepartmentCard({ departments }: { departments: ReadonlyArray<Department> }) {
  if (departments.length === 0) {
    return (
      <div className="rounded-lg border border-gray-200 p-4 text-sm text-gray-500">
        暂时无法判断建议科室，请到门诊导诊台咨询。
      </div>
    );
  }

  return (
    <div className="animate-fade-up divide-y divide-gray-100 rounded-2xl border border-gray-200 bg-surface shadow-apple">
      {departments.map((d, i) => (
        <div key={d.name} className="flex items-start gap-3 p-4">
          <span
            className={
              'mt-0.5 flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-xs font-medium ' +
              (i === 0 ? 'bg-action text-white' : 'bg-gray-100 text-gray-600')
            }
          >
            {i + 1}
          </span>
          <div className="min-w-0 flex-1">
            <div className="flex items-center gap-2">
              <span className="font-medium text-gray-900">{d.name}</span>
              <span
                className={
                  'rounded px-1.5 py-0.5 text-xs ' +
                  (i === 0 ? 'bg-brand-50 text-brand-700' : 'bg-gray-100 text-gray-600')
                }
              >
                {i === 0 ? '首选' : '备选'}
              </span>
            </div>
            <p className="mt-1 text-sm text-gray-500">{d.reason}</p>
          </div>
        </div>
      ))}
    </div>
  );
}

/* ============================ 急诊警示卡 ============================ */

const RED_FLAG_LABEL: Record<RedFlag['type'], string> = {
  chest_pain: '胸痛 · 需立即处理',
  stroke: '疑似卒中 · 需立即处理',
  dyspnea: '呼吸困难 · 需立即处理',
  consciousness: '意识改变 · 需立即处理',
  hemorrhage: '大量出血 · 需立即处理',
  self_harm: '心理危机 · 需立即求助',
  anaphylaxis: '疑似严重过敏 · 需立即处理',
};

export function EmergencyCard({ redFlag }: { redFlag: RedFlag }) {
  const isSelfHarm = redFlag.type === 'self_harm';
  const primaryActionClass =
    'inline-flex h-11 min-w-[44px] items-center justify-center rounded-lg bg-red-600 px-4 text-sm font-semibold text-white transition-colors hover:bg-red-700';
  const secondaryActionClass =
    'inline-flex h-11 min-w-[44px] items-center justify-center rounded-lg border border-red-600 bg-surface px-4 text-sm font-semibold text-red-700 transition-colors hover:bg-red-100';

  return (
    <div className="animate-emergency-pulse animate-fade-up rounded-2xl border-2 border-red-500 bg-red-50 p-4 shadow-apple motion-reduce:animate-none">
      <div className="flex items-center gap-2">
        <span className="text-lg" aria-hidden="true">
          🚨
        </span>
        <span className="text-base font-semibold text-red-700">
          {RED_FLAG_LABEL[redFlag.type] ?? '需要立即处理'}
        </span>
      </div>
      <p className="mt-2 text-sm leading-relaxed text-red-900">{redFlag.guidance}</p>
      <div className="mt-3 flex flex-wrap gap-2">
        <a href="tel:120" className={primaryActionClass}>
          拨打 120
        </a>
        {isSelfHarm ? (
          <a href="tel:12356" className={secondaryActionClass}>
            拨打心理援助热线 12356
          </a>
        ) : null}
      </div>
    </div>
  );
}

/* ============================ 免责说明条 ============================ */

export function CaveatCard({ text }: { text: string }) {
  return (
    <div className="animate-fade-up rounded-lg border border-dashed border-gray-300 bg-gray-50 px-3 py-2 text-sm leading-relaxed text-gray-600">
      {text}
    </div>
  );
}

/* ============================ 就诊时间轴卡 ============================ */

export function TimelineCard({ tasks }: { tasks: ReadonlyArray<TimelineTask> }) {
  const phases = ['去之前', '在院内', '回家后'] as const;
  const sorted = [...tasks].sort((a, b) => a.order - b.order);

  return (
    <div className="animate-fade-up rounded-2xl border border-gray-200 bg-surface p-4 shadow-apple">
      <div className="mb-3 flex items-center gap-1">
        {phases.map((p, i) => (
          <div key={p} className="flex items-center gap-1">
            <span
              className={
                'rounded px-2 py-0.5 text-xs ' +
                (i === 0 ? 'bg-action text-white' : 'bg-gray-100 text-gray-500')
              }
            >
              {p}
            </span>
            {i < phases.length - 1 && <span className="text-gray-300">›</span>}
          </div>
        ))}
      </div>
      <ol className="space-y-2">
        {sorted.map((t) => (
          <li key={t.order} className="flex items-start gap-2 text-sm">
            <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-brand-50 text-xs font-medium text-brand-700">
              {t.order}
            </span>
            <div className="min-w-0">
              <span className="text-gray-800">{t.task}</span>
              {t.note && <span className="ml-1 text-xs text-gray-400">（{t.note}）</span>}
            </div>
          </li>
        ))}
      </ol>
    </div>
  );
}

/* ============================ 审查轨迹卡 ============================ */

export function ReviewTraceCard({
  scores,
  action,
}: {
  scores: ReviewerPayload['scores'];
  action: 'pass' | 'retry';
}) {
  const dims: Array<[string, number]> = [
    ['安全', scores.safety],
    ['准确', scores.accuracy],
    ['完整', scores.completeness],
    ['依据', scores.groundedness],
  ];

  return (
    <details className="group animate-fade-up rounded-lg border border-gray-200 bg-gray-50 p-3">
      <summary className="flex cursor-pointer select-none list-none items-center justify-between gap-2 rounded [&::-webkit-details-marker]:hidden">
        <span className="inline-flex items-center gap-1.5 text-xs font-medium text-gray-600">
          <span
            className="inline-block text-gray-400 transition-transform group-open:rotate-90"
            aria-hidden="true"
          >
            ▸
          </span>
          AI 自检（可展开）
        </span>
        <span
          className={
            'rounded px-1.5 py-0.5 text-xs ' +
            (action === 'pass' ? 'bg-done-soft text-done' : 'bg-alert-soft text-alert')
          }
        >
          {action === 'pass' ? '通过' : '重试'}
        </span>
      </summary>
      <div className="mt-2 grid grid-cols-4 gap-2">
        {dims.map(([name, v]) => (
          <div key={name}>
            <div className="text-xs text-gray-500">{name}</div>
            <div className="flex items-baseline gap-1">
              <span
                className={
                  'text-sm font-medium tabular-nums ' + (v >= 0.6 ? 'text-gray-800' : 'text-red-600')
                }
              >
                {v.toFixed(2)}
              </span>
            </div>
            <div className="mt-1 h-1 w-full overflow-hidden rounded bg-gray-200">
              <div
                className={'h-full ' + (v >= 0.6 ? 'bg-brand-700' : 'bg-red-500')}
                style={{ width: `${Math.round(v * 100)}%` }}
              />
            </div>
          </div>
        ))}
      </div>
    </details>
  );
}

/* ============================ 引用来源卡 ============================ */

export function SourcesCard({
  sources,
  lowEvidence,
}: {
  sources: Source[];
  lowEvidence?: boolean;
}) {
  if (sources.length === 0) return null;

  return (
    <div className="animate-fade-up rounded-xl border border-gray-200 bg-surface p-4">
      <div className="mb-2.5 flex items-center gap-2">
        <span className="text-xs font-medium text-gray-600">依据 {sources.length} 篇资料</span>
        {lowEvidence ? (
          <span className="rounded bg-amber-50 px-1.5 py-0.5 text-xs text-amber-700">资料较少</span>
        ) : null}
      </div>
      <ol className="space-y-2">
        {sources.map((s, i) => (
          <li key={s.docId} className="flex gap-2.5">
            <span className="mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded bg-gray-100 text-3xs font-medium text-gray-500">
              {i + 1}
            </span>
            <div className="min-w-0 flex-1">
              <div className="flex items-baseline gap-2">
                <span className="text-sm text-gray-800">{s.title}</span>
                <span className="ml-auto h-1 w-12 shrink-0 rounded bg-gray-100">
                  <span
                    className="block h-1 rounded bg-brand-500"
                    style={{ width: `${Math.round(s.score * 100)}%` }}
                  />
                </span>
              </div>
              <p className="mt-0.5 line-clamp-2 text-xs leading-relaxed text-gray-500">{s.snippet}</p>
            </div>
          </li>
        ))}
      </ol>
    </div>
  );
}
