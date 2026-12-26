/* ------------------------------------------------------------------
 * EventRenderer —— 生成式 UI 的客户端一侧（docs/10 D7）
 *
 * AI 编排迁到 Spring Boot 之后只有一条渲染路径：按 type 用本地组件渲染
 * （AgentCards.tsx）。Java 侧没有 React 运行时，不产出 html。
 *
 * 旧 BFF 的"服务端 renderToString 出 html"那条路已经删掉：
 * 事件里的 html 恒为 null，留着一个不会走到的 dangerouslySetInnerHTML
 * 分支只是多一处零收益的攻击面。
 * ------------------------------------------------------------------ */

import type { StreamEvent } from '../hooks/useEventStream';
import { useTts } from '../hooks/useTts';
import { Link } from 'react-router-dom';
import type { BookingAlternative, BookingPreview } from '@shared/types/contract';
import { WaitingIndicator } from './WaitingIndicator';
import { CaveatCard, DepartmentCard, EmergencyCard, TimelineCard } from './AgentCards';
import { ChevronRightIcon } from './ui/icons';

/** 未渲染的上下文事件：折叠成一行浅色说明，不干扰主内容 */
function MetaLine({ label }: { label: string }) {
  return (
    <div className="flex items-center gap-2 text-xs text-gray-400">
      <span className="h-px w-4 bg-gray-200" />
      {label}
    </div>
  );
}

/**
 * 0~1 的分数 → 百分比。
 * 缺失时给 "—" 而不是 0：0 分会被读成"很不安全"，语义完全不同。
 */
function pct(v?: number) {
  return typeof v === 'number' ? `${Math.round(v * 100)}%` : '—';
}

/**
 * 语音播报行 —— 「念给你听」的落点。
 *
 * <p>为什么不做成自动播放：浏览器的自动播放策略要求**有用户手势**，
 * 没有手势调用 `speechSynthesis.speak()` 会静默失败（控制台也不会报错）。
 * 硬要自动播的结果是"演示时有时能响有时不响"，比不做还糟。
 * 所以这里给一个明确的按钮，点一下才念。
 *
 * <p>紧急指引（红线事件的 speech）是最需要被听见的场景 ——
 * 用户这时候可能没在看屏幕。它落在 EmergencyCard 下方，
 * 形状与普通播报一致，不给特殊样式（红色已经用在警示卡上，
 * 再红一遍会稀释）。
 */
function SpeechRow({ text }: { text: string }) {
  const tts = useTts();
  if (!tts.supported || !text) return null;

  const speaking = tts.status === 'speaking';

  return (
    <div className="flex items-center gap-2 text-xs text-gray-400">
      <span className="h-px w-4 bg-gray-200" />
      <button
        type="button"
        onClick={() => tts.toggle(text)}
        aria-label={speaking ? '停止朗读' : '朗读这段内容'}
        className={
          'inline-flex items-center gap-1 rounded px-1.5 py-0.5 transition-colors ' +
          (speaking ? 'bg-brand-50 text-brand-700' : 'hover:bg-gray-100 hover:text-gray-600')
        }
      >
        <SpeakerIcon speaking={speaking} />
        {speaking ? '停止朗读' : '朗读'}
      </button>
      {!tts.hasZhVoice ? (
        <span className="text-gray-300" title="系统里没有中文语音包，音色可能带口音">
          （未检测到中文音色）
        </span>
      ) : null}
    </div>
  );
}

/**
 * 预约预览卡 —— 三段式里「在院内」的入口。
 *
 * <p><b>为什么这一张必须是客户端组件</b>：它要带参数跳转到挂号页。
 * 服务端 renderToString 出来的 HTML 没有事件绑定，点了没反应。
 *
 * <p><b>为什么这里只做「去挂号」而不再直接下单</b>：
 * 对话里只有一个"AI 给的第一个时段"，没有选择权 —— 想换时间、想看看
 * 这周哪天有号，都做不到；而且一点就占号，误点无法回滚。
 * 现在这一步只负责**把人带到挂号页**，真正的下单留到挂号页那次显式确认。
 * 少一次"我点错了就占掉一个号"的机会。
 */
