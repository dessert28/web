/* ------------------------------------------------------------------
 * 报告 AI 解读 —— 用户点一下才调用
 *
 * ============ 为什么不自动调 ============
 *
 * 病历页一次能列出五六份报告。如果每张卡一渲染就请求，
 * 打开一次页面就是五次模型调用，其中大半用户根本没看 ——
 * 额度烧在没人读的内容上，而且会让首屏变慢。
 *
 * 所以入口是一个按钮：点了才发，一次一份，结果用完就留在内存里。
 *
 * ============ 失败不是错误 ============
 *
 * 没配 Key、超时、网络不通，全部落回「内置词库 + 报告原文」——
 * 界面照常显示已有注解，只补一句说明。
 * 模型不可用时服务端仍会返回循证依据与复查草稿（termsUnavailable 说明原因）。
 * ------------------------------------------------------------------ */

import type { TermHit } from './glossary';
import { apiUrl } from '../server-url';

export type ReportInterpretFailure = 'rate_limited' | 'bad_input' | 'failed' | 'network';

export interface ReportSource {
  docId: string;
  title: string;
  snippet: string;
  score: number;
}

export interface FollowUpReminderDraft {
  shouldRemind: boolean;
  title: string;
  detail: string;
  reason: string;
  dueHint: string | null;
  suggestedDate: string | null;
  draftOnly: true;
}

export interface TermsUnavailable {
  reason: 'no_model' | 'failed' | 'bad_input';
  message: string;
}

export interface ReportInterpretResult {
  ok: boolean;
  terms: TermHit[];
  sources: ReportSource[];
  reminderDraft: FollowUpReminderDraft | null;
  caveat: string;
  termsUnavailable: TermsUnavailable | null;
  /** 失败时给界面看的一句话 */
  message?: string;
  reason?: string;
}

export interface ReportInterpretOptions {
  fileName?: string | null;
}

/** 单次请求上限，超时就当失败 —— 用户已经点开了报告，不该被一个网络请求吊住 */
const TIMEOUT_MS = 20_000;

function emptyFailure(
  reason: ReportInterpretFailure,
  message: string,
  termsUnavailable: TermsUnavailable | null = null,
): ReportInterpretResult {
  return {
    ok: false,
    terms: [],
    sources: [],
    reminderDraft: null,
    caveat: '',
    termsUnavailable,
    message,
    reason,
  };
}

function toTerms(raw: unknown, text: string): TermHit[] {
  if (!Array.isArray(raw)) return [];
  const out: TermHit[] = [];
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue;
    const t = item as { term?: unknown; explanation?: unknown };
    if (typeof t.term !== 'string' || typeof t.explanation !== 'string') continue;
    out.push({
      term: t.term,
      explanation: t.explanation,
      category: '通用',
      at: text.indexOf(t.term),
      fromAi: true,
    });
  }
  return out;
}

function toSources(raw: unknown): ReportSource[] {
  if (!Array.isArray(raw)) return [];
  const out: ReportSource[] = [];
  for (const item of raw) {
    if (!item || typeof item !== 'object') continue;
    const s = item as { docId?: unknown; title?: unknown; snippet?: unknown; score?: unknown };
    if (typeof s.docId !== 'string' || typeof s.title !== 'string') continue;
    out.push({
      docId: s.docId,
      title: s.title,
      snippet: typeof s.snippet === 'string' ? s.snippet : '',
      score: typeof s.score === 'number' && Number.isFinite(s.score) ? s.score : 0,
    });
  }
  return out;
}

function toReminderDraft(raw: unknown): FollowUpReminderDraft | null {
  if (!raw || typeof raw !== 'object') return null;
  const r = raw as Partial<FollowUpReminderDraft>;
  if (typeof r.title !== 'string' || typeof r.detail !== 'string' || typeof r.reason !== 'string') {
    return null;
  }
  return {
    shouldRemind: r.shouldRemind === true,
    title: r.title,
    detail: r.detail,
    reason: r.reason,
    dueHint: typeof r.dueHint === 'string' ? r.dueHint : null,
    suggestedDate: typeof r.suggestedDate === 'string' ? r.suggestedDate : null,
    draftOnly: true,
  };
}

function toTermsUnavailable(raw: unknown): TermsUnavailable | null {
  if (!raw || typeof raw !== 'object') return null;
  const t = raw as { reason?: unknown; message?: unknown };
  if (t.reason !== 'no_model' && t.reason !== 'failed' && t.reason !== 'bad_input') return null;
  if (typeof t.message !== 'string') return null;
  return { reason: t.reason, message: t.message };
}

/**
 * 请求报告 AI 解读：术语补词 + 循证依据 + 复查提醒草稿。
 *
 * <p>传进来的 text 是库里那份**脱敏后**的正文，与上传时入库的内容一致，
 * 这里不再做二次处理（服务端出关口还有一层过滤）。
 */
export async function fetchReportInterpretation(
  text: string,
  known: string[],
  opts: ReportInterpretOptions = {},
): Promise<ReportInterpretResult> {
  if (!text.trim()) return emptyFailure('failed', '没有可解释的文本');

  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), TIMEOUT_MS);

  try {
    const res = await fetch(apiUrl('/api/report/interpret'), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ text, known, fileName: opts.fileName ?? undefined }),
      signal: ctrl.signal,
    });

    const json = (await res.json()) as {
      ok?: boolean;
      terms?: unknown;
      sources?: unknown;
      reminderDraft?: unknown;
      caveat?: unknown;
      termsUnavailable?: unknown;
      reason?: unknown;
      message?: unknown;
    };

    const termsUnavailable = toTermsUnavailable(json.termsUnavailable);
    const message = typeof json.message === 'string' ? json.message : undefined;

    if (!res.ok || !json.ok) {
      const reason = typeof json.reason === 'string' ? json.reason : 'failed';
      return emptyFailure(
        (reason as ReportInterpretFailure) ?? 'failed',
        message ?? '这次没取到报告解读补充',
        termsUnavailable,
      );
    }

    return {
      ok: true,
      terms: toTerms(json.terms, text),
      sources: toSources(json.sources),
      reminderDraft: toReminderDraft(json.reminderDraft),
      caveat: typeof json.caveat === 'string' ? json.caveat : '',
      termsUnavailable,
    };
  } catch {
    return emptyFailure('network', '网络不通，暂时只用内置词库与报告原文');
  } finally {
    clearTimeout(timer);
  }
}
