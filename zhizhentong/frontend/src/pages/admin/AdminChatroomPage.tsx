/* ------------------------------------------------------------------
 * 院内聊天室管理
 *
 * 管理员按院区 / 关键词查看患者与院方在聊天室里的消息，
 * 对不合规内容做逻辑删除（保留数据用于追溯）。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import { AdminField, AdminShell, adminFieldClass } from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import {
  failureMessage,
  hospitalName,
  loadHospitalCatalog,
  type HospitalCatalogEntry,
  type PageData,
} from '../../lib/api';
import {
  deleteAdminChatMessage,
  listAdminChatMessages,
  type ChatMessage,
} from '../../lib/api-patient';

const PAGE_SIZE = 20;

const ROLE_LABELS: Record<string, string> = {
  PATIENT: '患者',
  DOCTOR: '医生',
  ADMIN: '管理员',
};

export default function AdminChatroomPage() {
  const [catalog, setCatalog] = useState<HospitalCatalogEntry[]>([]);
  const [catalogError, setCatalogError] = useState<string | null>(null);

  const [hospitalCode, setHospitalCode] = useState('');
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<ChatMessage> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await loadHospitalCatalog();
      if (!alive) return;
      if (r.ok) setCatalog(r.data);
      else setCatalogError(failureMessage(r.failure));
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    void (async () => {
      const r = await listAdminChatMessages({
        hospitalCode: hospitalCode || undefined,
        keyword: query || undefined,
        page,
        size: PAGE_SIZE,
      });
      if (!alive) return;
      if (r.ok) {
        setData(r.data);
      } else {
        setData(null);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [hospitalCode, query, page, reloadKey]);

  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  async function remove(m: ChatMessage) {
    const yes = window.confirm(
      `确定删除 ${m.senderName || '该用户'} 的这条消息吗？删除后患者端聊天室将不再显示。`,
    );
    if (!yes) return;
    const r = await deleteAdminChatMessage(m.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    setReloadKey((k) => k + 1);
  }

  return (
    <AdminShell title="院内聊天室" subtitle="查看并管理各院区聊天室消息，不合规内容可删除">
      {catalogError ? (
        <Callout tone="critical" dense className="mb-3" title="院区目录没取到">
          {catalogError}
        </Callout>
      ) : null}

      <Card className="mb-3">
        <form
          className="grid gap-2.5 sm:grid-cols-3"
          onSubmit={(e) => {
            e.preventDefault();
            setPage(1);
            setQuery(keyword.trim());
          }}
        >
          <AdminField label="院区">
            <select
              className={adminFieldClass}
              value={hospitalCode}
              onChange={(e) => {
                setHospitalCode(e.target.value);
                setPage(1);
              }}
            >
              <option value="">全部院区</option>
              {catalog.map((h) => (
                <option key={h.code} value={h.code}>
                  {h.name}
                </option>
              ))}
            </select>
          </AdminField>

          <AdminField label="关键词" hint="匹配消息内容或发送人">
            <input
              className={adminFieldClass}
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="例如 抽血"
            />
          </AdminField>

          <div className="flex items-end gap-2">
            <Button type="submit" size="sm">
              查询
            </Button>
            <Button
              type="button"
              size="sm"
              variant="ghost"
              onClick={() => {
                setHospitalCode('');
                setKeyword('');
                setQuery('');
                setPage(1);
              }}
            >
              重置
            </Button>
          </div>
        </form>
      </Card>

      {error ? (
        <Callout tone="critical" dense title="消息列表没取到" className="mb-2">
          {error}
        </Callout>
      ) : null}

      {loading ? (
        <div className="py-16 text-center text-xs text-gray-400">载入中…</div>
      ) : records.length === 0 ? (
        <Card>
          <div className="py-10 text-center">
            <div className="text-sm text-gray-600">没有符合条件的聊天消息</div>
            <div className="mt-1 text-xs text-gray-400">调整院区或关键词后再试</div>
          </div>
        </Card>
      ) : (
        <ul className="space-y-2">
          {records.map((m) => {
            const roleText = m.senderRole
              ? ROLE_LABELS[m.senderRole.toUpperCase()] ?? m.senderRole
              : '';
            return (
              <li key={m.id}>
                <Card pad="sm">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-sm font-medium text-gray-900">
                      {m.senderName || '未知用户'}
                    </span>
                    {roleText ? (
                      <span className="rounded bg-gray-100 px-1.5 py-0.5 text-2xs text-gray-600">
                        {roleText}
                      </span>
                    ) : null}
                    <span className="rounded border border-appt-line bg-appt-soft px-1.5 py-0.5 text-2xs text-appt">
                      {m.hospitalCode ? hospitalName(m.hospitalCode) : m.hospitalCode}
                    </span>
                    <span className="ml-auto text-2xs tabular-nums text-gray-400">
                      {(m.createdAt ?? '').slice(0, 16).replace('T', ' ')}
                    </span>
                  </div>
                  <p className="mt-1.5 whitespace-pre-wrap break-words text-sm leading-relaxed text-gray-700">
                    {m.content}
                  </p>
                  <div className="mt-2">
                    <Button size="sm" variant="danger" onClick={() => void remove(m)}>
                      删除
                    </Button>
                  </div>
                </Card>
              </li>
            );
          })}
        </ul>
      )}

      {!loading && total > 0 ? (
        <div className="mt-4 flex items-center justify-between text-xs text-gray-500">
          <span className="tabular-nums">
            共 {total} 条 · 第 {page} / {totalPages} 页
          </span>
          <div className="flex gap-1.5">
            <Button
              size="sm"
              variant="secondary"
              disabled={page <= 1}
              onClick={() => setPage((p) => Math.max(1, p - 1))}
            >
              上一页
            </Button>
            <Button
              size="sm"
              variant="secondary"
              disabled={page >= totalPages}
              onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
            >
              下一页
            </Button>
          </div>
        </div>
      ) : null}
    </AdminShell>
  );
}
