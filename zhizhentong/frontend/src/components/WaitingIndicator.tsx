/* ------------------------------------------------------------------
 * 等待提示 —— Apple Intelligence 风格流光思考指示器
 *
 * ============ 为什么需要它 ============
 *
 * 实测单次 LLM 往返 5–8.5 秒，而一轮对话要串行跑
 * Supervisor → Triage → Reviewer 三个 Agent，正常情况就要 15–25 秒，
 * 模型慢的时候 40 秒以上。
 *
 * 视觉上采用克制的 Apple Intelligence 语汇：
 *   · 1.5px 柔和流光虹彩边框（.apple-intelligence-rim）
 *   · 高饱和毛玻璃底面（.apple-glass）
 *   · 16px 迷你流体呼吸光球（.apple-orb）
 *   · 连续液态进度轨 + 三阶段节点（1. 意图规划 → 2. 分诊 / 检索 → 3. 安全自审）
 * 严格根据真实收到的 SSE 事件推进节点，不编造虚假百分比。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import type { StreamEvent } from '../hooks/useEventStream';

/** 根据已经收到的事件，推断当前走到哪一步 */
function stageOf(events: readonly StreamEvent[]): string {
  for (const e of events) {
    if (e.type === 'token' || e.type === 'department_card' || e.type === 'clarify') {
      return '正在整理结果…';
    }
    if (e.type === 'review_trace') return '正在自检…';
    if (e.type === 'booking_preview_card' || e.type === 'timeline_card') {
      return '正在查号源…';
    }
  }
  if (events.some((e) => e.type === 'plan')) return '正在分析你的情况…';
  return '正在理解你的问题…';
}

/**
 * 推导三阶段流水线当前高亮索引（0: 意图规划, 1: 分诊 / 检索, 2: 安全自审）
 */
function activeStepOf(events: readonly StreamEvent[]): 0 | 1 | 2 {
  if (
    events.some(
      (e) =>
        e.type === 'review_trace' ||
        e.type === 'token' ||
        e.type === 'department_card' ||
        e.type === 'clarify',
    )
  ) {
    return 2;
  }
  if (
    events.some(
      (e) =>
        e.type === 'plan' ||
        e.type === 'tool_call' ||
        e.type === 'tool_result' ||
        e.type === 'booking_preview_card' ||
        e.type === 'timeline_card',
    )
  ) {
    return 1;
  }
  return 0;
}

const PIPELINE_STEPS = ['意图规划', '分诊 / 检索', '安全自审'] as const;
const LIQUID_WIDTH = ['33%', '66%', '100%'] as const;

const EXPLAIN_AFTER_SEC = 10;

function DrawnCheck() {
  return (
    <svg
      width="10"
      height="10"
      viewBox="0 0 16 16"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M3 8.5 6.5 12 13 4.5" className="check-draw-path animate-check-draw" />
    </svg>
  );
}

export function WaitingIndicator({ events }: { events: readonly StreamEvent[] }) {
  const [elapsed, setElapsed] = useState(0);

  useEffect(() => {
    const startedAt = Date.now();
    const timer = setInterval(() => {
      setElapsed(Math.floor((Date.now() - startedAt) / 1000));
    }, 1000);
    return () => clearInterval(timer);
  }, []);

  const stage = stageOf(events);
  const activeStep = activeStepOf(events);
  const progressWidth = LIQUID_WIDTH[activeStep];

  return (
    <div
      role="status"
      aria-live="polite"
      className="apple-intelligence-rim apple-glass animate-fade-up space-y-3 rounded-2xl px-4 py-3.5 shadow-apple"
    >
      {/* 顶行：Apple Intelligence 呼吸光球 + 当前阶段 + 等宽计时 */}
      <div className="relative z-10 flex items-center gap-2.5 text-xs">
        <span className="apple-orb h-4 w-4 shrink-0" aria-hidden="true" />
        <span className="font-medium text-gray-900">{stage}</span>
        {elapsed > 0 ? (
          <span className="ml-auto shrink-0 tabular-nums text-gray-400">（{elapsed} 秒）</span>
        ) : null}
      </div>

      {/* 连续液态渐变进度轨 */}
      <div
        className="relative z-10 h-1 w-full overflow-hidden rounded-full bg-gray-200/70"
        aria-hidden="true"
      >
        <div
          data-progress-step={activeStep}
          style={{ width: progressWidth }}
          className="h-full rounded-full bg-[linear-gradient(90deg,rgb(var(--brand-500))_0%,rgb(var(--appt-solid))_50%,rgb(var(--accent))_100%)] bg-[length:200%_100%] transition-[width] duration-700 ease-apple animate-pipeline-flow"
        />
      </div>

      {/* 三阶段多智能体节点 */}
      <ol className="relative z-10 flex items-center justify-between gap-2" aria-label="AI 协同处理阶段">
        {PIPELINE_STEPS.map((label, idx) => {
          const done = idx < activeStep;
          const active = idx === activeStep;
          return (
            <li key={label} className="flex min-w-0 items-center gap-1.5">
              <div
                aria-current={active ? 'step' : undefined}
                data-state={done ? 'done' : active ? 'active' : 'pending'}
                className="flex shrink-0 items-center gap-1.5"
              >
                <span className="relative flex h-4 w-4 shrink-0 items-center justify-center">
                  {active ? (
                    <span
                      aria-hidden="true"
                      className="absolute inset-0 animate-ping rounded-full bg-brand-400/40 motion-reduce:hidden"
                    />
                  ) : null}
                  <span
                    className={
                      'relative flex h-4 w-4 items-center justify-center rounded-full text-[10px] font-bold transition-colors duration-300 ' +
                      (done
                        ? 'bg-brand-600 text-white'
                        : active
                          ? 'border-2 border-brand-500 bg-surface text-brand-700'
                          : 'border border-gray-300 bg-surface/70 text-gray-400')
                    }
                  >
                    {done ? <DrawnCheck /> : idx + 1}
                  </span>
                </span>
                <span
                  className={
                    'whitespace-nowrap text-2xs transition-colors duration-300 ' +
                    (done
                      ? 'font-medium text-brand-700'
                      : active
                        ? 'font-semibold text-gray-900'
                        : 'text-gray-400')
                  }
                >
                  {label}
                </span>
              </div>
            </li>
          );
        })}
      </ol>

      {elapsed >= EXPLAIN_AFTER_SEC ? (
        <p className="relative z-10 text-xs leading-relaxed text-gray-500">
          这次比平时慢一些，模型还在处理。不用刷新，回答好了会直接出现。
        </p>
      ) : null}
    </div>
  );
}
