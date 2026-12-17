/* ------------------------------------------------------------------
 * 患者端 · 在线咨询
 *
 * 选择医生发起咨询，查看双方消息并继续发送。
 * 会话关闭后输入区禁用并明确提示原因；医生回复仅供参考，
 * 紧急情况仍应到院就诊。
 * ------------------------------------------------------------------ */

import { useEffect, useState, type FormEvent } from 'react';
import { failureMessage } from '../lib/api';
import { listDirectoryDoctors, type DirectoryDoctor } from '../lib/api-org';
import {
  createConsultation,
  getMyConsultation,
  listMyConsultations,
  sendPatientMessage,
  type ConsultationDetailView,
  type ConsultationMessageView,
  type ConsultationView,
} from '../lib/api-doctor';
import { Button } from '../components/ui/Button';
import { Callout } from '../components/ui/Callout';
import { Card } from '../components/ui/Card';
import { SectionTitle } from '../components/ui/SectionTitle';

function formatTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  return iso.slice(0, 16).replace('T', ' ');
}

function statusMeta(status: string): { label: string; cls: string } {
  if (status === 'OPEN') {
    return { label: '进行中', cls: 'border-brand-200 bg-brand-50 text-brand-700' };
  }
  if (status === 'CLOSED') {
    return { label: '已关闭', cls: 'border-gray-200 bg-gray-100 text-gray-600' };
  }
  return { label: status, cls: 'border-gray-200 bg-gray-100 text-gray-600' };
}

function roleLabel(role: string): string {
  if (role === 'DOCTOR') return '医生';
  if (role === 'ADMIN') return '管理员';
  return '患者';
}

