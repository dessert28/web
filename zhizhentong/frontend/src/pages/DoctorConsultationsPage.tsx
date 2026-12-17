/* ------------------------------------------------------------------
 * 医生工作台 · 在线咨询
 *
 * 课程演示口径：医生端可查看全部咨询（不按医生资料绑定强过滤），
 * 支持状态/关键词筛选、查看消息、回复与关闭会话。
 * 关闭后患者与医生都无法继续发消息；权限真门禁在后端。
 * ------------------------------------------------------------------ */

import { useEffect, useState, type FormEvent } from 'react';
import { failureMessage } from '../lib/api';
import {
  closeConsultation,
  getDoctorConsultation,
  listDoctorConsultations,
  sendDoctorMessage,
  type ConsultationDetailView,
  type ConsultationMessageView,
  type ConsultationView,
} from '../lib/api-doctor';
import { DoctorShell } from '../components/doctor/DoctorShell';
import { Button } from '../components/ui/Button';
import { Callout } from '../components/ui/Callout';
import { Card } from '../components/ui/Card';
import { SectionTitle } from '../components/ui/SectionTitle';

const PAGE_SIZE = 20;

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

export default function DoctorConsultationsPage() {
  const [status, setStatus] = useState('');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);

  const [consultations, setConsultations] = useState<ConsultationView[]>([]);
  const [total, setTotal] = useState(0);
  const [listLoading, setListLoading] = useState(true);
  const [listError, setListError] = useState<string | null>(null);
  const [listReloadKey, setListReloadKey] = useState(0);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<ConsultationDetailView | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);
  const [detailReloadKey, setDetailReloadKey] = useState(0);

  const [reply, setReply] = useState('');
  const [sending, setSending] = useState(false);
  const [replyError, setReplyError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [closing, setClosing] = useState(false);

  useEffect(() => {
    let alive = true;
    setListLoading(true);
    setListError(null);
    void (async () => {
      const r = await listDoctorConsultations({
        status: status || undefined,
        keyword: keyword || undefined,
        page,
        size: PAGE_SIZE,
      });
      if (!alive) return;
      if (r.ok) {
        setConsultations(r.data.records);
        setTotal(r.data.total);
      } else {
        setConsultations([]);
        setTotal(0);
        setListError(failureMessage(r.failure));
      }
      setListLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [status, keyword, page, listReloadKey]);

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
      const r = await getDoctorConsultation(id);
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

  function applySearch(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setPage(1);
    setKeyword(keywordInput.trim());
  }

  function selectConsultation(id: number) {
    setSelectedId(id);
    setReply('');
    setReplyError(null);
    setActionError(null);
  }

  async function handleReply(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (selectedId == null) return;
    setReplyError(null);
    const content = reply.trim();
    if (!content) {
      setReplyError('请输入回复内容');
      return;
    }
    if (content.length > 2000) {
      setReplyError('回复内容不能超过 2000 个字符');
      return;
    }

    setSending(true);
    const r = await sendDoctorMessage(selectedId, content);
    setSending(false);
    if (!r.ok) {
      setReplyError(failureMessage(r.failure));
      return;
    }
    setReply('');
    setDetailReloadKey((k) => k + 1);
    setListReloadKey((k) => k + 1);
  }

  async function handleClose() {
    if (selectedId == null) return;
    const yes = window.confirm('确定关闭这个咨询会话吗？关闭后双方都无法继续发送消息。');
    if (!yes) return;
    setActionError(null);
    setClosing(true);
    const r = await closeConsultation(selectedId);
    setClosing(false);
    if (!r.ok) {
      setActionError(failureMessage(r.failure));
      return;
    }
    setDetailReloadKey((k) => k + 1);
    setListReloadKey((k) => k + 1);
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const activeStatus = detail && detail.id === selectedId ? detail.status : null;

  return (
    <DoctorShell
      title="在线咨询"
      subtitle="查看患者咨询、回复消息或关闭会话。回复仅作参考，不替代面诊。"
    >
      <div className="md:grid md:grid-cols-[340px_1fr] md:items-start md:gap-4">
        {/* ---------------- 左栏：筛选 + 会话列表 ---------------- */}
        <div className="md:sticky md:top-4">
          <Card pad="sm" className="mb-3">
            <form onSubmit={applySearch} className="space-y-2">
              <div className="flex gap-2">
                <input
                  type="search"
                  value={keywordInput}
                  onChange={(e) => setKeywordInput(e.target.value)}
                  placeholder="搜标题或症状关键词"
                  aria-label="搜索咨询标题或症状"
                  className="h-9 min-w-0 flex-1 rounded-lg border border-gray-200 bg-surface px-3 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
                />
                <Button type="submit" size="sm" variant="secondary">
                  搜索
                </Button>
              </div>
              <select
                value={status}
                aria-label="按状态筛选咨询"
                onChange={(e) => {
                  setPage(1);
                  setStatus(e.target.value);
                }}
                className="h-9 w-full rounded-lg border border-gray-200 bg-surface px-2 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
              >
                <option value="">全部状态</option>
                <option value="OPEN">进行中</option>
                <option value="CLOSED">已关闭</option>
              </select>
            </form>
          </Card>

          <SectionTitle count={listLoading ? '读取中' : `${total} 条`}>咨询列表</SectionTitle>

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
              {[0, 1, 2].map((i) => (
                <div key={i} className="h-[84px] animate-pulse rounded-2xl bg-gray-100" />
              ))}
            </div>
          ) : consultations.length === 0 ? (
            <Card tone="muted">
              <p className="text-sm text-gray-500">
                {status || keyword ? '没有符合筛选条件的咨询。' : '还没有患者发起咨询。'}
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
                        'w-full rounded-2xl border bg-surface px-3 py-2.5 text-left shadow-card transition-colors ' +
                        (selected
                          ? 'border-brand-300 bg-brand-50/50'
                          : 'border-gray-200 hover:border-brand-200')
                      }
                    >
                      <div className="flex flex-wrap items-center gap-1.5">
                        <span className="min-w-0 flex-1 truncate text-sm font-medium text-gray-900">
                          {c.title}
                        </span>
                        <span className={`rounded border px-1.5 py-0.5 text-2xs ${st.cls}`}>
                          {st.label}
                        </span>
                      </div>
                      <div className="mt-0.5 text-xs text-gray-500">
                        {c.patientName} → {c.doctorName} · {c.messageCount} 条消息
                      </div>
                      {c.lastMessage ? (
                        <div className="mt-1 line-clamp-2 text-xs leading-relaxed text-gray-600">
                          {c.lastMessage}
                        </div>
                      ) : null}
                      <div className="mt-1 text-2xs tabular-nums text-gray-400">
                        更新于 {formatTime(c.updatedAt)}
                      </div>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}

          {!listLoading && !listError && total > PAGE_SIZE ? (
            <div className="mt-2 flex items-center justify-between gap-2 px-1">
              <span className="text-2xs tabular-nums text-gray-400">
                第 {page} / {totalPages} 页 · 共 {total} 条
              </span>
              <div className="flex shrink-0 gap-1.5">
                <button
                  type="button"
                  disabled={page <= 1}
                  onClick={() => setPage((p) => p - 1)}
                  className="rounded-lg border border-gray-200 bg-surface px-2.5 py-1 text-xs text-gray-700 transition-colors hover:border-gray-400 disabled:cursor-not-allowed disabled:opacity-40"
                >
                  上一页
                </button>
                <button
                  type="button"
                  disabled={page >= totalPages}
                  onClick={() => setPage((p) => p + 1)}
                  className="rounded-lg border border-gray-200 bg-surface px-2.5 py-1 text-xs text-gray-700 transition-colors hover:border-gray-400 disabled:cursor-not-allowed disabled:opacity-40"
                >
                  下一页
                </button>
              </div>
            </div>
          ) : null}
        </div>

        {/* ---------------- 右栏（移动端在列表下方）：会话详情 ---------------- */}
        <div className="mt-4 md:mt-0">
          {selectedId == null ? (
            <Card tone="muted" pad="lg">
              <p className="text-sm text-gray-500">
                从左侧选择一条咨询，查看消息并回复。
              </p>
              <p className="mt-1.5 text-2xs leading-relaxed text-gray-400">
                医生端可查看全部演示咨询；回复内容不会替代线下面诊。
              </p>
            </Card>
          ) : detailLoading ? (
            <Card pad="lg">
              <div className="py-10 text-center text-xs text-gray-400">正在载入会话…</div>
            </Card>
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
            <Card pad="lg">
              <div className="flex flex-wrap items-start gap-2 border-b border-gray-100 pb-3">
                <div className="min-w-0 flex-1">
                  <h2 className="text-base font-semibold text-gray-900">{detail.title}</h2>
                  <p className="mt-1 text-xs text-gray-500">
                    患者：{detail.patientName} · 医生：{detail.doctorName} · 创建于{' '}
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

              {actionError ? (
                <Callout tone="critical" dense className="mt-2">
                  {actionError}
                </Callout>
              ) : null}

              <ul className="mt-3 max-h-[380px] space-y-2 overflow-y-auto rounded-xl bg-gray-50/70 p-3">
                {detail.messages.length === 0 ? (
                  <li className="py-6 text-center text-xs text-gray-400">还没有消息。</li>
                ) : (
                  detail.messages.map((m) => <MessageBubble key={m.id} message={m} />)
                )}
              </ul>

              {activeStatus === 'OPEN' ? (
                <>
                  <form onSubmit={(e) => void handleReply(e)} className="mt-3 space-y-2">
                    <label htmlFor="doctor-reply" className="block text-xs text-gray-500">
                      回复患者
                    </label>
                    <textarea
                      id="doctor-reply"
                      value={reply}
                      onChange={(e) => setReply(e.target.value)}
                      rows={2}
                      maxLength={2000}
                      placeholder="输入回复内容…"
                      className="w-full rounded-lg border border-gray-200 bg-surface px-3 py-2 text-sm text-gray-900 outline-none focus:border-brand-400 focus:ring-2 focus:ring-brand-100"
                    />
                    {replyError ? (
                      <Callout tone="critical" dense>
                        {replyError}
                      </Callout>
                    ) : null}
                    <div className="flex flex-wrap items-center gap-2">
                      <Button type="submit" size="sm" disabled={sending || !reply.trim()}>
                        {sending ? '发送中…' : '发送回复'}
                      </Button>
                      <Button
                        size="sm"
                        variant="danger"
                        onClick={() => void handleClose()}
                        disabled={closing || sending}
                      >
                        {closing ? '关闭中…' : '关闭会话'}
                      </Button>
                    </div>
                  </form>
                </>
              ) : (
                <Callout tone="neutral" dense className="mt-3">
                  该会话已关闭，双方都无法继续发送消息。
                </Callout>
              )}
            </Card>
          ) : null}
        </div>
      </div>
    </DoctorShell>
  );
}

function MessageBubble({ message }: { message: ConsultationMessageView }) {
  const fromPatient = message.senderRole === 'PATIENT';
  return (
    <li className={fromPatient ? 'flex justify-start' : 'flex justify-end'}>
      <div
        className={
          'max-w-[85%] rounded-xl border px-3 py-2 text-xs leading-relaxed shadow-card ' +
          (fromPatient
            ? 'border-gray-200 bg-surface text-gray-800'
            : 'border-brand-200 bg-brand-50 text-gray-900')
        }
      >
        <div className="mb-0.5 flex flex-wrap items-center gap-x-1.5 text-2xs text-gray-400">
          <span>
            {roleLabel(message.senderRole)} · {message.senderName}
          </span>
          <span className="tabular-nums">{formatTime(message.createdAt)}</span>
        </div>
        <div className="whitespace-pre-wrap break-words">{message.content}</div>
      </div>
    </li>
  );
}
