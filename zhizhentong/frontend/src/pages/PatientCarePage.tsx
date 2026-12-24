/* ------------------------------------------------------------------
 * 随访与消息 —— 患者查看医生开的随访计划与消息
 *
 * 随访由医生在接诊窗口内创建，患者只能标记完成；消息只允许回复与
 * 自己有接诊关系的医生（后端校验）。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useMemo, useState } from 'react';
import { PageHeader } from '../components/ui/PageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Callout } from '../components/ui/Callout';
import {
  completePatientFollowUp,
  getProfile,
  listPatientCareMessages,
  listPatientFollowUps,
  replyCareMessage,
  submitFollowUpFeedback,
  type CareMessage,
  type FollowUpPlan,
} from '../lib/api';

function FollowUpFeedbackForm({
  planId,
  onDone,
}: {
  planId: number;
  onDone: () => void;
}) {
  const [symptomChange, setSymptomChange] = useState<'BETTER' | 'SAME' | 'WORSE'>('SAME');
  const [symptomNote, setSymptomNote] = useState('');
  const [adherence, setAdherence] = useState('REGULAR');
  const [medicationNote, setMedicationNote] = useState('');
  const [rechecked, setRechecked] = useState(false);
  const [recheckedDate, setRecheckedDate] = useState('');
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setSaving(true);
    setError(null);
    const r = await submitFollowUpFeedback(planId, {
      symptomChange,
      symptomNote: symptomNote.trim() || undefined,
      medicationAdherence: adherence || undefined,
      medicationNote: medicationNote.trim() || undefined,
      rechecked,
      recheckedDate: rechecked && recheckedDate ? recheckedDate : null,
      note: note.trim() || undefined,
    });
    setSaving(false);
    if (!r.ok) {
      setError('message' in r.failure ? r.failure.message : '提交失败，请稍后重试。');
      return;
    }
    onDone();
  }

  return (
    <div className="mt-2 space-y-2 rounded-lg border border-brand-100 bg-brand-50/40 p-2.5">
      <div className="grid gap-2 md:grid-cols-2">
        <label className="text-2xs text-gray-500">
          症状变化
          <select
            value={symptomChange}
            onChange={(e) => setSymptomChange(e.target.value as 'BETTER' | 'SAME' | 'WORSE')}
            className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2 text-xs outline-none focus:border-brand-400"
          >
            <option value="BETTER">较前好转</option>
            <option value="SAME">无明显变化</option>
            <option value="WORSE">较前加重</option>
          </select>
        </label>
        <label className="text-2xs text-gray-500">
          用药情况
          <select
            value={adherence}
            onChange={(e) => setAdherence(e.target.value)}
            className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2 text-xs outline-none focus:border-brand-400"
          >
            <option value="REGULAR">按医嘱规律服药</option>
            <option value="OCCASIONAL_MISSED">偶尔漏服</option>
            <option value="NOT_TAKING">未服药</option>
            <option value="NO_MEDICATION">目前未用药</option>
          </select>
        </label>
        <label className="text-2xs text-gray-500 md:col-span-2">
          症状补充说明（选填）
          <input
            value={symptomNote}
            onChange={(e) => setSymptomNote(e.target.value)}
            className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
          />
        </label>
        <label className="text-2xs text-gray-500">
          用药补充（选填）
          <input
            value={medicationNote}
            onChange={(e) => setMedicationNote(e.target.value)}
            className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
          />
        </label>
        <div className="text-2xs text-gray-500">
          <label className="flex items-center gap-2 pt-5">
            <input
              type="checkbox"
              checked={rechecked}
              onChange={(e) => setRechecked(e.target.checked)}
              className="h-4 w-4 accent-brand-600"
            />
            已按要求复查
          </label>
          {rechecked ? (
            <input
              type="date"
              value={recheckedDate}
              onChange={(e) => setRecheckedDate(e.target.value)}
              className="mt-1 h-8 w-full rounded-lg border border-gray-200 bg-surface px-2 text-xs outline-none focus:border-brand-400"
            />
          ) : null}
        </div>
        <label className="text-2xs text-gray-500 md:col-span-2">
          其他备注（选填；最近自测指标会自动附加快照）
          <input
            value={note}
            onChange={(e) => setNote(e.target.value)}
            className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
          />
        </label>
      </div>
      {error ? <p className="text-xs text-amber-700">{error}</p> : null}
      <button
        type="button"
        disabled={saving}
        onClick={() => void submit()}
        className="rounded-lg bg-action px-3 py-1.5 text-xs font-medium text-white disabled:bg-gray-300"
      >
        {saving ? '提交中…' : '提交随访结果'}
      </button>
    </div>
  );
}

export default function PatientCarePage() {
  const [followups, setFollowups] = useState<FollowUpPlan[]>([]);
  const [messages, setMessages] = useState<CareMessage[]>([]);
  const [me, setMe] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [peer, setPeer] = useState('');
  const [reply, setReply] = useState('');
  const [sending, setSending] = useState(false);
  const [feedbackFor, setFeedbackFor] = useState<number | null>(null);
  const [feedbackMsg, setFeedbackMsg] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    const [f, m, p] = await Promise.all([
      listPatientFollowUps(),
      listPatientCareMessages(),
      getProfile(),
    ]);
    if (f.ok) setFollowups(f.data);
    else setError('读取随访计划失败');
    if (m.ok) setMessages(m.data);
    if (p.ok) setMe(p.data.userId);
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const peers = useMemo(() => {
    if (me == null) return [] as number[];
    const set = new Set<number>();
    for (const m of messages) {
      if (m.senderUserId === me) set.add(m.receiverUserId);
      else if (m.receiverUserId === me) set.add(m.senderUserId);
    }
    return [...set];
  }, [messages, me]);

  useEffect(() => {
    if (!peer && peers.length > 0) setPeer(String(peers[0]));
  }, [peer, peers]);

  async function markDone(id: number) {
    const r = await completePatientFollowUp(id);
    if (!r.ok) {
      setError('message' in r.failure ? r.failure.message : '操作失败');
      return;
    }
    await load();
  }

  async function sendReply() {
    if (!peer || !reply.trim()) return;
    setSending(true);
    const r = await replyCareMessage(Number(peer), reply.trim());
    setSending(false);
    if (!r.ok) {
      setError('message' in r.failure ? r.failure.message : '发送失败');
      return;
    }
    setReply('');
    await load();
  }

  return (
    <div className="mx-auto w-full max-w-2xl space-y-5 px-4 py-6">
      <PageHeader
        title="随访与消息"
        subtitle="医生在接诊窗口内给你开的随访计划和消息；具体诊疗以医生当面意见为准。"
      />

      {error ? (
        <Callout tone="neutral" dense>
          {error}
        </Callout>
      ) : null}

      <section>
        <SectionTitle count={`${followups.length} 项`}>随访计划</SectionTitle>
        {loading ? (
          <p className="text-xs text-gray-400">读取中…</p>
        ) : followups.length === 0 ? (
          <p className="rounded-xl border border-gray-200 bg-surface p-4 text-sm text-gray-400">
            还没有随访计划。
          </p>
        ) : (
          <ul className="space-y-2">
            {followups.map((f) => (
              <li key={f.id} className="rounded-xl border border-gray-200 bg-surface p-3">
                <div className="flex flex-wrap items-baseline gap-2">
                  <span className="text-sm font-medium text-gray-900">{f.title}</span>
                  <span className="text-xs text-gray-400">
                    {f.status === 'DONE' ? '已完成' : '待完成'}
                    {f.dueDate ? ` · 截止 ${f.dueDate}` : ''}
                  </span>
                  {f.status === 'ACTIVE' ? (
                    <button
                      type="button"
                      onClick={() => void markDone(f.id)}
                      className="ml-auto rounded-lg border border-gray-300 bg-surface px-2.5 py-1 text-xs text-gray-700 hover:border-gray-400"
                    >
                      标记已完成
                    </button>
                  ) : null}
                  <button
                    type="button"
                    onClick={() => {
                      setFeedbackMsg(null);
                      setFeedbackFor(feedbackFor === f.id ? null : f.id);
                    }}
                    className={
                      'rounded-lg border border-brand-300 bg-brand-50 px-2.5 py-1 text-xs text-brand-700 ' +
                      (f.status === 'ACTIVE' ? '' : 'ml-auto')
                    }
                  >
                    {feedbackFor === f.id ? '收起回填' : '回填随访结果'}
                  </button>
                </div>
                {f.content ? (
                  <p className="mt-1 text-xs leading-relaxed text-gray-600">{f.content}</p>
                ) : null}
                {feedbackFor === f.id ? (
                  <FollowUpFeedbackForm
                    planId={f.id}
                    onDone={() => {
                      setFeedbackFor(null);
                      setFeedbackMsg('随访结果已提交，医生工作台可查看并生成摘要。');
                    }}
                  />
                ) : null}
              </li>
            ))}
          </ul>
        )}
        {feedbackMsg ? <p className="mt-2 text-xs text-green-700">{feedbackMsg}</p> : null}
      </section>

      <section>
        <SectionTitle count={`${messages.length} 条`}>医生消息</SectionTitle>
        {messages.length === 0 ? (
          <p className="rounded-xl border border-gray-200 bg-surface p-4 text-sm text-gray-400">
            还没有医生消息。
          </p>
        ) : (
          <ul className="space-y-1.5 rounded-xl border border-gray-200 bg-surface p-3">
            {messages.map((m) => (
              <li key={m.id} className="text-xs leading-relaxed text-gray-700">
                <span className="text-2xs text-gray-400">
                  {m.senderUserId === me ? '我' : '医生'} ·{' '}
                  {m.createdAt ? m.createdAt.slice(5, 16).replace('T', ' ') : ''}
                </span>
                <span className="ml-1">{m.content}</span>
              </li>
            ))}
          </ul>
        )}

        {peers.length > 0 ? (
          <div className="mt-2 flex flex-wrap gap-1.5">
            <select
              value={peer}
              onChange={(e) => setPeer(e.target.value)}
              className="h-9 rounded-lg border border-gray-200 bg-surface px-2 text-xs text-gray-700 outline-none focus:border-brand-400"
              aria-label="选择回复的医生"
            >
              {peers.map((id) => (
                <option key={id} value={String(id)}>
                  医生 #{id}
                </option>
              ))}
            </select>
            <input
              value={reply}
              onChange={(e) => setReply(e.target.value)}
              placeholder="回复医生…"
              className="h-9 min-w-0 flex-1 rounded-lg border border-gray-200 bg-surface px-2.5 text-xs text-gray-800 outline-none focus:border-brand-400"
            />
            <button
              type="button"
              disabled={sending || !reply.trim()}
              onClick={() => void sendReply()}
              className="h-9 rounded-lg bg-action px-3 text-xs font-medium text-white disabled:bg-gray-300"
            >
              {sending ? '发送中…' : '发送'}
            </button>
          </div>
        ) : null}
      </section>
    </div>
  );
}
