/* ------------------------------------------------------------------
 * 预问诊摘要（一次性分享查阅页）
 *
 * 支持两种进入方式：
 *   1. 医生直接打开患者分享的链接 `/doctor/brief?token=xxx`（匿名访问，无需登录）；
 *   2. 院内医生在工作台侧栏进入后手动输入一次性分享码。
 *
 * 隐私与安全约束：
 *   - 分享码为一次性消费，首次成功读取即作废；
 *   - 只返回脱敏临床摘要（不含姓名、手机号、身份证及原始附件）；
 *   - 页面含明确的只读与非诊断声明。
 * ------------------------------------------------------------------ */

import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { DoctorShell } from '../components/doctor/DoctorShell';
import { Button } from '../components/ui/Button';
import { Callout } from '../components/ui/Callout';
import { Card } from '../components/ui/Card';
import Logo from '../components/ui/Logo';
import { SectionTitle } from '../components/ui/SectionTitle';
import {
  consumeDoctorBrief,
  currentRole,
  type DoctorBrief,
  type DoctorBriefResult,
} from '../lib/api';
import { cn } from '../lib/utils';

type BriefState =
  | { phase: 'idle' }
  | { phase: 'loading' }
  | { phase: 'loaded'; brief: DoctorBrief }
  | { phase: 'error'; status: number; message: string };

function formatTime(iso: string | null | undefined): string {
  if (!iso) return '未记录';
  return iso.slice(0, 16).replace('T', ' ');
}

function joinOrUnrecorded(list: string[] | null | undefined): string {
  return list && list.length > 0 ? list.join('、') : '未记录';
}

export default function DoctorBriefPage() {
  const [searchParams] = useSearchParams();
  const urlToken = searchParams.get('token')?.trim() ?? '';

  const [tokenInput, setTokenInput] = useState(urlToken);
  const [state, setState] = useState<BriefState>({ phase: 'idle' });

  // StrictMode 开发模式下 useEffect 会 mount -> cleanup -> remount 两次；
  // 一次性分享码不能发两次请求，按 token 复用同一次 in-flight Promise。
  const inFlightRef = useRef<{ token: string; promise: Promise<DoctorBriefResult> } | null>(null);
  const manualSeqRef = useRef(0);

  function applyResult(res: DoctorBriefResult) {
    if (res.ok) {
      setState({ phase: 'loaded', brief: res.data });
    } else {
      setState({ phase: 'error', status: res.status, message: res.message });
    }
  }

  useEffect(() => {
    setTokenInput(urlToken);
    if (!urlToken) return;

    let active = true;
    const requestSeq = ++manualSeqRef.current;
    setState({ phase: 'loading' });

    let pending = inFlightRef.current;
    if (!pending || pending.token !== urlToken) {
      const promise = consumeDoctorBrief(urlToken);
      pending = { token: urlToken, promise };
      inFlightRef.current = pending;
    }

    void pending.promise.then((res) => {
      if (!active || manualSeqRef.current !== requestSeq) return;
      applyResult(res);
    });

    return () => {
      active = false;
    };
  }, [urlToken]);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    const value = tokenInput.trim();
    if (!value) return;

    const requestSeq = ++manualSeqRef.current;
    setState({ phase: 'loading' });

    const promise = consumeDoctorBrief(value);
    inFlightRef.current = { token: value, promise };
    const res = await promise;
    if (manualSeqRef.current !== requestSeq) return;
    applyResult(res);
  }

  const content = (
    <>
      <Card className="mb-3">
        <SectionTitle>输入或核对一次性分享码</SectionTitle>
        <p className="text-xs leading-relaxed text-gray-500">
          分享码由患者在「就诊摘要」页面生成，24 小时内有效且仅限查阅一次。读取成功后链接即作废。
        </p>

        <form onSubmit={(e) => void handleSubmit(e)} className="mt-2.5 flex flex-wrap items-center gap-2">
          <input
            type="text"
            value={tokenInput}
            onChange={(e) => setTokenInput(e.target.value)}
            placeholder="请输入患者分享的一次性分享码"
            aria-label="分享码"
            className="h-9 min-w-0 flex-1 rounded-lg border border-gray-200 bg-surface px-2.5 text-sm text-gray-900 outline-none transition-colors placeholder:text-gray-400 focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
          />
          <Button type="submit" disabled={!tokenInput.trim() || state.phase === 'loading'}>
            {state.phase === 'loading' ? '读取中…' : '查看摘要'}
          </Button>
        </form>
      </Card>

      {state.phase === 'loading' ? (
        <div className="space-y-2.5">
          {[0, 1, 2].map((i) => (
            <div key={i} className="h-24 animate-pulse rounded-2xl bg-gray-100" />
          ))}
        </div>
      ) : null}

      {state.phase === 'error' ? (
        state.status === 404 ? (
          <Callout tone="critical" title="无效分享码" className="mb-3">
            未找到该分享码对应的预问诊摘要。请核对链接或分享码是否填写完整（{state.message}）。
          </Callout>
        ) : state.status === 410 ? (
          <Callout tone="alert" title="分享链接已失效或已被查阅" className="mb-3">
            出于隐私保护，一次性分享码在 24 小时过期或首次查阅后即自动作废。如需继续查看，请患者重新生成分享码（{state.message}）。
          </Callout>
        ) : (
          <Callout tone="critical" title="无法读取预问诊摘要" className="mb-3">
            {state.message}
          </Callout>
        )
      ) : null}

      {state.phase === 'loaded' ? <BriefView brief={state.brief} /> : null}
    </>
  );

  const role = currentRole();
  const inDoctorWorkspace = role === 'DOCTOR' || role === 'ADMIN';

  if (inDoctorWorkspace) {
    return (
      <DoctorShell
        title="预问诊摘要"
        subtitle="患者分享一次性链接 → 医生读取脱敏摘要 → 诊室里少问一遍"
      >
        {content}
      </DoctorShell>
    );
  }

  // 匿名医生通过分享链接直达时，不要求登录医生工作台账号
  return (
    <div className="min-h-dvh bg-gray-50/70 px-4 py-6">
      <div className="mx-auto w-full max-w-3xl">
        <header className="mb-4 flex items-center gap-2.5">
          <Logo size={32} />
          <div>
            <h1 className="text-lg font-semibold tracking-tight text-gray-900 md:text-xl">
              智诊通 · 预问诊摘要
            </h1>
            <p className="text-xs text-gray-500">
              患者一次性授权查阅 · 脱敏临床信息 · 无需登录
            </p>
          </div>
        </header>

        <div className="mb-4 rounded-lg border border-clinical-line bg-clinical-soft px-3 py-2 text-xs leading-relaxed text-clinical">
          只读视图 · 仅展示脱敏后的预问诊摘要 · 本系统不提供诊断或用药建议
        </div>

        {content}
      </div>
    </div>
  );
}

