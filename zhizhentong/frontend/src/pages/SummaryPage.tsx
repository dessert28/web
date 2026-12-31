/* ------------------------------------------------------------------
 * 就诊摘要 —— 给医生看的一页纸
 *
 * ============ 为什么要有这一页 ============
 *
 * 患者换一家医院，医生问「以前做过什么检查、在吃什么药」，
 * 患者只能凭记忆答，或者翻一沓皱掉的单据。开出来的重复检查、
 * 重复用药，很多时候不是医生不谨慎，而是**信息根本不在场**。
 *
 * 这一页把散在几家医院的信息压成一页：在吃什么药、对什么过敏、
 * 关键指标怎么变的、在哪些医院看过什么病。
 *
 * ============ 它是本项目最直接的「差异化证明」 ============
 *
 * 区域级平台的数据在平台侧，患者带不走；这一页的存在本身，
 * 就是「数据属于患者」这句话的物理形态 —— 打印出来、递过去，
 * 在任何一家医院都成立，不依赖任何系统互通。
 *
 * ============ 排版原则 ============
 *
 * 1. **一页装得下**：医生只有几十秒，翻页就等于不看
 * 2. **医生最关心的排在最前**：过敏 → 在用药 → 慢病 → 指标 → 就诊史
 * 3. **打印优先**：屏幕上的按钮、导航都不进打印结果
 * 4. **不写诊断结论**：只陈述「哪家医院、什么科室、医生写的诊断原文」
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  currentToken,
  ensureLogin,
  getProfile,
  getRecords,
  getSelectedMemberId,
  hospitalName,
  loadHospitalCatalog,
  type BackendFailure,
  type MedicalRecord,
  type PatientProfile,
} from '../lib/api';
import { buildTrends } from '../lib/health/markers';
import { dedupeByLatest, extractMedications } from '../lib/health/medications';
import { buildCheckupSuggestions } from '../lib/health/checkups';
import { buildCompactSummaryText, buildSummaryText, genderLabel } from '../lib/health/summary-text';
import { SubPageHeader } from '../components/ui/SubPageHeader';
import { Clamp } from '../components/ui/Fold';
import { encodeQrMatrix, qrToSvgPath } from '../lib/qr';
import { apiUrl, publicBaseUrl } from '../lib/server-url';

interface State {
  loading: boolean;
  failure: BackendFailure | null;
  records: MedicalRecord[];
  profile: PatientProfile | null;
}

const EMPTY: State = { loading: true, failure: null, records: [], profile: null };

type CopyStatus = 'idle' | 'ok' | 'error';

/**
 * 把后端返回的 ISO 纳秒时间戳格式化为「YYYY-MM-DD HH:mm」；非 ISO 字符串原样回退。
 */
function formatShareExpiry(iso: string): string {
  const m = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(iso.trim());
  return m ? `${m[1]} ${m[2]}` : iso;
}

/**
 * 复制文本到剪贴板：优先使用 Clipboard API，失败时降级到离屏 textarea + execCommand('copy')。
 */
async function copyToClipboard(text: string): Promise<boolean> {
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // Clipboard API 不可用或被拒时继续走降级方案
    }
  }
  if (typeof document === 'undefined' || !document.body) return false;
  const textarea = document.createElement('textarea');
  textarea.value = text;
  textarea.setAttribute('readonly', '');
  textarea.style.position = 'fixed';
  textarea.style.top = '-9999px';
  textarea.style.left = '-9999px';
  textarea.style.opacity = '0';
  document.body.appendChild(textarea);
  textarea.focus();
  textarea.select();
  let ok = false;
  try {
    ok = document.execCommand('copy');
  } catch {
    ok = false;
  } finally {
    document.body.removeChild(textarea);
  }
  return ok;
}

type BriefShareState =
  | { phase: 'idle' }
  | { phase: 'creating' }
  | {
      phase: 'ready';
      id: number;
      sharePath: string;
      expiresAt: string;
      copiedLink: CopyStatus;
      revoking: boolean;
    }
  | { phase: 'revoked' }
  | { phase: 'error'; message: string };

interface IssueShareResponse {
  code?: number;
  message?: string;
  data?: {
    id: number;
    token: string;
    sharePath: string;
    expiresAt: string;
  };
}