export function BookingPreviewCard({ preorder }: { preorder: BookingPreview }) {
  /*
   * 带上院区、科室、日期、时段四个参数过去：
   * 到挂号页就能直接看到这一天这个时段的余量，用户在那一页改日期、换时段。
   *
   * departments 是**推荐科室候选**（首选在前）：挂号页把它渲染成可切换的
   * 科室列表 —— 用户能在这几个科之间换（分诊本来就给了几个方向，
   * 谁都不是唯一答案），但换不到推荐之外的科。要换到别的科，
   * 回问诊重新描述症状，那样分诊会重新给一组推荐。
   */
  const params = new URLSearchParams({
    hospital: preorder.hospitalCode,
    department: preorder.department,
    date: preorder.slot.slice(0, 10),
    slot: preorder.slot,
  });
  if (preorder.departmentOptions && preorder.departmentOptions.length > 0) {
    params.set('departments', preorder.departmentOptions.join(','));
  }
  const to = `/booking?${params.toString()}`;

  return (
    <div className="animate-fade-up rounded-xl border border-brand-200 bg-surface">
      <div className="border-b border-brand-100 bg-brand-50/60 px-4 py-2.5">
        <span className="text-xs font-medium text-brand-700">可预约号源</span>
      </div>

      <div className="px-4 py-3">
        <div className="text-base font-medium text-gray-900">
          {preorder.hospital} · {preorder.department}
        </div>

        <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-1.5 text-sm">
          <div className="flex gap-1.5">
            <dt className="text-gray-400">时间</dt>
            <dd className="text-gray-800">
              {preorder.slot.slice(5, 10)} {preorder.slot.slice(11, 16)}
            </dd>
          </div>
          <div className="flex gap-1.5">
            <dt className="text-gray-400">医生</dt>
            <dd className="text-gray-800">{preorder.doctor ?? '普通门诊'}</dd>
          </div>
        </dl>

        <div className="mt-3 flex flex-wrap items-center gap-2">
          <Link
            to={to}
            className="inline-flex h-9 items-center rounded-lg bg-action px-4 text-sm font-medium text-white transition-colors hover:bg-action-hover"
          >
            去挂号
          </Link>
          <span className="text-xs leading-relaxed text-gray-400">
            到挂号页挑时段再确认，这里不会直接占号
          </span>
        </div>
      </div>
    </div>
  );
}

function BookingAlternativesCard({
  reason,
  options,
}: {
  reason: string;
  options: BookingAlternative[];
}) {
  return (
    <div className="animate-fade-up rounded-xl border border-amber-200 bg-surface">
      <div className="border-b border-amber-100 bg-amber-50/60 px-4 py-2.5">
        <span className="text-xs font-medium text-amber-800">AI 备选方案</span>
      </div>
      <div className="px-4 py-3">
        <p className="text-xs leading-relaxed text-gray-600">{reason}</p>
        <ul className="mt-2 space-y-2">
          {options.map((o) => {
            const params = new URLSearchParams({
              hospital: o.hospitalCode,
              department: o.department,
              date: o.slot.slice(0, 10),
              slot: o.slot,
            });
            return (
              <li
                key={`${o.hospitalCode}-${o.department}-${o.slot}`}
                className="rounded-lg border border-gray-200 bg-surface px-3 py-2"
              >
                <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1">
                  <span className="text-sm font-medium text-gray-900">{o.department}</span>
                  <span className="text-xs text-gray-500">{o.hospital}</span>
                </div>
                <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-gray-700">
                  <span className="tabular-nums">
                    {o.slot.slice(5, 10)} {o.slot.slice(11, 16)}
                  </span>
                  <span>{o.doctor ?? '普通门诊'}</span>
                  <span className="text-2xs text-gray-400">{o.reason}</span>
                  <Link
                    to={`/booking?${params.toString()}`}
                    className="ml-auto rounded-lg border border-brand-300 bg-brand-50 px-2.5 py-1 text-xs text-brand-700"
                  >
                    去挂号页确认
                  </Link>
                </div>
              </li>
            );
          })}
        </ul>
        <p className="mt-2 text-2xs leading-relaxed text-gray-400">
          只是备选建议，不会自动替你占号或下单；请在挂号页确认后再提交。
        </p>
      </div>
    </div>
  );
}