function BriefView({ brief }: { brief: DoctorBrief }) {
  const hasAllergy = brief.allergies && brief.allergies.length > 0;

  return (
    <div className="space-y-3">
      <Callout tone="neutral" dense title="已消费一次性分享码 · 请勿刷新页面">
        本摘要已脱敏（不含姓名、手机号与身份证号），当前链接已自动失效。生成时间：
        <span className="ml-1 font-medium tabular-nums text-gray-900">
          {formatTime(brief.generatedAt)}
        </span>
      </Callout>

      <Card>
        <div className="mb-3 flex flex-wrap items-baseline justify-between gap-2 border-b border-gray-100 pb-2.5">
          <SectionTitle className="mb-0">预问诊脱敏摘要</SectionTitle>
          <span className="text-2xs tabular-nums text-gray-400">
            生成时间：{formatTime(brief.generatedAt)}
          </span>
        </div>

        <div className="grid gap-2 sm:grid-cols-3">
          <HighlightBox
            label="过敏史"
            value={joinOrUnrecorded(brief.allergies)}
            tone={hasAllergy ? 'alert' : 'neutral'}
          />
          <HighlightBox label="在用药" value={joinOrUnrecorded(brief.medications)} />
          <HighlightBox label="慢病" value={joinOrUnrecorded(brief.chronicDiseases)} />
        </div>

        <dl className="mt-3 space-y-2.5">
          <BriefSection label="主诉" value={brief.chiefComplaint?.trim() || '未记录'} />
          <BriefSection label="现病史" value={brief.presentIllness?.trim() || '未记录'} />
        </dl>

        <div className="mt-3 border-t border-gray-100 pt-3">
          <SectionTitle emphasis={false} count={`${brief.completedExams?.length ?? 0} 项`}>
            已完成检查
          </SectionTitle>
          {brief.completedExams && brief.completedExams.length > 0 ? (
            <ul className="space-y-1">
              {brief.completedExams.map((exam, idx) => (
                <li
                  key={`${exam}-${idx}`}
                  className="rounded-lg border border-gray-200 bg-gray-50/70 px-3 py-1.5 text-xs text-gray-800"
                >
                  {exam}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-xs text-gray-400">未记录已完成检查。</p>
          )}
        </div>

        <div className="mt-3 border-t border-gray-100 pt-3">
          <SectionTitle emphasis={false} count={`${brief.suggestions?.length ?? 0} 条`}>
            就医提示（非诊断声明）
          </SectionTitle>
          {brief.suggestions && brief.suggestions.length > 0 ? (
            <ul className="space-y-1.5">
              {brief.suggestions.map((item, idx) => (
                <li
                  key={`${item}-${idx}`}
                  className="rounded-lg border border-appt-line bg-appt-soft/50 px-3 py-2 text-xs leading-relaxed text-gray-800"
                >
                  {item}
                </li>
              ))}
            </ul>
          ) : (
            <p className="text-xs text-gray-400">暂无额外就医提示。</p>
          )}
          <p className="mt-2 text-2xs leading-relaxed text-gray-400">
            非诊断声明：以上就医提示仅基于患者自述与病历摘要自动整理，供接诊参考，不构成临床诊断、处方或停药建议。
          </p>
        </div>
      </Card>
    </div>
  );
}

function HighlightBox({
  label,
  value,
  tone = 'neutral',
}: {
  label: string;
  value: string;
  tone?: 'neutral' | 'alert';
}) {
  return (
    <div
      className={cn(
        'rounded-xl border px-3 py-2',
        tone === 'alert'
          ? 'border-alert-line bg-alert-soft'
          : 'border-gray-200 bg-gray-50/70',
      )}
    >
      <div className={cn('text-2xs', tone === 'alert' ? 'font-medium text-alert' : 'text-gray-400')}>
        {label}
      </div>
      <div
        className={cn(
          'mt-0.5 text-xs font-medium leading-relaxed',
          tone === 'alert' ? 'text-alert' : 'text-gray-900',
        )}
      >
        {value}
      </div>
    </div>
  );
}

function BriefSection({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-gray-200/80 bg-surface px-3 py-2.5">
      <dt className="text-2xs font-medium text-gray-500">{label}</dt>
      <dd className="mt-1 whitespace-pre-wrap text-sm leading-relaxed text-gray-900">{value}</dd>
    </div>
  );
}