export default function SummaryPage() {
  const [state, setState] = useState<State>(EMPTY);
  const [copied, setCopied] = useState<CopyStatus>('idle');
  const [copiedCompact, setCopiedCompact] = useState<CopyStatus>('idle');
  const [share, setShare] = useState<BriefShareState>({ phase: 'idle' });
  const printRef = useRef<HTMLDivElement>(null);
  const copyTimerRef = useRef<number | null>(null);
  const compactTimerRef = useRef<number | null>(null);
  const shareCopyTimerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (copyTimerRef.current) window.clearTimeout(copyTimerRef.current);
      if (compactTimerRef.current) window.clearTimeout(compactTimerRef.current);
      if (shareCopyTimerRef.current) window.clearTimeout(shareCopyTimerRef.current);
    };
  }, []);

  /*
   * 屏幕上"就诊记录"只露最近 6 条，但**打印必须全出**。
   *
   * 一页纸是给医生的：他要知道五年前做过什么，折叠按钮帮不上忙
   * （纸上的按钮点不动）。所以打印前把折叠状态强制打开。
   *
   * 监听 beforeprint 而不是只在按钮里开：患者更可能按 Ctrl+P，
   * 那条路径不经过我们的 onClick。
   */
  const [printAll, setPrintAll] = useState(false);
  useEffect(() => {
    const onBefore = () => setPrintAll(true);
    const onAfter = () => setPrintAll(false);
    window.addEventListener('beforeprint', onBefore);
    window.addEventListener('afterprint', onAfter);
    return () => {
      window.removeEventListener('beforeprint', onBefore);
      window.removeEventListener('afterprint', onAfter);
    };
  }, []);

  const doPrint = () => {
    setPrintAll(true);
    // 等一帧让展开后的 DOM 落地，否则可能打到折起来的版本
    requestAnimationFrame(() => {
      window.print();
      setPrintAll(false);
    });
  };

  const load = useCallback(async () => {
    setState((s) => ({ ...s, loading: true, failure: null }));

    const fetchAll = async () => {
      const [rec, prof] = await Promise.all([
        getRecords(),
        getProfile(),
        loadHospitalCatalog(),
      ]);
      return { rec, prof };
    };

    let { rec, prof } = await fetchAll();

    // 与其它页一致：401 时自动重登一次再试
    const unauthorized =
      (!rec.ok && rec.failure.kind === 'unauthorized') ||
      (!prof.ok && prof.failure.kind === 'unauthorized');
    if (unauthorized) {
      const re = await ensureLogin();
      if (re.ok) ({ rec, prof } = await fetchAll());
    }

    const failure = !rec.ok ? rec.failure : !prof.ok ? prof.failure : null;
    if (failure) {
      setState({ ...EMPTY, loading: false, failure });
      return;
    }
    setState({
      loading: false,
      failure: null,
      records: rec.ok ? rec.data.records : [],
      profile: prof.ok ? prof.data : null,
    });
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const trends = useMemo(() => buildTrends(state.records), [state.records]);
  const meds = useMemo(() => {
    const all = state.records.flatMap((r) =>
      extractMedications(r.ocrText ?? '', r.hospitalCode, r.visitDate),
    );
    return dedupeByLatest(all);
  }, [state.records]);
  const checkups = useMemo(
    () => buildCheckupSuggestions(state.profile?.chronics ?? [], state.records),
    [state.profile, state.records],
  );

  const hospitalCount = useMemo(
    () => new Set(state.records.map((r) => r.hospitalCode)).size,
    [state.records],
  );

  /*
   * 「医生 30 秒先看这 5 条」：全部由页面已有数据计算，不新增接口。
   * 与下方详细记录互补 —— 医生先扫这 5 行，再按需看指标/就诊史原文。
   */
  const quickOverview = useMemo(() => {
    const profile = state.profile;

    const allergyValue = profile?.allergies.length
      ? profile.allergies.join('、')
      : '未记录';

    const medNames: string[] = [];
    for (const m of meds) {
      if (!medNames.includes(m.name)) medNames.push(m.name);
    }
    for (const n of profile?.medications ?? []) {
      if (!medNames.some((name) => name.includes(n) || n.includes(name))) {
        medNames.push(n);
      }
    }
    const medValue = medNames.length
      ? `${medNames.slice(0, 5).join('、')}${medNames.length > 5 ? ' 等' : ''}（共 ${medNames.length} 种）`
      : '未记录';

    const abnormalTrends = trends
      .flatMap((t) => {
        const last = t.points[t.points.length - 1];
        return last && last.level !== 'normal'
          ? [
              {
                name: t.name,
                latest: t.latest,
                unit: t.unit,
                level: last.level,
                date: last.date,
              },
            ]
          : [];
      })
      .sort((a, b) => b.date.localeCompare(a.date))
      .slice(0, 2);
    const abnormalValue =
      trends.length === 0
        ? '未记录'
        : abnormalTrends.length === 0
          ? '近次指标均在参考范围'
          : abnormalTrends
              .map(
                (t) =>
                  `${t.name} ${t.latest}${t.unit}（${t.level === 'high' ? '偏高' : '偏低'}，${t.date.slice(5)}）`,
              )
              .join('；');

    const recentRecords = [...state.records].sort((a, b) =>
      b.visitDate.localeCompare(a.visitDate),
    );
    const latest = recentRecords[0];
    const diagnosis = latest?.diagnosisBrief?.trim() ?? '';
    const latestVisitValue = latest
      ? [
          latest.visitDate,
          hospitalName(latest.hospitalCode),
          latest.department ?? '',
          diagnosis.length > 42 ? `${diagnosis.slice(0, 42)}…` : diagnosis,
        ]
          .filter(Boolean)
          .join(' · ')
      : '未记录';

    const dueCheckups = checkups.filter((c) => c.status === 'DUE');
    const dueValue = dueCheckups.length
      ? dueCheckups
          .map((c) => {
            const overdue =
              c.monthsSince !== null ? c.monthsSince - c.intervalMonths : null;
            return overdue !== null && overdue > 0
              ? `${c.name}（逾期 ${overdue} 个月）`
              : `${c.name}（已到期）`;
          })
          .join('；')
      : '暂无到期项';

    return [
      {
        label: '过敏史',
        value: allergyValue,
        tone: profile?.allergies.length ? ('critical' as const) : null,
      },
      {
        label: '当前在用药',
        value: medValue,
        tone: null,
      },
      {
        label: '最近关键异常',
        value: abnormalValue,
        tone: abnormalTrends.length > 0 ? ('clinical' as const) : null,
      },
      {
        label: '最近一次就诊',
        value: latestVisitValue,
        tone: null,
      },
      {
        label: '需要复查/随访',
        value: dueValue,
        tone: dueCheckups.length > 0 ? ('alert' as const) : null,
      },
    ];
  }, [state.profile, state.records, meds, trends, checkups]);

  const shareQr = useMemo(() => {
    if (share.phase !== 'ready') return null;
    const shareUrl = `${publicBaseUrl()}${share.sharePath}`;
    try {
      const qr = qrToSvgPath(encodeQrMatrix(shareUrl));
      return { shareUrl, qr };
    } catch {
      return { shareUrl, qr: null };
    }
  }, [share]);

  /** 复制成纯文本，方便在线问诊时粘贴给医生 */
  const copyText = async () => {
    // 生成逻辑抽在 lib 里，可单测 —— 这段文字会被患者直接粘给医生，
    // 错了没人会核对，所以必须由测试守住
    const text = buildSummaryText({
      profile: state.profile,
      trends,
      records: state.records,
      medications: meds,
    });
    const ok = await copyToClipboard(text);
    if (copyTimerRef.current) window.clearTimeout(copyTimerRef.current);
    setCopied(ok ? 'ok' : 'error');
    copyTimerRef.current = window.setTimeout(() => setCopied('idle'), ok ? 2000 : 2500);
  };

  /** 复制医生版 5 行速览，方便门诊快速沟通 */
  const copyCompactText = async () => {
    const text = buildCompactSummaryText({
      profile: state.profile,
      trends,
      records: state.records,
      medications: meds,
    });
    const ok = await copyToClipboard(text);
    if (compactTimerRef.current) window.clearTimeout(compactTimerRef.current);
    setCopiedCompact(ok ? 'ok' : 'error');
    compactTimerRef.current = window.setTimeout(() => setCopiedCompact('idle'), ok ? 2000 : 2500);
  };

  /** 生成医生一次性脱敏摘要链接 */
  const createBriefShare = async () => {
    const token = currentToken();
    if (!token) {
      setShare({ phase: 'error', message: '当前未登录，登录后可生成一次性摘要分享链接。' });
      return;
    }
    setShare({ phase: 'creating' });
    try {
      const memberId = getSelectedMemberId();
      const headers: Record<string, string> = {
        Accept: 'application/json',
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      };
      if (memberId && memberId !== '0') headers['X-Member-Id'] = memberId;
      const res = await fetch(apiUrl('/api/backend/api/patient/brief-shares'), {
        method: 'POST',
        headers,
        body: JSON.stringify({}),
      });
      if (res.status === 503) {
        setShare({ phase: 'error', message: '后端服务暂不可达，无法生成分享链接。' });
        return;
      }
      if (res.status === 401) {
        setShare({ phase: 'error', message: '登录已失效，请重新登录后再试。' });
        return;
      }
      const body = (await res.json().catch(() => null)) as IssueShareResponse | null;
      if (!res.ok || body?.code !== 0 || !body.data) {
        setShare({ phase: 'error', message: body?.message ?? `生成失败（${res.status}）` });
        return;
      }
      setShare({
        phase: 'ready',
        id: body.data.id,
        sharePath: body.data.sharePath,
        expiresAt: body.data.expiresAt,
        copiedLink: 'idle',
        revoking: false,
      });
    } catch {
      setShare({ phase: 'error', message: '网络异常，暂时无法连接后端生成分享链接。' });
    }
  };

  const copyShareUrl = async () => {
    if (share.phase !== 'ready') return;
    const url = `${publicBaseUrl()}${share.sharePath}`;
    const ok = await copyToClipboard(url);
    if (shareCopyTimerRef.current) window.clearTimeout(shareCopyTimerRef.current);
    setShare((prev) => (prev.phase === 'ready' ? { ...prev, copiedLink: ok ? 'ok' : 'error' } : prev));
    shareCopyTimerRef.current = window.setTimeout(() => {
      setShare((prev) => (prev.phase === 'ready' ? { ...prev, copiedLink: 'idle' } : prev));
    }, ok ? 2000 : 2500);
  };

  const revokeBriefShare = async () => {
    if (share.phase !== 'ready') return;
    const token = currentToken();
    if (!token) return;
    const targetId = share.id;
    setShare((prev) => (prev.phase === 'ready' ? { ...prev, revoking: true } : prev));
    try {
      const memberId = getSelectedMemberId();
      const headers: Record<string, string> = {
        Accept: 'application/json',
        Authorization: `Bearer ${token}`,
      };
      if (memberId && memberId !== '0') headers['X-Member-Id'] = memberId;
      const res = await fetch(apiUrl(`/api/backend/api/patient/brief-shares/${targetId}`), {
        method: 'DELETE',
        headers,
      });
      if (res.ok) {
        setShare({ phase: 'revoked' });
      } else {
        setShare({ phase: 'error', message: '撤销链接失败，请稍后重试。' });
      }
    } catch {
      setShare({ phase: 'error', message: '网络异常，无法撤销该链接。' });
    }
  };

  if (state.loading) {
    return (
      <div className="space-y-3">
        {[0, 1, 2].map((i) => (
          <div key={i} className="h-24 animate-pulse rounded-xl bg-gray-100" />
        ))}
      </div>
    );
  }

  if (state.failure) {
    return (
      <div className="rounded-xl border border-alert-line bg-alert-soft p-4">
        <div className="text-sm font-medium text-alert">读不到你的健康数据</div>
        <p className="mt-1 text-xs leading-relaxed text-alert">
          {state.failure.kind === 'unreachable'
            ? '后端未启动。在 backend 目录执行 mvn spring-boot:run 后再试。'
            : state.failure.kind === 'unauthorized'
              ? '登录已失效，请重试。'
              : state.failure.message}
        </p>
        <button
          type="button"
          onClick={load}
          className="mt-2 rounded-lg border border-alert-line bg-surface px-3 py-1 text-xs text-alert hover:bg-alert-soft"
        >
          重试
        </button>
      </div>
    );
  }

  const p = state.profile;
  const copyToastText =
    copied === 'ok'
      ? '已复制完整就诊摘要'
      : copiedCompact === 'ok'
        ? '已复制 5 行速览'
        : share.phase === 'ready' && share.copiedLink === 'ok'
          ? '已复制一次性摘要链接'
          : null;

  return (
    <div>
      {copyToastText ? (
        <div
          role="status"
          aria-live="polite"
          className="apple-copy-toast apple-glass-pill no-print pointer-events-none fixed left-1/2 top-16 z-40 flex -translate-x-1/2 animate-slide-down items-center gap-2 rounded-full border border-white/70 px-4 py-2 text-xs font-medium text-gray-900 dark:border-white/15"
        >
          <span className="flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-done-solid text-white">
            <svg
              width="10"
              height="10"
              viewBox="0 0 16 16"
              fill="none"
              stroke="currentColor"
              strokeWidth="2.6"
              strokeLinecap="round"
              strokeLinejoin="round"
              aria-hidden="true"
            >
              <path d="M3 8.5 6.5 12 13 4.5" className="check-draw-path animate-check-draw" />
            </svg>
          </span>
          <span>{copyToastText}</span>
        </div>
      ) : null}

      {/* 屏幕上的操作条：打印与复制。打印时整条隐藏 */}
      <div className="no-print">
        <SubPageHeader
          title="给医生的一页纸（就诊摘要）"
          subtitle={`把你在 ${hospitalCount} 家医院的记录压成一页。打印出来带去门诊，或复制成文字发给医生。`}
          action={
            <>
              <button
                type="button"
                onClick={doPrint}
                className="h-9 rounded-lg bg-action px-3.5 text-sm font-medium text-white hover:bg-action-hover"
              >
                打印 / 存为 PDF
              </button>
              <button
                type="button"
                onClick={copyText}
                className={
                  'h-9 rounded-lg border px-3.5 text-sm ' +
                  (copied === 'error'
                    ? 'border-alert-line bg-alert-soft text-alert'
                    : 'border-gray-200 bg-surface text-gray-700 hover:border-brand-300')
                }
              >
                {copied === 'ok' ? '已复制' : copied === 'error' ? '复制失败' : '复制文字'}
              </button>
              <button
                type="button"
                onClick={copyCompactText}
                className={
                  'h-9 rounded-lg border px-3.5 text-sm ' +
                  (copiedCompact === 'error'
                    ? 'border-alert-line bg-alert-soft text-alert'
                    : 'border-brand-200 bg-brand-50/70 text-brand-700 hover:border-brand-300 hover:bg-brand-50')
                }
              >
                {copiedCompact === 'ok'
                  ? '已复制 5 行'
                  : copiedCompact === 'error'
                    ? '复制失败'
                    : '复制 5 行速览'}
              </button>
            </>
          }
        />

        {copied === 'error' || copiedCompact === 'error' ? (
          <p
            role="status"
            className="mb-3 rounded-lg border border-alert-line bg-alert-soft px-3 py-2 text-xs text-alert"
          >
            复制失败，请检查浏览器剪贴板权限，或使用「打印 / 存为 PDF」。
          </p>
        ) : null}

        {/* 生成医生一次性摘要链接卡片：不进打印结果 */}
        <div className="mb-4 rounded-xl border border-gray-200 bg-surface p-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div className="min-w-0 flex-1">
              <div className="text-sm font-semibold text-gray-900">生成医生一次性摘要链接</div>
              <p className="mt-1 text-xs leading-relaxed text-gray-500">
                生成仅可打开一次的脱敏链接（不含姓名、手机号、证件号与病历原图），有效期不超过 24
                小时，医生查看后立即失效。
              </p>
            </div>
            {currentToken() ? (
              <button
                type="button"
                onClick={() => void createBriefShare()}
                disabled={share.phase === 'creating'}
                className="h-9 shrink-0 rounded-lg border border-brand-300 bg-brand-50 px-3.5 text-xs font-medium text-brand-700 transition-colors hover:bg-brand-100 disabled:opacity-50"
              >
                {share.phase === 'creating'
                  ? '生成中…'
                  : share.phase === 'ready'
                    ? '重新生成链接'
                    : '生成一次性链接'}
              </button>
            ) : (
              <span className="text-xs text-gray-400">登录后可生成分享链接</span>
            )}
          </div>

          {share.phase === 'ready' && shareQr ? (
            <div className="mt-3 rounded-lg border border-gray-200 bg-gray-50 p-3">
              <div className="flex flex-col gap-3 sm:flex-row sm:items-start">
                {shareQr.qr ? (
                  <div className="flex shrink-0 flex-col items-center gap-1.5 sm:w-32">
                    <div
                      key={share.id}
                      className="intro-sheen relative overflow-hidden rounded-2xl border border-gray-200 bg-white p-2 shadow-apple"
                    >
                      {/* 四角取景对焦框 */}
                      <span
                        aria-hidden="true"
                        className="qr-viewfinder-corner pointer-events-none absolute left-1 top-1 h-3 w-3 rounded-tl-md border-l-2 border-t-2 border-brand-500"
                      />
                      <span
                        aria-hidden="true"
                        className="qr-viewfinder-corner pointer-events-none absolute right-1 top-1 h-3 w-3 rounded-tr-md border-r-2 border-t-2 border-brand-500"
                      />
                      <span
                        aria-hidden="true"
                        className="qr-viewfinder-corner pointer-events-none absolute bottom-1 left-1 h-3 w-3 rounded-bl-md border-b-2 border-l-2 border-brand-500"
                      />
                      <span
                        aria-hidden="true"
                        className="qr-viewfinder-corner pointer-events-none absolute bottom-1 right-1 h-3 w-3 rounded-br-md border-b-2 border-r-2 border-brand-500"
                      />
                      <svg
                        viewBox={`0 0 ${shareQr.qr.size} ${shareQr.qr.size}`}
                        shapeRendering="crispEdges"
                        className="relative z-10 h-28 w-28 shrink-0"
                        role="img"
                        aria-label="医生一次性摘要二维码"
                      >
                        <rect width={shareQr.qr.size} height={shareQr.qr.size} fill="#ffffff" />
                        <path d={shareQr.qr.path} fill="#111827" />
                      </svg>
                    </div>
                    <span className="text-center text-3xs leading-snug text-gray-500">
                      医生手机扫码直达脱敏摘要（仅一次有效）
                    </span>
                  </div>
                ) : null}

                <div className="min-w-0 flex-1">
                  <div className="text-2xs text-gray-500">
                    一次性摘要链接（请复制或让医生扫码打开，本人切勿提前打开以免消费作废）
                  </div>
                  <div className="mt-1 select-all break-all rounded border border-gray-200 bg-surface px-2.5 py-1.5 font-mono text-xs text-gray-800">
                    {shareQr.shareUrl}
                  </div>
                  <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                    <span className="text-2xs tabular-nums text-gray-500">
                      有效期至：{formatShareExpiry(share.expiresAt)}
                    </span>
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        onClick={() => void copyShareUrl()}
                        className="rounded-lg bg-action px-3 py-1 text-xs font-medium text-white hover:bg-action-hover"
                      >
                        {share.copiedLink === 'ok'
                          ? '已复制链接'
                          : share.copiedLink === 'error'
                            ? '复制失败'
                            : '复制链接'}
                      </button>
                      <button
                        type="button"
                        onClick={() => void revokeBriefShare()}
                        disabled={share.revoking}
                        className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-600 hover:border-red-300 hover:text-red-700 disabled:opacity-50"
                      >
                        {share.revoking ? '撤销中…' : '立即作废'}
                      </button>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          ) : null}

          {share.phase === 'revoked' ? (
            <p className="mt-2.5 text-xs text-gray-500">
              该分享链接已主动撤销作废；如需给医生查看请重新生成。
            </p>
          ) : null}

          {share.phase === 'error' ? (
            <p className="mt-2.5 text-xs text-alert">{share.message}</p>
          ) : null}
        </div>
      </div>

      {/* ============ 打印区 ============ */}
      <div ref={printRef} className="print-sheet rounded-xl border border-gray-200 bg-surface p-5">
        {/* 标题 */}
        <div className="border-b border-gray-200 pb-2">
          <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
            <span className="text-base font-semibold text-gray-900 print:text-[14pt]">
              给医生的一页纸
            </span>
            <span className="text-xs font-medium text-brand-700 print:text-[11pt]">
              （就诊摘要）
            </span>
            <span className="ml-auto text-xs text-gray-400 print:text-[10pt]">
              生成于 {new Date().toLocaleDateString('sv-SE')}
            </span>
          </div>
          <p className="mt-1 text-xs leading-relaxed text-gray-500 print:text-[10pt]">
            本人整理，供医生参考。数据来自本人上传的 {state.records.length} 份记录，
            覆盖 {hospitalCount} 家医院。
          </p>
        </div>

        {/*
         * 打印 A4 两栏：左 = 关键信息（5 条速览 / 过敏 / 在用药），
         * 右 = 详细记录（指标 / 就诊史 / 待做检查）。屏幕保持单栏，
         * 否则手机和桌面会出现两列并排的小字。
         */}
        <div className="print:grid print:grid-cols-[0.9fr_1.1fr] print:items-start print:gap-5">
          <div>
            {/* 医生 30 秒先看这 5 条：全部由现有数据计算，固定在打印区最顶部 */}
            <section
              aria-labelledby="summary-quick-title"
              className="mt-3 rounded-lg border border-brand-200 bg-brand-50/60 p-3 print:break-inside-avoid"
            >
              <div className="flex flex-wrap items-baseline justify-between gap-x-2 gap-y-0.5">
                <h2
                  id="summary-quick-title"
                  className="text-sm font-semibold text-brand-800 print:text-[11pt]"
                >
                  医生 30 秒先看这 5 条
                </h2>
                <span className="text-3xs text-gray-500 print:text-[10pt]">
                  整理自患者上传的 {state.records.length} 份记录，覆盖 {hospitalCount} 家医院 ·
                  未经医院核对
                </span>
              </div>
              <ol className="mt-2 space-y-1">
                {quickOverview.map((item, index) => (
                  <li
                    key={item.label}
                    className="flex items-baseline gap-2 text-xs leading-snug print:text-[10pt]"
                  >
                    <span className="w-4 shrink-0 font-semibold tabular-nums text-brand-700">
                      {index + 1}.
                    </span>
                    <span className="w-[7.5em] shrink-0 whitespace-nowrap font-medium text-gray-700">
                      {item.label}
                    </span>
                    <span
                      className={
                        'min-w-0 ' +
                        (item.tone === 'critical'
                          ? 'font-medium text-critical'
                          : item.tone === 'clinical'
                            ? 'font-medium text-clinical'
                            : item.tone === 'alert'
                              ? 'font-medium text-alert'
                              : 'text-gray-900')
                      }
                    >
                      {item.value}
                    </span>
                  </li>
                ))}
              </ol>
            </section>

            {/* 第一屏：医生第一眼要看的 */}
            <div className="mt-3 grid gap-2 sm:grid-cols-3 print:grid-cols-2">
              <InfoBox
                label="过敏史"
                value={p?.allergies.length ? p.allergies.join('、') : '未记录'}
                emphasis={Boolean(p?.allergies.length)}
              />
              <InfoBox
                label="基础信息"
                value={[
                  p?.age ? `${p.age} 岁` : null,
                  genderLabel(p?.gender),
                ]
                  .filter(Boolean)
                  .join(' · ') || '未填写'}
              />
              <InfoBox
                label="慢病"
                value={p?.chronics.length ? p.chronics.join('、') : '未记录'}
              />
            </div>

            {/* 在用药 —— 医生开新药前必看 */}
            <Section title="在用药" hint="含跨院处方，按最近一次记录">
              {meds.length === 0 && (p?.medications.length ?? 0) === 0 ? (
                <p className="text-xs text-gray-400 print:text-[10pt]">未记录在服药物。</p>
              ) : (
                <ul className="space-y-1">
                  {meds.map((m) => (
                    <li
                      key={`${m.name}-${m.visitDate}`}
                      className="text-xs text-gray-700 print:text-[10pt]"
                    >
                      <span className="font-medium text-gray-900">{m.name}</span>
                      <span className="text-gray-500">
                        {' '}
                        {m.dose ?? ''} {m.frequency ?? ''} {m.timing ?? ''}
                      </span>
                      {m.visitDate ? (
                        <span className="text-gray-400"> · {m.visitDate}</span>
                      ) : null}
                    </li>
                  ))}
                  {/* 档案里有、病历里没用法记录的也要列 —— 医生需要知道患者在吃 */}
                  {p?.medications
                    .filter((n) => !meds.some((m) => m.name.includes(n) || n.includes(m.name)))
                    .map((n) => (
                      <li key={`only-${n}`} className="text-xs text-gray-700 print:text-[10pt]">
                        <span className="font-medium text-gray-900">{n}</span>
                        <span className="text-gray-400"> · 用法未记录</span>
                      </li>
                    ))}
                </ul>
              )}
            </Section>
          </div>

          <div>
            {/* 指标 */}
            {trends.length > 0 ? (
              <Section title="近期指标" hint="按最近一次记录，括号内为测量日期">
                <div className="grid gap-x-4 gap-y-1 sm:grid-cols-2 print:grid-cols-1">
                  {trends.map((t) => {
                    const last = t.points[t.points.length - 1];
                    const abnormal = last ? last.level !== 'normal' : false;
                    return (
                      <div
                        key={t.name}
                        className="flex items-baseline gap-1.5 text-xs print:text-[10pt]"
                      >
                        <span className="text-gray-600">{t.name}</span>
                        <span
                          className={`font-semibold tabular-nums ${
                            abnormal ? 'text-clinical' : 'text-gray-900'
                          }`}
                        >
                          {t.latest}
                        </span>
                        <span className="text-gray-400">{t.unit}</span>
                        {abnormal && last ? (
                          <span className="text-clinical">
                            （{last.level === 'high' ? '偏高' : '偏低'}）
                          </span>
                        ) : null}
                        {last ? (
                          <span className="ml-auto text-gray-400">{last.date.slice(5)}</span>
                        ) : null}
                      </div>
                    );
                  })}
                </div>
              </Section>
            ) : null}

            {/* 就诊史 */}
            <Section title="就诊记录" hint="按时间倒序，诊断为医生原话">
              {state.records.length === 0 ? (
                <p className="text-xs text-gray-400 print:text-[10pt]">暂无就诊记录。</p>
              ) : (
                /*
                 * 6 条以内全出，超过就折。手机上十几条会把下面的
                 * 「该做但尚未做的检查」推到三屏之外 —— 而那一块
                 * 恰恰是医生开单前最该看到的。
                 * 打印时 forceOpen 打开，一页纸上是完整的。
                 */
                <Clamp
                  items={[...state.records].sort((a, b) =>
                    b.visitDate.localeCompare(a.visitDate),
                  )}
                  initial={6}
                  itemKey={(r) => r.id}
                  gap="space-y-1"
                  unit="次"
                  forceOpen={printAll}
                  render={(r) => (
                    /*
                     * 一行挤四段（日期 / 医院 / 科室 / 诊断）在窄屏上会把
                     * 诊断压成竖排的单字柱 —— 医院全名本来就长。
                     * 改成"时间地点一行、诊断另起一行"，打印出来也更好读。
                     */
                    <div className="text-xs print:text-[10pt]">
                      <div className="flex flex-wrap items-baseline gap-x-2">
                        <span className="shrink-0 whitespace-nowrap tabular-nums text-gray-500">
                          {r.visitDate}
                        </span>
                        <span className="text-gray-700">{hospitalName(r.hospitalCode)}</span>
                        {r.department ? (
                          <span className="text-gray-500">{r.department}</span>
                        ) : null}
                      </div>
                      {r.diagnosisBrief ? (
                        <p className="mt-0.5 leading-relaxed text-gray-600">{r.diagnosisBrief}</p>
                      ) : null}
                    </div>
                  )}
                />
              )}
            </Section>

            {/* 待做检查 */}
            {checkups.filter((c) => c.status === 'DUE').length > 0 ? (
              <Section title="该做但尚未做的检查" hint="依据公开指南的复查间隔推算">
                <ul className="space-y-0.5">
                  {checkups
                    .filter((c) => c.status === 'DUE')
                    .map((c) => (
                      <li key={c.name} className="text-xs text-gray-700 print:text-[10pt]">
                        <span className="font-medium text-gray-900">{c.name}</span>
                        <span className="text-gray-500">
                          {' '}
                          · 建议每 {c.intervalMonths} 个月
                          {c.lastDone ? `，上次 ${c.lastDone}` : ''}
                          {c.monthsSince !== null ? `（已 ${c.monthsSince} 个月）` : ''}
                        </span>
                      </li>
                    ))}
                </ul>
              </Section>
            ) : null}
          </div>
        </div>

        {/* 页脚：来源与免责，打印也保留 */}
        <div className="mt-3 border-t border-gray-200 pt-2 print:break-inside-avoid">
          <p className="text-3xs leading-relaxed text-gray-400 print:text-[10pt]">
            本页由患者本人使用「智诊通」整理，整理自患者上传的 {state.records.length} 份记录，
            覆盖 {hospitalCount} 家医院，未经医院核对。内容仅供医生参考，不作为诊断依据。
            如有出入请以医院原始记录为准。
          </p>
        </div>
      </div>
    </div>
  );
}

function InfoBox({
  label,
  value,
  emphasis = false,
}: {
  label: string;
  value: string;
  emphasis?: boolean;
}) {
  return (
    <div
      className={`rounded-lg border p-2 print:p-1.5 ${
        emphasis ? 'border-critical-line bg-critical-soft' : 'border-gray-200 bg-gray-50/60'
      }`}
    >
      <div
        className={`text-3xs print:text-[10pt] ${
          emphasis ? 'font-medium text-critical' : 'text-gray-400'
        }`}
      >
        {label}
      </div>
      <div className="mt-0.5 text-xs font-medium text-gray-900 print:text-[10pt]">{value}</div>
    </div>
  );
}


function Section({
  title,
  hint,
  children,
}: {
  title: string;
  hint?: string;
  children: React.ReactNode;
}) {
  return (
    <div className="mt-3 print:mt-2">
      <div className="mb-1 flex items-baseline gap-2 print:break-after-avoid">
        <span className="text-xs font-semibold text-brand-800 print:text-[10.5pt]">{title}</span>
        {hint ? <span className="text-3xs text-gray-400 print:text-[10pt]">{hint}</span> : null}
      </div>
      {children}
    </div>
  );
}
