/* ------------------------------------------------------------------
 * 医生端「一次性脱敏预问诊摘要」消费页
 *
 * - 支持通过 `?token=` 查询参数自动拉取脱敏摘要，也支持手动输入 token 查询
 * - 不要求医生登录或持有患者 JWT；未登录外部医生同样可直接打开分享链接
 * - 通过模块级 inflight/settled 缓存防止 React StrictMode 双重挂载把
 *   一次性 token 在首屏渲染时重复消费成 410
 * ------------------------------------------------------------------ */

import { useEffect, useState, type ReactNode } from 'react';
import { useSearchParams } from 'react-router-dom';
import { currentRole } from '../lib/api';
import { apiUrl } from '../lib/server-url';
import { DoctorShell } from '../components/doctor/DoctorShell';
import { Button } from '../components/ui/Button';
import { Callout } from '../components/ui/Callout';
import { Card } from '../components/ui/Card';
import { SectionTitle } from '../components/ui/SectionTitle';

interface DoctorBriefData {
  chiefComplaint: string;
  presentIllness: string;
  allergies: string[];
  medications: string[];
  completedExams: string[];
  suggestions: string[];
  generatedAt: string;
}

interface ApiEnvelope<T> {
  code?: number;
  message?: string;
  data?: T;
}

type BriefViewState =
  | { phase: 'idle' }
  | { phase: 'loading' }
  | { phase: 'ok'; data: DoctorBriefData }
  | { phase: 'not-found'; message: string }
  | { phase: 'gone'; code: number; message: string }
  | { phase: 'error'; status?: number; message: string };

const autoFetchCache = new Map<string, Promise<BriefViewState>>();
/**
 * 把输入统一成 token：
 * - 纯 token 原样返回
 * - 完整分享链接（http(s)://…/doctor/brief?token=xxx、/doctor/brief?token=xxx、?token=xxx）
 *   取出其中的 token 参数，避免把整条 URL 编码进后端路径触发代理 403
 */
export function extractBriefToken(raw: string): string {
  const value = raw.trim();
  if (!value) return '';
  if (
    /^https?:\/\//i.test(value) ||
    value.startsWith('/') ||
    value.startsWith('?') ||
    value.includes('?')
  ) {
    try {
      const parsed = new URL(value, 'http://brief.local');
      return (parsed.searchParams.get('token') ?? '').trim();
    } catch {
      return '';
    }
  }
  return value;
}


async function fetchBrief(token: string): Promise<BriefViewState> {
  try {
    const res = await fetch(apiUrl(`/api/backend/api/doctor/brief/${encodeURIComponent(token)}`), {
      headers: { Accept: 'application/json' },
    });
    const text = await res.text();
    let body: ApiEnvelope<DoctorBriefData> | null = null;
    try {
      body = text ? (JSON.parse(text) as ApiEnvelope<DoctorBriefData>) : null;
    } catch {
      body = null;
    }

    const msg = body?.message?.trim() || (text ? text.slice(0, 200) : `请求失败（${res.status}）`);

    if (res.ok && body?.code === 0 && body.data) {
      return { phase: 'ok', data: body.data };
    }
    if (res.status === 404) {
      return { phase: 'not-found', message: msg };
    }
    if (res.status === 410) {
      return { phase: 'gone', code: body?.code ?? 41001, message: msg };
    }
    if (res.status === 503) {
      return { phase: 'error', status: 503, message: '后端服务暂不可达，请确认后端正在运行。' };
    }
    return { phase: 'error', status: res.status, message: msg };
  } catch {
    return {
      phase: 'error',
      message: '请求未能发出，请检查网络连接或前后端服务是否正常运行。',
    };
  }
}

function fetchBriefOnceForQuery(token: string): Promise<BriefViewState> {
  const existing = autoFetchCache.get(token);
  if (existing) return existing;
  const promise = fetchBrief(token);
  autoFetchCache.set(token, promise);
  return promise;
}

