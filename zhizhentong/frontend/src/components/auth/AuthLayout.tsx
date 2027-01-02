/* ------------------------------------------------------------------
 * 登录 / 注册共用外壳
 *
 * ============ 为什么不做成 App 的子路由 ============
 * 登录、注册是"还没进入系统"的状态，顶栏那五个导航项和一个设置齿轮
 * 对此时的人没有意义，反而会分散注意力。所以这两个页面挂在根路由下、
 * 与 App 平级，不带主导航与页脚免责声明（品牌区下方保留一行即可）。
 *
 * ============ 表单项为什么要抽成 TextField ============
 * 登录和注册加起来有 6 个输入框，手写六遍"标签 + 输入框 + 错误文案"
 * 的骨架，六处都可能出现 focus 样式不一致。抽一层之后，视觉只在这里
 * 定义一次，页面里只剩业务字段。
 * ------------------------------------------------------------------ */

import type { FormEvent, ReactNode } from 'react';
import { Link } from 'react-router-dom';
import Logo from '../ui/Logo';
import { AmbientParticles } from '../ui/AmbientParticles';
import { CheckIcon, LockIcon, ChatIcon, SheetIcon } from '../ui/icons';
import { usePointerGlow } from '../../hooks/usePointerGlow';
import type { AgreementLink } from '../../lib/auth/agreements';
import { cn } from '../../lib/utils';
import DemoDataBanner from '../home/DemoDataBanner';

export interface AuthLayoutProps {
  /** 卡片标题，如「登录」「注册账号」 */
  title: string;
  /** 标题下方的一行说明 */
  subtitle?: string;
  /** 表单主体 */
  children: ReactNode;
  /** 卡片底部的跳转区，如"还没有账号？立即注册" */
  footer: ReactNode;
}

const JOURNEY = [
  { step: '01', title: '去之前', desc: '说清症状，判断该挂哪个科、要准备什么' },
  { step: '02', title: '在院内', desc: '签到、导航、检查顺序，少跑冤枉路' },
  { step: '03', title: '回家后', desc: '看懂报告、记住复查，跨院不漏项' },
] as const;

const TRUST = [
  { Icon: LockIcon, text: '文本病历原文留在本机' },
  { Icon: ChatIcon, text: '发送前先脱敏' },
  { Icon: SheetIcon, text: '只提示，不下诊断' },
] as const;

function BrandTimelineArt() {
  return (
    <svg
      viewBox="0 0 420 150"
      className="h-auto w-full max-w-md"
      role="img"
      aria-label="来自不同医院的病历汇成一条个人时间线"
    >
      <path d="M12 34 C 110 34, 150 78, 248 78" fill="none" stroke="rgb(var(--brand-500))" strokeWidth="3" strokeLinecap="round" opacity="0.28" />
      <path d="M12 78 C 110 78, 160 78, 248 78" fill="none" stroke="rgb(var(--appt))" strokeWidth="3" strokeLinecap="round" opacity="0.28" />
      <path d="M12 122 C 110 122, 150 78, 248 78" fill="none" stroke="rgb(var(--accent))" strokeWidth="3" strokeLinecap="round" opacity="0.28" />
      <path d="M248 78 H 408" fill="none" stroke="rgb(var(--brand-700))" strokeWidth="3" strokeLinecap="round" opacity="0.45" />

      {/* 叠加柔和流光虚线，表达多院病历汇合到患者个人时间线 */}
      <path
        d="M12 34 C 110 34, 150 78, 248 78"
        fill="none"
        stroke="rgb(var(--brand-500))"
        strokeWidth="3"
        strokeLinecap="round"
        className="flow-dash"
      />
      <path
        d="M12 78 C 110 78, 160 78, 248 78"
        fill="none"
        stroke="rgb(var(--appt))"
        strokeWidth="3"
        strokeLinecap="round"
        className="flow-dash"
        style={{ animationDelay: '0.45s' }}
      />
      <path
        d="M12 122 C 110 122, 150 78, 248 78"
        fill="none"
        stroke="rgb(var(--accent))"
        strokeWidth="3"
        strokeLinecap="round"
        className="flow-dash"
        style={{ animationDelay: '0.9s' }}
      />
      <path
        d="M248 78 H 408"
        fill="none"
        stroke="rgb(var(--brand-700))"
        strokeWidth="3"
        strokeLinecap="round"
        className="flow-dash"
        style={{ animationDelay: '1.2s' }}
      />

      {[34, 78, 122].map((y) => (
        <circle key={y} cx="12" cy={y} r="5" fill="rgb(var(--surface))" stroke="currentColor" strokeWidth="2" className="text-gray-400" />
      ))}
      {[270, 316, 362, 404].map((x, idx) => (
        <circle
          key={x}
          cx={x}
          cy="78"
          r="5"
          fill="rgb(var(--accent))"
          className="animate-pulse motion-reduce:animate-none"
          style={{ animationDelay: `${idx * 240}ms` }}
        />
      ))}
    </svg>
  );
}