const DECISION_LABEL: Record<string, string> = {
  triage: '分诊',
  retrieve: '循证检索',
  schedule: '号源排程',
  multi: '协同调度',
  done: '常规回应',
};

function formatPlanLabel(decision: string, reason?: string): string {
  const label = DECISION_LABEL[decision] ?? decision;
  const trimmed = reason?.trim();
  return trimmed ? `调度（${label}）：${trimmed}` : `调度：${label}`;
}

function summarizeArgs(args: Record<string, unknown>): string {
  const json = JSON.stringify(args);
  return json.length > 80 ? `${json.slice(0, 80)}…` : json;
}

function ProcessTrace({ steps }: { steps: StreamEvent[] }) {
  if (steps.length === 0) return null;
  return (
    <details className="group">
      <summary className="inline-flex cursor-pointer select-none list-none items-center gap-1 rounded py-0.5 pr-1 text-xs leading-relaxed text-gray-500 transition-colors hover:text-brand-700 [&::-webkit-details-marker]:hidden">
        <ChevronRightIcon size={11} className="shrink-0 text-gray-400 transition-transform duration-150 group-open:rotate-90" />
        AI 处理过程 · {steps.length} 步
      </summary>
      <ol className="mt-1.5 space-y-1">
        {steps.map((e, i) => {
          let label: string;
          let extra: string | null = null;
          let safety = false;
          switch (e.type) {
            case 'plan':
              label = formatPlanLabel(e.decision, e.reason);
              break;
            case 'tool_call':
              label = `调用工具 ${e.name}`;
              extra = summarizeArgs(e.args);
              break;
            case 'tool_result': {
              const sources = e.name === 'hybrid_search'
                ? ((e.result as { sources?: Array<{ title?: unknown }> } | null)?.sources ?? [])
                : [];
              const titles = sources.map((s) => (typeof s?.title === 'string' ? s.title : '')).filter(Boolean);
              if (e.name === 'hybrid_search' && e.ok) {
                label = `检索到 ${sources.length} 条循证依据`;
                extra = titles.length > 0 ? `：${titles.join('、')}` : null;
              } else {
                label = `${e.name} · ${e.ok ? '成功' : '失败'}`;
                safety = !e.ok;
              }
              break;
            }
            case 'retry':
              label = `自检未通过 · 第 ${e.round} 次重试`;
              safety = true;
              break;
            default:
              return null;
          }
          return (
            <li key={`${e.type}-${i}`} className="flex items-start gap-2 text-xs leading-relaxed text-gray-500">
              <span aria-hidden="true" className={`mt-2 h-1 w-1 shrink-0 rounded-full ${safety ? 'bg-alert-solid' : 'bg-gray-300'}`} />
              <span className={safety ? 'font-medium text-alert' : undefined}>
                {label}
                {extra ? <span className="ml-1 break-all text-gray-400">{extra}</span> : null}
              </span>
            </li>
          );
        })}
      </ol>
    </details>
  );
}

function SpeakerIcon({ speaking }: { speaking: boolean }) {
  return (
    <svg
      width="12"
      height="12"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M11 5 6 9H2v6h4l5 4V5z" />
      {speaking ? (
        <>
          <line x1="18" y1="9" x2="23" y2="15" />
          <line x1="23" y1="9" x2="18" y2="15" />
        </>
      ) : (
        <>
          <path d="M15.5 9.5a5 5 0 0 1 0 5" />
          <path d="M18.5 7a9 9 0 0 1 0 10" />
        </>
      )}
    </svg>
  );
}

