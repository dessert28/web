/* ------------------------------------------------------------------
 * 科室管理
 *
 * 院区筛选 + 关键词 + 分页；新建/编辑表单校验院区与名称必填，删除二次确认。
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
import {
  failureMessage,
  listAdminHospitals,
  type AdminHospital,
  type PageData,
} from '../../lib/api';
import {
  createAdminDepartment,
  deleteAdminDepartment,
  listAdminDepartments,
  updateAdminDepartment,
  type AdminDepartment,
} from '../../lib/api-org';

const PAGE_SIZE = 20;

interface DepartmentForm {
  hospitalCode: string;
  name: string;
  description: string;
  location: string;
  sortOrder: string;
  enabled: boolean;
}

const EMPTY_FORM: DepartmentForm = {
  hospitalCode: '',
  name: '',
  description: '',
  location: '',
  sortOrder: '0',
  enabled: true,
};

export default function AdminDepartmentsPage() {
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);

  const [hospitalFilter, setHospitalFilter] = useState('');
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<AdminDepartment> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<DepartmentForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await listAdminHospitals({ page: 1, size: 100 });
      if (alive && r.ok) setHospitals(r.data.records);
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
      const r = await listAdminDepartments({
        hospitalCode: hospitalFilter || undefined,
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
  }, [hospitalFilter, query, page, reloadKey]);

  const reload = () => setReloadKey((k) => k + 1);
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  function openNew() {
    setEditingId(null);
    setForm({ ...EMPTY_FORM, hospitalCode: hospitalFilter || hospitals[0]?.hospitalCode || '' });
    setFormError(null);
    setEditorOpen(true);
  }

  function openEdit(d: AdminDepartment) {
    setEditingId(d.id);
    setForm({
      hospitalCode: d.hospitalCode,
      name: d.name,
      description: d.description ?? '',
      location: d.location ?? '',
      sortOrder: String(d.sortOrder ?? 0),
      enabled: d.enabled,
    });
    setFormError(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    if (!form.hospitalCode) {
      setFormError('请选择院区');
      return;
    }
    if (!form.name.trim()) {
      setFormError('科室名称必填');
      return;
    }
    const sortOrder = Number(form.sortOrder.trim() || '0');
    if (!Number.isInteger(sortOrder)) {
      setFormError('排序必须是整数');
      return;
    }

    const input = {
      hospitalCode: form.hospitalCode,
      name: form.name.trim(),
      description: form.description.trim() || null,
      location: form.location.trim() || null,
      sortOrder,
      enabled: form.enabled,
    };

    setSaving(true);
    const r =
      editingId == null
        ? await createAdminDepartment(input)
        : await updateAdminDepartment(editingId, input);
    setSaving(false);

    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    setEditorOpen(false);
    setEditingId(null);
    setForm(EMPTY_FORM);
    setPage(1);
    reload();
  }

  async function remove(d: AdminDepartment) {
    const yes = window.confirm(`确定删除科室「${d.name}」吗？该科室下的医生资料不会自动删除。`);
    if (!yes) return;
    const r = await deleteAdminDepartment(d.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    if (editingId === d.id) {
      setEditorOpen(false);
      setEditingId(null);
    }
    reload();
  }

  return (
    <AdminShell
      title="科室管理"
      subtitle="维护各院区开设的科室与展示顺序"
      action={
        <Button variant={editorOpen ? 'secondary' : 'primary'} onClick={() => (editorOpen ? setEditorOpen(false) : openNew())}>
          {editorOpen ? '收起表单' : '新建科室'}
        </Button>
      }
    >
      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新建科室' : `编辑科室 #${editingId}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-2">
            <AdminField label="院区">
              <select
                className={adminFieldClass}
                value={form.hospitalCode}
                onChange={(e) => setForm({ ...form, hospitalCode: e.target.value })}
              >
                <option value="">请选择院区</option>
                {hospitals.map((h) => (
                  <option key={h.hospitalCode} value={h.hospitalCode}>
                    {h.name}（{h.hospitalCode}）
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="科室名称" hint="同院区不可重名">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="例如 心血管内科"
              />
            </AdminField>
            <AdminField label="位置">
              <input
                className={adminFieldClass}
                value={form.location}
                onChange={(e) => setForm({ ...form, location: e.target.value })}
                placeholder="例如 7号楼 2F"
              />
            </AdminField>
            <AdminField label="排序" hint="数字越小越靠前">
              <input
                className={adminFieldClass}
                type="number"
                value={form.sortOrder}
                onChange={(e) => setForm({ ...form, sortOrder: e.target.value })}
              />
            </AdminField>
            <AdminField label="简介" hint="选填，患者端目录展示" className="md:col-span-2">
              <textarea
                className={adminTextareaClass}
                rows={3}
                value={form.description}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="科室主要诊治范围"
              />
            </AdminField>
            <AdminField label="启用状态">
              <select
                className={adminFieldClass}
                value={form.enabled ? 'true' : 'false'}
                onChange={(e) => setForm({ ...form, enabled: e.target.value === 'true' })}
              >
                <option value="true">启用</option>
                <option value="false">停用（患者端不展示）</option>
              </select>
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
            <Button variant="ghost" onClick={() => setEditorOpen(false)} disabled={saving}>
              取消
            </Button>
          </div>
        </Card>
      ) : null}

      <Card pad="sm">
        <div className="flex flex-wrap items-end gap-2">
          <form
            className="flex min-w-0 flex-1 gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              setPage(1);
              setQuery(keyword.trim());
            }}
          >
            <input
              className={adminFieldClass}
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="搜科室名称"
              aria-label="搜索科室"
            />
            <Button type="submit" variant="secondary" className="shrink-0">
              搜索
            </Button>
          </form>
          <select
            className={adminFieldClass + ' w-auto shrink-0'}
            value={hospitalFilter}
            aria-label="按院区筛选"
            onChange={(e) => {
              setPage(1);
              setHospitalFilter(e.target.value);
            }}
          >
            <option value="">全部院区</option>
            {hospitals.map((h) => (
              <option key={h.hospitalCode} value={h.hospitalCode}>
                {h.name}
              </option>
            ))}
          </select>
        </div>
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
            <div className="text-sm text-gray-600">还没有科室</div>
            <div className="mt-1 text-xs text-gray-400">
              {query || hospitalFilter ? '换个关键词或清掉筛选试试' : '点右上角「新建科室」添加第一个'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">科室</th>
                  <th className="px-3 py-2 font-medium">院区</th>
                  <th className="px-3 py-2 font-medium">位置</th>
                  <th className="px-3 py-2 font-medium">排序</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((d) => (
                  <tr key={d.id} className="border-b border-gray-100 last:border-0">
                    <td className="px-3 py-2.5">
                      <div className="font-medium text-gray-900">{d.name}</div>
                      {d.description ? (
                        <div className="mt-0.5 line-clamp-1 text-xs text-gray-500">{d.description}</div>
                      ) : null}
                    </td>
                    <td className="px-3 py-2.5 text-gray-600">
                      {d.hospitalName || d.hospitalCode}
                    </td>
                    <td className="px-3 py-2.5 text-gray-600">{d.location || '—'}</td>
                    <td className="px-3 py-2.5 tabular-nums text-gray-600">{d.sortOrder}</td>
                    <td className="px-3 py-2.5">
                      <span
                        className={
                          'inline-flex rounded-full px-2.5 py-0.5 text-xs font-medium ' +
                          (d.enabled ? 'bg-done-soft text-done' : 'bg-gray-100 text-gray-500')
                        }
                      >
                        {d.enabled ? '已启用' : '已停用'}
                      </span>
                    </td>
                    <td className="px-3 py-2.5 text-right">
                      <div className="inline-flex gap-2">
                        <Button size="sm" variant="secondary" onClick={() => openEdit(d)}>
                          编辑
                        </Button>
                        <Button size="sm" variant="danger" onClick={() => void remove(d)}>
                          删除
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <div className="mt-2 flex items-center justify-between text-xs text-gray-500">
        <span className="tabular-nums">共 {total} 条</span>
        <div className="flex items-center gap-2">
          <Button size="sm" variant="secondary" disabled={page <= 1} onClick={() => setPage((p) => p - 1)}>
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