export default function DoctorBriefPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const queryToken = extractBriefToken(searchParams.get('token') ?? '');

  const [inputToken, setInputToken] = useState(queryToken);
  const [state, setState] = useState<BriefViewState>(
    queryToken ? { phase: 'loading' } : { phase: 'idle' },
  );

  useEffect(() => {
    setInputToken(queryToken);
    if (!queryToken) {
      setState({ phase: 'idle' });
      return;
    }
    let cancelled = false;
    setState({ phase: 'loading' });
    void fetchBriefOnceForQuery(queryToken).then((next) => {
      if (!cancelled) setState(next);
    });
    return () => {
      cancelled = true;
    };
  }, [queryToken]);

  async function handleManualLookup() {
    const trimmed = inputToken.trim();
    if (!trimmed) return;
    const value = extractBriefToken(trimmed);
    if (!value) {
      setState({
        phase: 'error',
        message: '未在输入的链接中找到 token 参数，请粘贴完整的一次性摘要链接或纯 token。',
      });
      return;
    }
    autoBriefBypass(value);
    if (value !== queryToken) {
      setSearchParams({ token: value }, { replace: true });
      return;
    }
    setState({ phase: 'loading' });
    const next = await fetchBrief(value);
    autoFetchCache.set(value, Promise.resolve(next));
    setState(next);
  }

  function autoBriefBypass(value: string) {
    autoFetchCache.delete(value);
  }

  const role = currentRole();
  const isStaff = role === 'DOCTOR' || role === 'ADMIN';

  const content = (
    <div className="space-y-3">
      <Card>
        <SectionTitle>凭一次性链接或凭证读取</SectionTitle>
        <p className="text-xs leading-relaxed text-gray-500">
          摘要链接仅限单次查看且不含患者姓名、手机号、证件号或病历原图；首次读取成功后立即失效。
        </p>

        <div className="mt-2.5 flex flex-wrap items-center gap-2">
          <input
            type="text"
            value={inputToken}
            onChange={(e) => setInputToken(e.target.value)}
            placeholder="粘贴患者分享的一次性摘要链接或 token"
            aria-label="摘要 token"
            className="h-9 min-w-0 flex-1 rounded-lg border border-gray-200 bg-surface px-2.5 text-sm text-gray-900 outline-none transition-colors placeholder:text-gray-400 focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
          />
          <Button
            onClick={() => void handleManualLookup()}
            disabled={!inputToken.trim() || state.phase === 'loading'}
          >
            {state.phase === 'loading' ? '读取中…' : '读取摘要'}
          </Button>
        </div>
      </Card>

      {state.phase === 'loading' ? (
        <div className="space-y-2.5">
          {[0, 1, 2].map((i) => (
            <div key={i} className="h-20 animate-pulse rounded-2xl bg-gray-100" />
          ))}
        </div>
      ) : null}

      {state.phase === 'not-found' ? (
        <Callout tone="critical" dense title="链接无效或不存在（404）">
          {state.message}
        </Callout>
      ) : null}

      {state.phase === 'gone' ? (
        <Callout
          tone="alert"
          dense
          title={state.code === 41002 ? '该链接已被使用（410）' : '该链接已过期或已撤销（410）'}
        >
          {state.message}
        </Callout>
      ) : null}

      {state.phase === 'error' ? (
        <Callout tone="critical" dense title="暂时无法读取摘要">
          {state.message}
        </Callout>
      ) : null}

      {state.phase === 'ok' ? <BriefSummaryView data={state.data} /> : null}
    </div>
  );

  if (isStaff) {
    return (
      <DoctorShell
        title="预问诊摘要"
        subtitle="患者分享一次性链接 → 医生读取脱敏摘要 → 诊室里少问一遍"
      >
        {content}
      </DoctorShell>
    );
  }

  return (
    <StandaloneBriefLayout>{content}</StandaloneBriefLayout>
  );
}

function StandaloneBriefLayout({ children }: { children: ReactNode }) {
  return (
    <div className="min-h-dvh bg-gray-50/70 px-4 py-6">
      <div className="mx-auto w-full max-w-3xl">
        <div className="mb-4 rounded-lg border border-clinical-line bg-clinical-soft px-3 py-2 text-xs leading-relaxed text-clinical">
          只读视图 · 一次性脱敏预问诊摘要 · 本系统不提供诊断或用药建议
        </div>
        <header className="mb-4">
          <h1 className="text-xl font-semibold tracking-tight text-gray-900">预问诊摘要</h1>
          <p className="mt-1 text-sm leading-relaxed text-gray-500">
            患者分享的一次性脱敏就诊摘要，供门诊快速了解主诉、过敏史与既往检查。
          </p>
        </header>
        {children}
      </div>
    </div>
  );
}

function BriefSummaryView({ data }: { data: DoctorBriefData }) {
  return (
    <div className="space-y-3">
      <Callout tone="alert" dense title="本链接已一次性消费失效">
        为保护患者隐私，当前链接在本次成功读取后已立即作废；刷新页面或转发给他人将无法再次查看。
      </Callout>

      <div className="grid gap-3 sm:grid-cols-2">
        <Card>
          <SectionTitle>主诉</SectionTitle>
          <p className="text-sm leading-relaxed text-gray-800">
            {data.chiefComplaint || '未填写'}
          </p>
        </Card>

        <Card>
          <SectionTitle>生成时间</SectionTitle>
          <p className="text-sm tabular-nums text-gray-800">{data.generatedAt || '—'}</p>
          <p className="mt-1 text-2xs text-gray-400">摘要仅含脱敏临床信息，不含姓名或联系方式</p>
        </Card>
      </div>

      <Card>
        <SectionTitle>现病史</SectionTitle>
        <p className="text-sm leading-relaxed text-gray-800">
          {data.presentIllness || '未填写'}
        </p>
      </Card>

      <div className="grid gap-3 sm:grid-cols-2">
        <Card>
          <SectionTitle>过敏史</SectionTitle>
          {data.allergies.length === 0 ? (
            <p className="text-sm text-gray-500">未记录</p>
          ) : (
            <ul className="flex flex-wrap gap-1.5">
              {data.allergies.map((item) => (
                <li
                  key={item}
                  className="rounded-md border border-red-200 bg-red-50 px-2.5 py-1 text-xs font-medium text-red-800"
                >
                  {item}
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card>
          <SectionTitle>在用药</SectionTitle>
          {data.medications.length === 0 ? (
            <p className="text-sm text-gray-500">未记录</p>
          ) : (
            <ul className="space-y-1 text-sm text-gray-800">
              {data.medications.map((item) => (
                <li key={item}>{item}</li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <Card>
        <SectionTitle>已做检查</SectionTitle>
        {data.completedExams.length === 0 ? (
          <p className="text-sm text-gray-500">未记录</p>
        ) : (
          <ul className="space-y-1.5 text-sm text-gray-800">
            {data.completedExams.map((item) => (
              <li key={item} className="rounded-lg bg-gray-50 px-3 py-1.5 text-xs leading-relaxed">
                {item}
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card>
        <SectionTitle>导诊建议</SectionTitle>
        {data.suggestions.length === 0 ? (
          <p className="text-sm text-gray-500">暂无建议</p>
        ) : (
          <ul className="space-y-1.5 text-xs leading-relaxed text-gray-700">
            {data.suggestions.map((item) => (
              <li key={item} className="rounded-lg border border-gray-200 bg-gray-50/70 px-3 py-2">
                {item}
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}