export function EventRenderer({
  event,
  onQuickReply,
  quickReplyDisabled,
}: {
  event: StreamEvent;
  onQuickReply?: (text: string) => void;
  quickReplyDisabled?: boolean;
}) {
  switch (event.type) {
    /*
     * 卡片：全部由本地组件渲染。
     *
     * 迁移初期这里还留着"有 html 就用 ServerCard"的分支，而 Java 侧不产生 html，
     * 结果是卡片全部静默消失 —— 用户只看到一句「建议优先挂「神经内科」」，
     * 红色急症卡也没了。现在只有一条路，不会再出现"看着有代码、实际不渲染"。
     */
    case 'department_card':
      return <DepartmentCard departments={event.departments} />;
    case 'emergency':
      return <EmergencyCard redFlag={event.redFlag} />;
    case 'caveat':
      return <CaveatCard text={event.text} />;

    case 'timeline_card':
      return <TimelineCard tasks={event.tasks} />;

    /*
     * 质检轨迹：四维打分折叠成一行。
     * 不放大成卡片是有意的 —— 用户关心的是"该挂哪个科"，
     * 安全分是给答辩演示和排查用的，占一块版面反而干扰阅读。
     */
    case 'review_trace':
      return event.scores ? (
        <MetaLine
          label={`质检：安全 ${pct(event.scores.safety)} / 准确 ${pct(event.scores.accuracy)}`}
        />
      ) : null;

    /* 追问：文字 + 可点击快捷选项 */
    case 'clarify':
      return (
        <div className="animate-fade-up rounded-xl border border-brand-200 bg-brand-50 p-4">
          <div className="mb-1 text-xs font-medium text-brand-700">需要补充</div>
          <p className="whitespace-pre-line text-sm text-gray-800">{event.question}</p>
          {event.options && event.options.length > 0 ? (
            <div className="mt-2 flex flex-wrap gap-1.5">
              {event.options.map((opt) => (
                <button
                  key={opt}
                  type="button"
                  disabled={quickReplyDisabled}
                  onClick={() => {
                    if (!quickReplyDisabled) onQuickReply?.(opt);
                  }}
                  className="rounded-full border border-brand-300 bg-surface px-2.5 py-1 text-xs text-brand-700 transition-colors hover:bg-brand-100 disabled:cursor-not-allowed disabled:opacity-50"
                >
                  {opt}
                </button>
              ))}
            </div>
          ) : null}
        </div>
      );

    /* 语音播报：可点开听。事件本身只带 text，念什么由这里决定 */
    case 'speech':
      return <SpeechRow text={event.text} />;

    /*
     * 预约预览卡：**客户端渲染，不走服务端 HTML**。
     *
     * 与其他卡片不同，这张卡有交互（确认挂号会调后端下单）。
     * 服务端 renderToString 出来的 HTML 没有事件绑定，
     * 所以它必须走 props 路径。
     */
    case 'booking_preview_card':
      return <BookingPreviewCard preorder={event.preorder} />;
    case 'booking_alternatives':
      return <BookingAlternativesCard reason={event.reason} options={event.options} />;

    /* 过程事件折叠到 TurnView 的 ProcessTrace 中 */
    case 'plan':
    case 'retry':
    case 'tool_call':
    case 'tool_result':
    case 'token':
    case 'done':
      return null;
    default:
      return null;
  }
}

/** 一轮对话的整体渲染 */
export function TurnView({
  userText,
  events,
  text,
  status,
  onQuickReply,
  quickReplyDisabled,
}: {
  userText: string;
  events: StreamEvent[];
  text: string;
  status: 'streaming' | 'done' | 'error';
  onQuickReply?: (text: string) => void;
  quickReplyDisabled?: boolean;
}) {
  const processSteps = events.filter(
    (e) => e.type === 'plan' || e.type === 'tool_call' || e.type === 'tool_result' || e.type === 'retry',
  );
  return (
    <div className="space-y-3">
      {/* 用户气泡：右对齐 */}
      <div className="flex justify-end">
        <div className="max-w-[85%] rounded-2xl rounded-br-md bg-action px-4 py-2.5 text-sm leading-relaxed text-white">
          {userText}
        </div>
      </div>

      {/* AI 区：左对齐，事件按顺序堆叠 */}
      <div className="space-y-2.5">
        {text ? (
          <p className="whitespace-pre-line text-sm leading-relaxed text-gray-800">
            {text}
            {status === 'streaming' ? <span className="caret" /> : null}
          </p>
        ) : null}

        {events.map((e, i) => (
          <EventRenderer
            key={`${e.type}-${i}`}
            event={e}
            onQuickReply={onQuickReply}
            quickReplyDisabled={quickReplyDisabled}
          />
        ))}

        <ProcessTrace steps={processSteps} />

        {status === 'streaming' && !text ? (
          <WaitingIndicator events={events} />
        ) : null}
      </div>
    </div>
  );
}