function JourneyBentoCard({ step, title, desc }: { step: string; title: string; desc: string }) {
  const glow = usePointerGlow<HTMLDivElement>();
  return (
    <div
      ref={glow.ref}
      {...glow.handlers}
      className="apple-glass apple-spotlight overflow-hidden rounded-2xl border border-white/60 p-3.5 shadow-apple transition-[transform,border-color,box-shadow] duration-200 ease-spring hover:-translate-y-0.5 hover:border-brand-300/70 hover:shadow-apple-lg dark:border-white/10"
    >
      <div className="relative z-10 text-2xs font-bold tracking-widest text-accent">{step}</div>
      <div className="relative z-10 mt-1 text-sm font-semibold text-gray-900">{title}</div>
      <p className="relative z-10 mt-1 text-xs leading-relaxed text-gray-600">{desc}</p>
    </div>
  );
}

export default function AuthLayout({ title, subtitle, children, footer }: AuthLayoutProps) {
  return (
    <div className="page-bg flex min-h-dvh flex-col">
      <DemoDataBanner />
      <div className="mx-auto grid w-full max-w-6xl flex-1 items-center gap-10 px-5 pt-[max(2.5rem,env(safe-area-inset-top,0px))] pb-[max(2.5rem,env(safe-area-inset-bottom,0px))] lg:grid-cols-[1.05fr_0.95fr] lg:pt-14 lg:pb-14">
        {/* 桌面左栏：Apple Intelligence 流体极光 + 景深散景 + 三段 Bento */}
        <section
          className="apple-aurora relative hidden flex-col overflow-hidden rounded-3xl border border-white/50 p-4 shadow-apple lg:flex lg:p-6 dark:border-white/10"
          aria-label="智诊通产品介绍"
        >
          <AmbientParticles variant="auth" />
          <div className="relative z-10 flex flex-col">
          <div className="flex items-center gap-2.5">
            <Logo size={44} title="智诊通标识" />
            <div>
              <div className="text-lg font-semibold tracking-tight text-gray-900">智诊通</div>
              <div className="text-2xs font-medium tracking-wide text-accent">患者端 · 跨院健康档案 AI 助手</div>
            </div>
          </div>

          <h1 className="mt-8 max-w-xl text-4xl font-bold leading-tight tracking-tight text-gray-900">
            病历跟着你走，<br />
            换医院不用重讲一遍。
          </h1>
          <p className="mt-4 max-w-xl text-base leading-relaxed text-gray-600">
            把散落在各家医院的病历，收回到你自己手里。智诊通帮你把病历、用药和复查理清楚：该挂什么科、做过哪些检查、哪些可能重复、什么时候复查。
          </p>

          <div className="mt-8 grid grid-cols-3 gap-3">
            {JOURNEY.map((j) => (
              <JourneyBentoCard key={j.step} step={j.step} title={j.title} desc={j.desc} />
            ))}
          </div>

          <div className="mt-8 max-w-md">
            <BrandTimelineArt />
          </div>

          <ul className="mt-6 flex flex-wrap gap-x-4 gap-y-2 text-xs text-gray-600">
            {TRUST.map(({ Icon, text }) => (
              <li key={text} className="flex items-center gap-1.5">
                <Icon size={14} className="shrink-0 text-brand-700" />
                {text}
              </li>
            ))}
          </ul>
          <p className="mt-2 text-2xs leading-relaxed text-gray-500">
            文本病历原文默认留在本机；拍照与语音识别是例外，操作前会明确提示。
          </p>
          </div>
        </section>

        {/* 右栏 / 手机端：品牌 + 表单卡片 */}
        <div className="mx-auto flex w-full max-w-sm flex-col justify-center lg:max-w-md">
          <div className="mb-7 flex flex-col items-center text-center lg:hidden">
            <Logo size={56} title="智诊通标识" />
            <h1 className="mt-4 text-2xl font-semibold tracking-tight text-gray-900">智诊通</h1>
            <p className="mt-1.5 text-sm text-gray-600">让每一次就诊，都从容一点</p>
          </div>

          <section className="apple-glass animate-fade-up rounded-3xl border border-white/60 p-6 shadow-apple-lg dark:border-white/10">
            <header className="mb-6">
              <h2 className="text-lg font-semibold text-gray-900">{title}</h2>
              {subtitle ? <p className="mt-1 text-xs leading-relaxed text-gray-600">{subtitle}</p> : null}
            </header>
            {children}
          </section>

          <div className="mt-6 text-center text-sm text-gray-600">{footer}</div>
        </div>
      </div>

      <p className="px-5 pb-6 text-center text-xs leading-relaxed text-gray-500">
        本系统只做信息整理、风险提示与就诊准备，不提供诊断、用药或停药建议。
        <br className="hidden sm:block" />
        文本病历原文留在本机；拍照 / 语音识别前会单独提示。
      </p>
    </div>
  );
}

