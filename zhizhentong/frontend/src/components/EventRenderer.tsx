/* ------------------------------------------------------------------
 * EventRenderer —— 生成式 UI 的客户端一侧（docs/10 D7）
 *
 * 两条渲染路径：
 *   1. 服务端已渲染好的 html → 直接用（首帧快，无 hydration 成本）
 *   2. 无 html 或需要接管交互 → 按 type 用本地组件 + props 渲染
 *
 * 这里优先用 html：卡片是纯展示的，服务端已经算好了 DOM，
 * 客户端再做一遍是浪费。把 props 路径留给将来的交互卡。
 * ------------------------------------------------------------------ */

import type { StreamEvent } from '../hooks/useEventStream';
import { useTts } from '../hooks/useTts';
import { Link, useInRouterContext } from 'react-router-dom';
import type { BookingAlternative, BookingPreview, Source } from '@shared/types/contract';
import { WaitingIndicator } from './WaitingIndicator';
import { CaveatCard, DepartmentCard, EmergencyCard, ReviewTraceCard, SourcesCard, TimelineCard } from './AgentCards';
import { ChevronRightIcon } from './ui/icons';

/** 服务端渲染的卡片：直接注入 HTML */
function ServerCard({ html }: { html: string }) {
  return (
    <div
      className="animate-fade-up"
      // 内容由本仓库自己的 server/render/registry.tsx 产出，
      // 不含用户输入的原样拼接（所有文本都经过 React 转义），
      // 因此这里注入是安全的。
      dangerouslySetInnerHTML={{ __html: html }}
    />
  );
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
    <div className="animate-fade-up overflow-hidden rounded-2xl border border-brand-200 bg-surface shadow-apple">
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
    <div className="animate-fade-up overflow-hidden rounded-2xl border border-amber-200 bg-surface shadow-apple">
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

const DECISION_LABEL: Record<string, string> = {
  triage: '分诊',
  retrieve: '循证检索',
  schedule: '号源排程',
  multi: '协同调度',
  done: '常规回应',
};

function formatPlanLabel(decision: string, reason?: string): string {
  const label = DECISION_LABEL[decision] ?? decision;
  const trimmedReason = reason?.trim();
  return trimmedReason ? `调度（${label}）：${trimmedReason}` : `调度：${label}`;
}

/** args 摘要：JSON 截断到约 80 字，够看清「查了什么」就行，不倾倒完整参数 */
function summarizeArgs(args: Record<string, unknown>): string {
  const json = JSON.stringify(args);
  return json.length > 80 ? `${json.slice(0, 80)}…` : json;
}

/**
 * 「AI 处理过程」折叠块（docs/24 暂缓项 3 的落地）。
 *
 * <p>过程事件（plan/tool_call/tool_result/retry）原来以单行灰色 MetaLine
 * 散落在回答里，患者不该一边读结论一边读调度日志。现在结论留在外面、
 * 过程收进里面：默认收起，标题报步数，想核对的人点开逐步看。
 *
 * <p>两类内容仍外露、不进轨迹：review_trace 自检结果面板，以及
 * tool_result 带 html 时的 RAG 依据卡 —— 它们是「结论的证据」，
 * 不是过程日志；轨迹里只为后者列一行步骤。
 *
 * <p>retry（自检打回重做）与失败的工具调用是安全相关事件，
 * 用 alert 语义色高亮 —— 这是本块唯一的彩色，其余一律灰字。
 */
function ProcessTrace({ steps }: { steps: StreamEvent[] }) {
  if (steps.length === 0) return null;

  return (
    <details className="group">
      <summary
        className={
          'inline-flex cursor-pointer select-none list-none items-center gap-1 rounded ' +
          'py-0.5 pr-1 text-xs leading-relaxed text-gray-500 transition-colors ' +
          'hover:text-brand-700 [&::-webkit-details-marker]:hidden'
        }
      >
        <ChevronRightIcon
          size={11}
          className="shrink-0 text-gray-400 transition-transform duration-150 group-open:rotate-90"
        />
        AI 处理过程 · {steps.length} 步
      </summary>
      <ol className="mt-1.5 space-y-1 group-open:animate-slide-down">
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
              /*
               * 检索类工具把 RAG 来源放在 result.sources 里（retrieval.ts
               * 复用 tool_result 承载引用）。轨迹里直接报出检索到几条、
               * 标题是什么，患者点开过程就能核对结论依据了哪几条资料；
               * 完整摘要仍由外露的引用卡展示。
               */
              const sources =
                e.name === 'hybrid_search'
                  ? ((e.result as { sources?: Array<{ title?: unknown }> } | null)?.sources ?? [])
                  : [];
              const titles = sources
                .map((s) => (typeof s?.title === 'string' ? s.title : ''))
                .filter(Boolean);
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
            <li
              key={`${e.type}-${i}`}
              className="flex items-start gap-2 text-xs leading-relaxed text-gray-500"
            >
              <span
                aria-hidden="true"
                className={`mt-2 h-1 w-1 shrink-0 rounded-full ${safety ? 'bg-alert-solid' : 'bg-gray-300'}`}
              />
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
     * 卡片：有服务端渲染产物（zhidao BFF）则直接注入 html；
     * web 版本的 Java 编排不产出 html，按同一套视觉本地组件渲染。
     */
    case 'department_card':
      return event.html ? (
        <ServerCard html={event.html} />
      ) : (
        <DepartmentCard departments={event.departments} />
      );
    case 'emergency':
      return event.html ? (
        <ServerCard html={event.html} />
      ) : (
        <EmergencyCard redFlag={event.redFlag} />
      );
    case 'caveat':
      return event.html ? <ServerCard html={event.html} /> : <CaveatCard text={event.text} />;
    case 'timeline_card':
      return event.html ? (
        <ServerCard html={event.html} />
      ) : (
        <TimelineCard tasks={event.tasks} />
      );
    case 'review_trace':
      if (event.html) return <ServerCard html={event.html} />;
      return event.scores ? (
        <ReviewTraceCard
          scores={event.scores}
          action={event.action === 'retry' ? 'retry' : 'pass'}
        />
      ) : null;

    /* 追问：文字说明 + 可点击快捷选项 */
    case 'clarify':
      return (
        <div className="animate-fade-up rounded-2xl border border-brand-200 bg-brand-50 p-4 shadow-apple">
          <div className="mb-1 text-xs font-medium text-brand-700">需要补充</div>
          <p className="whitespace-pre-line text-sm text-gray-800">{event.question}</p>
          {event.options && event.options.length > 0 ? (
            <div className="mt-3 flex flex-wrap gap-2">
              {event.options.map((opt) => (
                <button
                  key={opt}
                  type="button"
                  disabled={quickReplyDisabled}
                  onClick={() => {
                    if (!quickReplyDisabled) onQuickReply?.(opt);
                  }}
                  className="rounded-full border border-brand-200 bg-surface px-3 py-1 text-xs font-medium text-brand-700 shadow-sm transition-[transform,background-color,border-color] duration-150 ease-spring hover:border-brand-400 hover:bg-brand-100 active:scale-95 disabled:cursor-not-allowed disabled:opacity-50"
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

    /* 过程事件不再单行散落：TurnView 把它们聚合成「AI 处理过程」折叠块。
       tool_result 带 html 时的 RAG 依据卡仍外露（它是证据，不是日志） */
    case 'plan':
    case 'retry':
    case 'tool_call':
      return null;
    case 'tool_result': {
      if (event.html) return <ServerCard html={event.html} />;
      const sources = (event.result as { sources?: Source[] } | null)?.sources;
      return sources && sources.length > 0 ? <SourcesCard sources={sources} /> : null;
    }
    case 'token':
    case 'done':
      return null;
    default:
      return null;
  }
}

export function FallbackBookingEntry({ departments }: { departments: string[] }) {
  const inRouter = useInRouterContext();
  const primary = departments[0];
  if (!primary) return null;

  const params = new URLSearchParams({
    department: primary,
    departments: departments.join(','),
  });
  const to = `/booking?${params.toString()}`;
  const btnClass =
    'inline-flex h-9 shrink-0 items-center rounded-lg bg-action px-4 text-sm font-medium text-white transition-colors hover:bg-action-hover';

  return (
    <div className="animate-fade-up flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-brand-200 bg-surface px-4 py-3 shadow-apple">
      <div className="text-sm text-gray-700">
        前往挂号页查看「<span className="font-medium text-gray-900">{primary}</span>」最新院区与可用时段
      </div>
      {inRouter ? (
        <Link to={to} className={btnClass}>
          去挂号
        </Link>
      ) : (
        <a href={to} className={btnClass}>
          去挂号
        </a>
      )}
    </div>
  );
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
  const hasBookingPreview = events.some((e) => e.type === 'booking_preview_card');
  const deptCard = events.find(
    (e): e is Extract<StreamEvent, { type: 'department_card' }> => e.type === 'department_card',
  );
  const fallbackDepartments = (deptCard?.departments ?? [])
    .map((d) => d.name.trim())
    .filter((name) => Boolean(name) && name !== '门诊导诊台');

  /* 过程事件聚合成折叠轨迹，放在回答与卡片之后：先结论，后过程 */
  const processSteps = events.filter(
    (e) =>
      e.type === 'plan' || e.type === 'tool_call' || e.type === 'tool_result' || e.type === 'retry',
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

        {status === 'done' && !hasBookingPreview && fallbackDepartments.length > 0 ? (
          <FallbackBookingEntry departments={fallbackDepartments} />
        ) : null}

        {status === 'streaming' ? <WaitingIndicator events={events} /> : null}
      </div>
    </div>
  );
}