export default function PatientConsultPage() {
  const [doctors, setDoctors] = useState<DirectoryDoctor[]>([]);
  const [doctorsLoading, setDoctorsLoading] = useState(true);
  const [doctorsError, setDoctorsError] = useState<string | null>(null);
  const [doctorsReloadKey, setDoctorsReloadKey] = useState(0);

  const [consultations, setConsultations] = useState<ConsultationView[]>([]);
  const [listLoading, setListLoading] = useState(true);
  const [listError, setListError] = useState<string | null>(null);
  const [listReloadKey, setListReloadKey] = useState(0);

  const [doctorId, setDoctorId] = useState('');
  const [title, setTitle] = useState('');
  const [symptom, setSymptom] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<ConsultationDetailView | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);
  const [detailReloadKey, setDetailReloadKey] = useState(0);

  const [reply, setReply] = useState('');
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    setDoctorsLoading(true);
    setDoctorsError(null);
    void (async () => {
      const r = await listDirectoryDoctors();
      if (!alive) return;
      if (r.ok) {
        const list = r.data;
        setDoctors(list);
        if (list.length > 0) {
          const first = list[0]!;
          setDoctorId((prev) => prev || String(first.id));
        }
      } else {
        setDoctors([]);
        setDoctorsError(failureMessage(r.failure));
      }
      setDoctorsLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [doctorsReloadKey]);

  useEffect(() => {
    let alive = true;
    setListLoading(true);
    setListError(null);
    void (async () => {
      const r = await listMyConsultations();
      if (!alive) return;
      if (r.ok) {
        setConsultations(r.data);
      } else {
        setConsultations([]);
        setListError(failureMessage(r.failure));
      }
      setListLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [listReloadKey]);

  useEffect(() => {
    if (selectedId == null) {
      setDetail(null);
      setDetailError(null);
      setDetailLoading(false);
      return;
    }
    const id = selectedId;
    let alive = true;
    setDetailLoading(true);
    setDetailError(null);
    void (async () => {
      const r = await getMyConsultation(id);
      if (!alive) return;
      if (r.ok) {
        setDetail(r.data);
      } else {
        setDetail(null);
        setDetailError(failureMessage(r.failure));
      }
      setDetailLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [selectedId, detailReloadKey]);

  async function handleCreate(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setFormError(null);
    const trimmedTitle = title.trim();
    const trimmedSymptom = symptom.trim();

    if (!doctorId) {
      setFormError('请选择医生');
      return;
    }
    if (!trimmedTitle) {
      setFormError('咨询标题不能为空');
      return;
    }
    if (trimmedTitle.length > 200) {
      setFormError('咨询标题不能超过 200 个字符');
      return;
    }
    if (!trimmedSymptom) {
      setFormError('请填写症状描述');
      return;
    }
    if (trimmedSymptom.length > 1000) {
      setFormError('症状描述不能超过 1000 个字符');
      return;
    }

    setCreating(true);
    const r = await createConsultation({
      doctorId: Number(doctorId),
      title: trimmedTitle,
      symptom: trimmedSymptom,
    });
    setCreating(false);
    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    setTitle('');
    setSymptom('');
    setReply('');
    setSendError(null);
    setListReloadKey((k) => k + 1);
    setSelectedId(r.data.id);
    setDetailReloadKey((k) => k + 1);
  }

  async function handleSend(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (selectedId == null) return;
    setSendError(null);
    const content = reply.trim();
    if (!content) {
      setSendError('请输入消息内容');
      return;
    }
    if (content.length > 2000) {
      setSendError('消息内容不能超过 2000 个字符');
      return;
    }

    setSending(true);
    const r = await sendPatientMessage(selectedId, content);
    setSending(false);
    if (!r.ok) {
      setSendError(failureMessage(r.failure));
      return;
    }
    setReply('');
    setDetailReloadKey((k) => k + 1);
    setListReloadKey((k) => k + 1);
  }

  function selectConsultation(id: number) {
    setSelectedId(id);
    setReply('');
    setSendError(null);
  }

  const detailOpen = selectedId != null;

  return (
    <div className="space-y-4">
      <header>
        <h1 className="text-xl font-semibold tracking-tight text-gray-900">在线咨询</h1>
        <p className="mt-1.5 text-sm leading-relaxed text-gray-500">
          选择医生发起咨询，查看双方消息记录。医生回复仅作参考，如症状加重请及时到院就诊。
        </p>
      </header>

      <Card>
        <SectionTitle>发起新咨询</SectionTitle>
        <form onSubmit={(e) => void handleCreate(e)} className="space-y-2.5">
          <div>
            <label htmlFor="consult-doctor" className="block text-xs text-gray-500">
              选择医生
            </label>
            {doctorsLoading ? (
              <div className="mt-1 text-xs text-gray-400">正在载入医生列表…</div>
            ) : doctorsError ? (
              <Callout
                tone="neutral"
                dense
                className="mt-1"
                title="读不到医生列表"
                action={
                  <button
                    type="button"
                    onClick={() => setDoctorsReloadKey((k) => k + 1)}
                    className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-700 hover:border-gray-400"
                  >
                    重试
                  </button>
                }
              >
                <span className="text-xs">{doctorsError}</span>
              </Callout>
            ) : doctors.length === 0 ? (
              <div className="mt-1 text-xs text-gray-400">暂无可选医生。</div>
            ) : (
              <select
                id="consult-doctor"
                value={doctorId}
                onChange={(e) => setDoctorId(e.target.value)}
                className="mt-1 h-10 w-full rounded-lg border border-gray-200 bg-surface px-3 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
              >
                <option value="">请选择医生</option>
                {doctors.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                    {d.title ? ` · ${d.title}` : ''}
                    {d.departmentName ? ` · ${d.departmentName}` : ''}
                    {d.hospitalName ? `（${d.hospitalName}）` : ''}
                  </option>
                ))}
              </select>
            )}
          </div>

          <div>
            <label htmlFor="consult-title" className="block text-xs text-gray-500">
              咨询标题
            </label>
            <input
              id="consult-title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              maxLength={200}
              placeholder="例如：血糖控制咨询"
              className="mt-1 h-10 w-full rounded-lg border border-gray-200 bg-surface px-3 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
            />
          </div>

          <div>
            <label htmlFor="consult-symptom" className="block text-xs text-gray-500">
              症状描述
            </label>
            <textarea
              id="consult-symptom"
              value={symptom}
              onChange={(e) => setSymptom(e.target.value)}
              rows={3}
              maxLength={1000}
              placeholder="描述目前症状、持续时间、用药情况等"
              className="mt-1 w-full rounded-lg border border-gray-200 bg-surface px-3 py-2 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
            />
          </div>

          {formError ? (
            <Callout tone="critical" dense>
              {formError}
            </Callout>
          ) : null}

          <Button type="submit" disabled={creating}>
            {creating ? '提交中…' : '提交咨询'}
          </Button>
        </form>
      </Card>

      <section>
        <SectionTitle count={listLoading ? '读取中' : `${consultations.length} 条`}>
          我的咨询
        </SectionTitle>

        {listError ? (
          <Callout
            tone="neutral"
            dense
            className="mb-2"
            title="读不到咨询列表"
            action={
              <button
                type="button"
                onClick={() => setListReloadKey((k) => k + 1)}
                className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-700 hover:border-gray-400"
              >
                重试
              </button>
            }
          >
            <span className="text-xs">{listError}</span>
          </Callout>
        ) : null}

        {listLoading ? (
          <div className="space-y-2">
            {[0, 1].map((i) => (
              <div key={i} className="h-20 animate-pulse rounded-2xl bg-gray-100" />
            ))}
          </div>
        ) : consultations.length === 0 ? (
          <Card tone="muted">
            <p className="text-sm text-gray-500">
              {listError ? '暂时读不到咨询记录。' : '还没有咨询记录，先在上方选择医生发起一条。'}
            </p>
          </Card>
        ) : (
          <ul className="space-y-2">
            {consultations.map((c) => {
              const st = statusMeta(c.status);
              const selected = c.id === selectedId;
              return (
                <li key={c.id}>
                  <button
                    type="button"
                    onClick={() => selectConsultation(c.id)}
                    aria-pressed={selected}
                    className={
                      'w-full rounded-2xl border bg-surface px-3.5 py-3 text-left shadow-card transition-colors ' +
                      (selected
                        ? 'border-brand-300 bg-brand-50/40'
                        : 'border-gray-200 hover:border-brand-200')
                    }
                  >
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="text-sm font-medium text-gray-900">{c.title}</span>
                      <span className={`rounded border px-1.5 py-0.5 text-2xs ${st.cls}`}>
                        {st.label}
                      </span>
                      <span className="ml-auto text-2xs tabular-nums text-gray-400">
                        {formatTime(c.updatedAt)}
                      </span>
                    </div>
                    <div className="mt-1 text-xs text-gray-500">
                      医生：{c.doctorName} · {c.messageCount} 条消息
                    </div>
                    {c.lastMessage ? (
                      <div className="mt-1 line-clamp-2 text-xs leading-relaxed text-gray-600">
                        {c.lastMessage}
                      </div>
                    ) : null}
                  </button>
                </li>
              );
            })}
          </ul>
        )}
      </section>

      {detailOpen ? (
        <Card>
          {detailLoading ? (
            <div className="py-8 text-center text-xs text-gray-400">正在载入会话…</div>
          ) : detailError ? (
            <Callout
              tone="neutral"
              title="读不到这条会话"
              action={
                <button
                  type="button"
                  onClick={() => setDetailReloadKey((k) => k + 1)}
                  className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-700 hover:border-gray-400"
                >
                  重试
                </button>
              }
            >
              <span className="text-xs">{detailError}</span>
            </Callout>
          ) : detail && detail.id === selectedId ? (
            <>
              <div className="flex flex-wrap items-start gap-2">
                <div className="min-w-0 flex-1">
                  <SectionTitle>{detail.title}</SectionTitle>
                  <p className="text-xs text-gray-500">
                    医生：{detail.doctorName} · 患者：{detail.patientName} · 创建于{' '}
                    {formatTime(detail.createdAt)}
                  </p>
                  {detail.symptom ? (
                    <p className="mt-1 text-xs leading-relaxed text-gray-600">
                      症状：{detail.symptom}
                    </p>
                  ) : null}
                </div>
                <span
                  className={`rounded border px-1.5 py-0.5 text-2xs ${statusMeta(detail.status).cls}`}
                >
                  {statusMeta(detail.status).label}
                </span>
              </div>

              <ul className="mt-3 max-h-[420px] space-y-2 overflow-y-auto rounded-xl bg-gray-50/70 p-3">
                {detail.messages.length === 0 ? (
                  <li className="py-6 text-center text-xs text-gray-400">还没有消息。</li>
                ) : (
                  detail.messages.map((m) => (
                    <MessageBubble key={m.id} message={m} />
                  ))
                )}
              </ul>

              {detail.status === 'OPEN' ? (
                <form onSubmit={(e) => void handleSend(e)} className="mt-3 space-y-2">
                  <label htmlFor="patient-reply" className="block text-xs text-gray-500">
                    发送消息
                  </label>
                  <textarea
                    id="patient-reply"
                    value={reply}
                    onChange={(e) => setReply(e.target.value)}
                    rows={2}
                    maxLength={2000}
                    placeholder="输入想告诉医生的内容…"
                    className="w-full rounded-lg border border-gray-200 bg-surface px-3 py-2 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
                  />
                  {sendError ? (
                    <Callout tone="critical" dense>
                      {sendError}
                    </Callout>
                  ) : null}
                  <Button type="submit" size="sm" disabled={sending || !reply.trim()}>
                    {sending ? '发送中…' : '发送'}
                  </Button>
                </form>
              ) : (
                <Callout tone="neutral" dense className="mt-3">
                  该咨询已关闭，无法继续发送消息。
                </Callout>
              )}
            </>
          ) : null}
        </Card>
      ) : null}
    </div>
  );
}

function MessageBubble({ message }: { message: ConsultationMessageView }) {
  const mine = message.senderRole === 'PATIENT';
  return (
    <li className={mine ? 'flex justify-end' : 'flex justify-start'}>
      <div
        className={
          'max-w-[85%] rounded-xl px-3 py-2 text-xs leading-relaxed shadow-card ' +
          (mine
            ? 'bg-brand-600 text-white'
            : 'border border-gray-200 bg-surface text-gray-800')
        }
      >
        <div
          className={
            'mb-0.5 flex flex-wrap items-center gap-x-1.5 text-2xs ' +
            (mine ? 'text-white/80' : 'text-gray-400')
          }
        >
          <span>
            {mine ? '我' : `${roleLabel(message.senderRole)} · ${message.senderName}`}
          </span>
          <span className="tabular-nums">{formatTime(message.createdAt)}</span>
        </div>
        <div className="whitespace-pre-wrap break-words">{message.content}</div>
      </div>
    </li>
  );
}