/* ------------------------------------------------------------------ */

export interface TextFieldProps {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  type?: 'text' | 'password' | 'tel';
  inputMode?: 'text' | 'tel' | 'numeric';
  autoComplete?: string;
  maxLength?: number;
  /** 左侧小图标 */
  icon?: ReactNode;
  /** 右侧控件，如密码显隐按钮 */
  trailing?: ReactNode;
  /** 校验错误；有值时描边转红并展示文案 */
  error?: string;
  disabled?: boolean;
}

export function TextField({
  id,
  label,
  value,
  onChange,
  placeholder,
  type = 'text',
  inputMode,
  autoComplete,
  maxLength,
  icon,
  trailing,
  error,
  disabled,
}: TextFieldProps) {
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-xs font-medium text-gray-700">
        {label}
      </label>
      <div
        className={cn(
          'flex h-11 items-center gap-2 rounded-lg border bg-gray-50/60 px-3 transition-colors',
          'focus-within:border-brand-700 focus-within:bg-surface focus-within:ring-2 focus-within:ring-brand-700/40',
          error ? 'border-red-300' : 'border-gray-200',
        )}
      >
        {icon ? <span className="shrink-0 text-gray-400">{icon}</span> : null}
        <input
          id={id}
          name={id}
          type={type}
          inputMode={inputMode}
          autoComplete={autoComplete}
          maxLength={maxLength}
          value={value}
          disabled={disabled}
          placeholder={placeholder}
          onChange={(e) => onChange(e.target.value)}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          className="min-w-0 flex-1 bg-transparent text-sm text-gray-900 outline-none placeholder:text-gray-400 disabled:opacity-60"
        />
        {trailing}
      </div>
      {error ? (
        <p id={`${id}-error`} className="mt-1.5 text-xs text-red-600">
          {error}
        </p>
      ) : null}
    </div>
  );
}

