/* ------------------------------------------------------------------
 * 周报管理
 *
 * 状态只允许 DRAFT / SUBMITTED / PUBLISHED；
 * 只有 PUBLISHED 会出现在公开的 /api/weekly-reports 接口里。
 * 结束日期不能早于开始日期，前端先拦一道，后端再做一次校验。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import {
  AdminField,
  AdminShell,
  adminFieldClass,
  adminTextareaClass,
} from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import { SectionTitle } from '../../components/ui/SectionTitle';
import { listAdminHospitals, type AdminHospital } from '../../lib/api';
import {
  createAdminWeeklyReport,
  deleteAdminWeeklyReport,
  failureMessage,
  listAdminWeeklyReports,
  updateAdminWeeklyReport,
  type AdminWeeklyReport,
  type PageData,
} from '../../lib/api-admin';

const PAGE_SIZE = 20;

const STATUS_META: Record<string, { label: string; className: string }> = {
  DRAFT: { label: '草稿', className: 'bg-gray-100 text-gray-500' },
  SUBMITTED: { label: '已提交', className: 'bg-appt-soft text-appt' },
  PUBLISHED: { label: '已发布', className: 'bg-brand-50 text-brand-700' },
};

const STATUS_OPTIONS = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'SUBMITTED', label: '已提交' },
  { value: 'PUBLISHED', label: '已发布' },
];

interface WeeklyReportForm {
  hospitalCode: string;
  title: string;
  weekStart: string;
  weekEnd: string;
  content: string;
  submitter: string;
  status: string;
}

const EMPTY_FORM: WeeklyReportForm = {
  hospitalCode: '',
  title: '',
  weekStart: '',
  weekEnd: '',
  content: '',
  submitter: '',
  status: 'DRAFT',
};

export default function AdminWeeklyReportsPage() {
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);

  const [hospitalCode, setHospitalCode] = useState('');
  const [status, setStatus] = useState('');
  const [keywordInput, setKeywordInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<AdminWeeklyReport> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<WeeklyReportForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await listAdminHospitals({ size: 50 });
      if (!alive || !r.ok) return;
      setHospitals(r.data.records);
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
      const r = await listAdminWeeklyReports({
        hospitalCode: hospitalCode || undefined,
        status: status || undefined,
        keyword: keyword || undefined,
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
  }, [hospitalCode, status, keyword, page, reloadKey]);

  const reload = () => setReloadKey((k) => k + 1);
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  function openNew() {
    setEditingId(null);
    setForm({ ...EMPTY_FORM, hospitalCode });
    setFormError(null);
    setEditorOpen(true);
  }

  function openEdit(r: AdminWeeklyReport) {
    setEditingId(r.id);
    setForm({
      hospitalCode: r.hospitalCode ?? '',
      title: r.title,
      weekStart: r.weekStart,
      weekEnd: r.weekEnd,
      content: r.content,
      submitter: r.submitter ?? '',
      status: r.status,
    });
    setFormError(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    if (!form.title.trim()) {
      setFormError('周报标题必填');
      return;
    }
    if (form.title.trim().length > 200) {
      setFormError('周报标题最长 200 位');
      return;
    }
    if (!form.weekStart || !form.weekEnd) {
      setFormError('周开始日期与结束日期必填');
      return;
    }
    if (form.weekEnd < form.weekStart) {
      setFormError('周结束日期不能早于开始日期');
      return;
    }
    if (!form.content.trim()) {
      setFormError('周报正文必填');
      return;
    }
    if (form.submitter.trim().length > 64) {
      setFormError('提交人最长 64 位');
      return;
    }

    setSaving(true);
    const input = {
      hospitalCode: form.hospitalCode || null,
      title: form.title.trim(),
      weekStart: form.weekStart,
      weekEnd: form.weekEnd,
      content: form.content.trim(),
      submitter: form.submitter.trim() || null,
      status: form.status,
    };
    const r =
      editingId == null
        ? await createAdminWeeklyReport(input)
        : await updateAdminWeeklyReport(editingId, input);
    setSaving(false);

    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    setEditorOpen(false);
    setEditingId(null);
    setForm(EMPTY_FORM);
    if (editingId == null) setPage(1);
    reload();
  }

  async function remove(r: AdminWeeklyReport) {
    const yes = window.confirm(`确定删除周报「${r.title}」吗？已发布的周报会从公开列表消失。`);
    if (!yes) return;
    const res = await deleteAdminWeeklyReport(r.id);
    if (!res.ok) {
      setError(failureMessage(res.failure));
    }
    if (editingId === r.id) {
      setEditorOpen(false);
      setEditingId(null);
    }
    reload();
  }

  return (
    <AdminShell
      title="周报管理"
      subtitle="维护院区周报并控制发布状态；只有已发布周报对外可见"
      action={<Button onClick={openNew}>新建周报</Button>}
    >
      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新建周报' : `编辑周报 #${editingId}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-3">
            <AdminField label="所属院区">
              <select
                className={adminFieldClass}
                value={form.hospitalCode}
                onChange={(e) => setForm({ ...form, hospitalCode: e.target.value })}
              >
                <option value="">不限定院区</option>
                {hospitals.map((h) => (
                  <option key={h.hospitalCode} value={h.hospitalCode}>
                    {h.name} · {h.hospitalCode}
                  </option>
                ))}
                {form.hospitalCode &&
                hospitals.every((h) => h.hospitalCode !== form.hospitalCode) ? (
                  <option value={form.hospitalCode}>{form.hospitalCode}</option>
                ) : null}
              </select>
            </AdminField>
            <AdminField label="标题" hint="必填，最长 200 位">
              <input
                className={adminFieldClass}
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="例如 解放路院区第 51 周运营周报"
              />
            </AdminField>
            <AdminField label="状态" hint="PUBLISHED 会出现在公开列表">
              <select
                className={adminFieldClass}
                value={form.status}
                onChange={(e) => setForm({ ...form, status: e.target.value })}
              >
                {STATUS_OPTIONS.map((o) => (
                  <option key={o.value} value={o.value}>
                    {o.label}
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="周开始日期">
              <input
                className={adminFieldClass}
                type="date"
                value={form.weekStart}
                onChange={(e) => setForm({ ...form, weekStart: e.target.value })}
              />
            </AdminField>
            <AdminField label="周结束日期" hint="不能早于开始日期">
              <input
                className={adminFieldClass}
                type="date"
                value={form.weekEnd}
                onChange={(e) => setForm({ ...form, weekEnd: e.target.value })}
              />
            </AdminField>
            <AdminField label="提交人" hint="选填，最长 64 位">
              <input
                className={adminFieldClass}
                value={form.submitter}
                onChange={(e) => setForm({ ...form, submitter: e.target.value })}
                placeholder="例如 院方管理员"
              />
            </AdminField>
          </div>
          <div className="mt-2.5">
            <AdminField label="正文" hint="公开后会在公告与周报页整段展示">
              <textarea
                className={adminTextareaClass}
                rows={5}
                value={form.content}
                onChange={(e) => setForm({ ...form, content: e.target.value })}
                placeholder="写清楚本周运营情况、重点科室与下周计划"
              />
            </AdminField>
          </div>

          {formError ? (
            <Callout tone="critical" dense className="mt-2.5">
              {formError}
            </Callout>
          ) : null}

          <div className="mt-3 flex gap-2">
            <Button onClick={() => void submit()} disabled={saving}>
              {saving ? '保存中…' : '保存'}
            </Button>
            <Button
              variant="ghost"
              onClick={() => {
                setEditorOpen(false);
                setEditingId(null);
              }}
              disabled={saving}
            >
              取消
            </Button>
          </div>
        </Card>
      ) : null}

      <Card pad="sm">
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            setPage(1);
            setKeyword(keywordInput.trim());
          }}
        >
          <select
            className={`${adminFieldClass} w-auto shrink-0`}
            value={hospitalCode}
            aria-label="按院区筛选"
            onChange={(e) => {
              setPage(1);
              setHospitalCode(e.target.value);
            }}
          >
            <option value="">全部院区</option>
            {hospitals.map((h) => (
              <option key={h.hospitalCode} value={h.hospitalCode}>
                {h.name} · {h.hospitalCode}
              </option>
            ))}
          </select>
          <select
            className={`${adminFieldClass} w-auto shrink-0`}
            value={status}
            aria-label="按状态筛选"
            onChange={(e) => {
              setPage(1);
              setStatus(e.target.value);
            }}
          >
            <option value="">全部状态</option>
            {STATUS_OPTIONS.map((o) => (
              <option key={o.value} value={o.value}>
                {o.label}
              </option>
            ))}
          </select>
          <input
            className={`${adminFieldClass} min-w-[160px] flex-1`}
            value={keywordInput}
            onChange={(e) => setKeywordInput(e.target.value)}
            placeholder="搜标题或正文"
            aria-label="搜索周报"
          />
          <Button type="submit" variant="secondary" className="shrink-0">
            搜索
          </Button>
        </form>
      </Card>

      {error ? (
        <Callout tone="critical" dense title="操作未完成" className="mt-2">
          {error}
        </Callout>
      ) : null}

      <Card pad="none" className="mt-2 overflow-hidden">
        {loading ? (
          <div className="py-16 text-center text-xs text-gray-400">载入中…</div>
        ) : records.length === 0 ? (
          <div className="py-16 text-center">
            <div className="text-sm text-gray-600">还没有周报</div>
            <div className="mt-1 text-xs text-gray-400">
              {hospitalCode || status || keyword
                ? '换个筛选条件试试'
                : '点右上角「新建周报」写第一篇'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[820px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">标题</th>
                  <th className="px-3 py-2 font-medium">院区</th>
                  <th className="px-3 py-2 font-medium">周期</th>
                  <th className="px-3 py-2 font-medium">提交人</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((r) => {
                  const meta = STATUS_META[r.status] ?? {
                    label: r.status,
                    className: 'bg-gray-100 text-gray-500',
                  };
                  return (
                    <tr key={r.id} className="border-b border-gray-100 last:border-0">
                      <td className="max-w-[320px] px-3 py-2">
                        <div className="font-medium text-gray-900">{r.title}</div>
                        <div className="mt-0.5 line-clamp-2 text-xs leading-relaxed text-gray-500">
                          {r.content}
                        </div>
                      </td>
                      <td className="px-3 py-2 text-xs text-gray-500">{r.hospitalCode || '—'}</td>
                      <td className="whitespace-nowrap px-3 py-2 text-xs tabular-nums text-gray-600">
                        {r.weekStart} ~ {r.weekEnd}
                      </td>
                      <td className="px-3 py-2 text-xs text-gray-500">{r.submitter || '—'}</td>
                      <td className="px-3 py-2">
                        <span
                          className={`inline-flex rounded-full px-2 py-0.5 text-2xs font-medium ${meta.className}`}
                        >
                          {meta.label}
                        </span>
                      </td>
                      <td className="px-3 py-2 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
                            编辑
                          </Button>
                          <Button size="sm" variant="danger" onClick={() => void remove(r)}>
                            删除
                          </Button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <div className="mt-2 flex items-center justify-between text-xs text-gray-500">
        <span className="tabular-nums">共 {total} 条</span>
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="secondary"
            disabled={page <= 1}
            onClick={() => setPage((p) => p - 1)}
          >
            上一页
          </Button>
          <span className="tabular-nums">
            {page} / {totalPages}
          </span>
          <Button
            size="sm"
            variant="secondary"
            disabled={page >= totalPages}
            onClick={() => setPage((p) => p + 1)}
          >
            下一页
          </Button>
        </div>
      </div>
    </AdminShell>
  );
}
