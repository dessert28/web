/* ------------------------------------------------------------------
 * 患者端 · 我的预约与就医评价
 *
 * 个人中心的预约记录与评价入口：
 *   · 列出当前就诊人的预约（取消的也展示，便于对照历史）
 *   · 未取消且尚未评价的预约可以打 1–5 星并填写评价
 *   · 已评价的预约直接展示我的评价
 *
 * 评价只用于就诊体验反馈，不参与分诊或医生判断；写入前由调用方确认登录态，
 * 真正的权限校验在后端 /api/patient/evaluations。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { PageHeader } from '../components/ui/PageHeader';
import { Card } from '../components/ui/Card';
import { Callout } from '../components/ui/Callout';
import { Button } from '../components/ui/Button';
import { SectionTitle } from '../components/ui/SectionTitle';
import {
  ensureLogin,
  failureMessage,
  getBookings,
  hospitalName,
  loadHospitalCatalog,
  type BackendFailure,
  type BookingOrder,
} from '../lib/api';
import { createEvaluation, listMyEvaluations, type Evaluation } from '../lib/api-patient';

const STATUS_LABEL: Record<string, string> = {
  CREATED: '待确认',
  CONFIRMED: '已确认',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
};

const STATUS_TONE: Record<string, string> = {
  CREATED: 'bg-alert-soft text-alert',
  CONFIRMED: 'bg-appt-soft text-appt',
  COMPLETED: 'bg-brand-50 text-brand-700',
  CANCELLED: 'bg-gray-100 text-gray-500',
};

interface Draft {
  rating: number;
  content: string;
}

export default function PatientEvaluationsPage() {
  const [bookings, setBookings] = useState<BookingOrder[]>([]);
  const [evaluations, setEvaluations] = useState<Evaluation[]>([]);
  const [loading, setLoading] = useState(true);
  const [failure, setFailure] = useState<BackendFailure | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [drafts, setDrafts] = useState<Record<number, Draft>>({});
  const [errors, setErrors] = useState<Record<number, string>>({});
  const [submittingId, setSubmittingId] = useState<number | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setFailure(null);
    let [bk, ev] = await Promise.all([
      getBookings(),
      listMyEvaluations(),
      loadHospitalCatalog(),
    ]);

    const unauthorized =
      (!bk.ok && bk.failure.kind === 'unauthorized') ||
      (!ev.ok && ev.failure.kind === 'unauthorized');
    if (unauthorized) {
      const re = await ensureLogin();
      if (re.ok) {
        [bk, ev] = await Promise.all([
          getBookings(),
          listMyEvaluations(),
          loadHospitalCatalog(),
        ]);
      }
    }

    if (!bk.ok || !ev.ok) {
      setFailure((!bk.ok && bk.failure) || (!ev.ok && ev.failure) || null);
      setBookings(bk.ok ? bk.data : []);
      setEvaluations(ev.ok ? ev.data : []);
    } else {
      setBookings(bk.data);
      setEvaluations(ev.data);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load, reloadKey]);

  async function submit(bookingId: number) {
    const draft = drafts[bookingId] ?? { rating: 0, content: '' };
    if (draft.rating < 1) {
      setErrors((prev) => ({ ...prev, [bookingId]: '请先选择 1–5 星评分' }));
      return;
    }
    setErrors((prev) => {
      const next = { ...prev };
      delete next[bookingId];
      return next;
    });
    setSubmittingId(bookingId);
    const r = await createEvaluation({
      bookingId,
      rating: draft.rating,
      content: draft.content.trim() || undefined,
    });
    setSubmittingId(null);
    if (!r.ok) {
      setErrors((prev) => ({ ...prev, [bookingId]: failureMessage(r.failure) }));
      return;
    }
    setNotice('评价已提交，感谢你的反馈。');
    setDrafts((prev) => ({ ...prev, [bookingId]: { rating: 0, content: '' } }));
    setReloadKey((k) => k + 1);
  }

  const visibleBookings = [...bookings].sort((a, b) =>
    (b.visitTime ?? '').localeCompare(a.visitTime ?? ''),
  );

  return (
    <div className="pb-4">
      <PageHeader
        eyebrow="我的"
        title="我的预约与就医评价"
        subtitle="查看预约记录，为已完成的就诊留下体验反馈；评价不影响医生诊断。"
        action={
          <Link
            to="/booking"
            className="inline-flex h-9 items-center rounded-lg border border-gray-200 bg-surface px-3 text-xs font-medium text-gray-700 transition-colors hover:border-brand-300 hover:text-brand-700"
          >
            去挂号
          </Link>
        }
      />

      {notice ? (
        <Callout tone="neutral" dense className="mt-3">
          {notice}
        </Callout>
      ) : null}

      {loading ? (
        <Card className="mt-4">
          <div className="py-10 text-center text-xs text-gray-400">载入中…</div>
        </Card>
      ) : failure && visibleBookings.length === 0 ? (
        <Callout
          tone="neutral"
          title="预约或评价没取到"
          className="mt-4"
          action={
            <Button variant="secondary" size="sm" onClick={() => void load()}>
              重试
            </Button>
          }
        >
          {failureMessage(failure)}
        </Callout>
      ) : visibleBookings.length === 0 ? (
        <Card className="mt-4">
          <div className="py-10 text-center text-sm text-gray-500">
            还没有预约记录。挂号后可以在这里查看预约并进行就医评价。
          </div>
        </Card>
      ) : (
        <div className="mt-3 space-y-3">
          <SectionTitle count={`${visibleBookings.length} 条`}>我的预约</SectionTitle>
          {visibleBookings.map((b) => {
            const evaluation = evaluations.find((e) => e.bookingId === b.id);
            const canEvaluate = b.status !== 'CANCELLED' && !evaluation;
            const draft = drafts[b.id] ?? { rating: 0, content: '' };
            return (
              <Card key={b.id} pad="md">
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="text-sm font-semibold text-gray-900">
                    {hospitalName(b.hospitalCode)}
                  </span>
                  <span className="rounded bg-gray-100 px-1.5 py-0.5 text-2xs text-gray-600">
                    {b.department || '科室未记录'}
                  </span>
                  <span
                    className={`rounded px-1.5 py-0.5 text-2xs ${
                      STATUS_TONE[b.status] ?? 'bg-gray-100 text-gray-500'
                    }`}
                  >
                    {STATUS_LABEL[b.status] ?? b.status}
                  </span>
                  <span className="ml-auto text-2xs tabular-nums text-gray-400">
                    {(b.visitTime ?? '').slice(0, 16).replace('T', ' ')}
                  </span>
                </div>

                {evaluation ? (
                  <div className="mt-3 rounded-xl border border-brand-200 bg-brand-50/60 px-3 py-2">
                    <div className="flex flex-wrap items-center gap-1.5 text-xs">
                      <span className="font-medium text-brand-800">我的评价</span>
                      <span
                        className="tracking-wide text-alert"
                        aria-label={`${evaluation.rating} 星`}
                      >
                        {'★'.repeat(evaluation.rating)}
                        {'☆'.repeat(Math.max(0, 5 - evaluation.rating))}
                      </span>
                    </div>
                    {evaluation.content ? (
                      <p className="mt-1 whitespace-pre-wrap break-words text-xs leading-relaxed text-gray-700">
                        {evaluation.content}
                      </p>
                    ) : null}
                  </div>
                ) : null}

                {canEvaluate ? (
                  <div className="mt-3 rounded-xl bg-gray-50/80 p-3">
                    <div className="flex flex-wrap items-center gap-1">
                      <span className="text-xs text-gray-600">为这次就诊评分：</span>
                      {[1, 2, 3, 4, 5].map((star) => (
                        <button
                          key={star}
                          type="button"
                          aria-label={`${star} 星`}
                          aria-pressed={draft.rating === star}
                          onClick={() =>
                            setDrafts((prev) => ({
                              ...prev,
                              [b.id]: { ...draft, rating: star },
                            }))
                          }
                          className={
                            'px-0.5 text-xl leading-none transition-colors ' +
                            (star <= draft.rating
                              ? 'text-alert'
                              : 'text-gray-300 hover:text-alert')
                          }
                        >
                          ★
                        </button>
                      ))}
                    </div>
                    <label htmlFor={`evaluation-${b.id}`} className="sr-only">
                      评价内容
                    </label>
                    <textarea
                      id={`evaluation-${b.id}`}
                      rows={2}
                      maxLength={1000}
                      value={draft.content}
                      onChange={(e) =>
                        setDrafts((prev) => ({
                          ...prev,
                          [b.id]: { ...draft, content: e.target.value },
                        }))
                      }
                      placeholder="说说就诊体验（选填）"
                      className="mt-2 w-full rounded-lg border border-gray-200 bg-surface px-2.5 py-1.5 text-xs leading-relaxed text-gray-800 outline-none transition-colors placeholder:text-gray-400 focus:border-brand-300"
                    />
                    {errors[b.id] ? (
                      <div className="mt-1.5 text-2xs text-critical">{errors[b.id]}</div>
                    ) : null}
                    <div className="mt-2 flex justify-end">
                      <Button
                        size="sm"
                        disabled={submittingId === b.id}
                        onClick={() => void submit(b.id)}
                      >
                        {submittingId === b.id ? '提交中…' : '提交评价'}
                      </Button>
                    </div>
                  </div>
                ) : null}
              </Card>
            );
          })}
        </div>
      )}
    </div>
  );
}