/** 主提交按钮：占满宽度，比通用 Button 的 md 更高一档，便于点按 */
export function AuthSubmitButton({
  children,
  disabled,
  onClick,
  type = 'submit',
}: {
  children: ReactNode;
  disabled?: boolean;
  onClick?: (e: FormEvent) => void;
  type?: 'submit' | 'button';
}) {
  return (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled}
      className="flex h-11 w-full items-center justify-center gap-2 rounded-lg bg-action text-sm font-medium text-white transition-colors hover:bg-action-hover disabled:cursor-not-allowed disabled:bg-gray-300"
    >
      {children}
    </button>
  );
}

/**
 * 演示账号清单。
 *
 * <p>三行等宽对齐、字号压到 2xs：登录卡片在 375px 屏上只剩约 260px 内宽，
 * 一行里塞「角色 + 账号 + 密码」必须靠固定宽度的角色列，否则三行会歪。
 */
const DEMO_ACCOUNTS = [
  { role: '患者', username: 'demo', password: 'demo1234' },
  { role: '医生', username: 'doctor', password: 'demo1234' },
  { role: '管理员', username: 'admin', password: 'demo1234' },
];

/**
 * 演示环境提示条：明确告诉看 demo 的人"不必接后端也能试"，
 * 并且把三种角色的账号一次列全 —— 老师/评委要的是
 * 「一眼看到能用哪些身份进来」，分三次登录去猜账号没有意义。
 *
 * <p>刻意只做文字、不做「一键填入」：点了之后账号框变了、密码框没变，
 * 反而让人以为已经填好，还要先清空再输。提示就是提示。
 */
export function DemoHint({ children }: { children?: ReactNode }) {
  return (
    <div className="rounded-lg border border-brand-100 bg-brand-50 px-3 py-2 text-xs leading-relaxed text-brand-800">
      {children ? <p className="mb-1 text-2xs text-brand-700">{children}</p> : null}
      <p className="text-2xs font-medium text-brand-700">演示账号（三种角色，密码均为 demo1234）</p>
      <ul className="mt-0.5 space-y-0.5">
        {DEMO_ACCOUNTS.map((a) => (
          <li key={a.username} className="flex items-baseline gap-2">
            <span className="w-12 shrink-0 text-2xs text-brand-700">{a.role}</span>
            <span className="min-w-0 font-medium tabular-nums text-brand-900">
              {a.username} / {a.password}
            </span>
          </li>
        ))}
      </ul>
    </div>
  );
}

/**
 * 用户协议 / 隐私政策勾选。登录、注册共用同一份文案与交互：
 * 同一个合规提示在两页长得不一样，是评审时最容易被挑出来的那种"细节不统一"。
 *
 * 协议名和链接由 agreements 传入（来自 useAgreementLinks），组件不写死任何
 * 协议标题与地址 —— 后续接真实接口时这里一行都不用改。
 *
 * 勾选块和协议链接是并列的：button 里嵌 Link 既是非法 HTML，点链接又会
 * 冒泡把勾选状态翻掉。所以小方块单独做按钮，文字区的链接各自独立。
 */
export function AgreementCheckbox({
  checked,
  onChange,
  agreements,
  error,
}: {
  checked: boolean;
  onChange: (checked: boolean) => void;
  agreements: AgreementLink[];
  error?: string;
}) {
  return (
    <div>
      <div className="flex items-start gap-2 text-xs leading-relaxed text-gray-600">
        <button
          type="button"
          role="checkbox"
          aria-checked={checked}
          aria-label="我已阅读并同意用户协议与隐私政策"
          onClick={() => onChange(!checked)}
          className={cn(
            'mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded border transition-colors',
            checked ? 'border-action bg-action text-white' : 'border-gray-300 bg-surface',
          )}
        >
          {checked ? <CheckIcon size={12} /> : null}
        </button>
        <span>
          我已阅读并同意
          {agreements.map((a, i) => (
            <span key={a.id}>
              {i > 0 ? '与' : ''}
              <Link
                to={a.href}
                className="text-brand-700 hover:underline"
                onClick={(e) => e.stopPropagation()}
              >
                《{a.label}》
              </Link>
            </span>
          ))}
        </span>
      </div>
      {error ? <p className="mt-1.5 text-xs text-red-600">{error}</p> : null}
    </div>
  );
}
