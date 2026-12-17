/* ------------------------------------------------------------------
 * 角色与权限
 *
 * 三个内置角色（PATIENT / DOCTOR / ADMIN）是权限体系地基：
 * 前端禁用删除按钮只是提示，真正的拦截在 RoleService。
 * 角色编码创建后不可修改，编辑时保持只读。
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
  createAdminRole,
  deleteAdminRole,
  failureMessage,
  listAdminRoles,
  updateAdminRole,
  type AdminRole,
  type PageData,
} from '../../lib/api-admin';

const PAGE_SIZE = 20;
const BUILTIN_CODES: Record<string, true> = { PATIENT: true, DOCTOR: true, ADMIN: true };

interface RoleForm {
  code: string;
  name: string;
  description: string;
  permissions: string;
  enabled: boolean;
}

const EMPTY_FORM: RoleForm = {
  code: '',
  name: '',
  description: '',
  permissions: '',
  enabled: true,
};

export default function AdminRolesPage() {
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<AdminRole> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<RoleForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);

    void (async () => {
      const r = await listAdminRoles({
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
  }, [query, page, reloadKey]);

  const reload = () => setReloadKey((k) => k + 1);
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  function openNew() {
    setEditingId(null);
    setForm(EMPTY_FORM);
    setFormError(null);
    setEditorOpen(true);
  }

  function openEdit(role: AdminRole) {
    setEditingId(role.id);
    setForm({
      code: role.code,
      name: role.name,
      description: role.description ?? '',
      permissions: role.permissions ?? '',
      enabled: role.enabled,
    });
    setFormError(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    const code = form.code.trim().toUpperCase();
    if (editingId == null && !/^[A-Z_]{2,20}$/.test(code)) {
      setFormError('角色编码只能包含 2-20 位大写字母或下划线');
      return;
    }
    if (!form.name.trim()) {
      setFormError('角色名称必填');
      return;
    }
    if (form.description.trim().length > 500) {
      setFormError('描述最长 500 位');
      return;
    }
    if (form.permissions.trim().length > 1000) {
      setFormError('权限串最长 1000 位');
      return;
    }

    setSaving(true);
    const input = {
      code,
      name: form.name.trim(),
      description: form.description.trim() || null,
      permissions: form.permissions.trim() || null,
      enabled: form.enabled,
    };
    const r =
      editingId == null
        ? await createAdminRole(input)
        : await updateAdminRole(editingId, input);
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

  async function remove(role: AdminRole) {
    if (BUILTIN_CODES[role.code]) {
      setError('内置角色不允许删除');
      return;
    }
    const yes = window.confirm(`确定删除角色「${role.name}（${role.code}）」吗？`);
    if (!yes) return;
    const r = await deleteAdminRole(role.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
    }
    if (editingId === role.id) {
      setEditorOpen(false);
      setEditingId(null);
    }
    reload();
  }

  return (
    <AdminShell
      title="角色与权限"
      subtitle="维护角色名称、权限串与启用状态；内置角色不可删除"
      action={<Button onClick={openNew}>新建角色</Button>}
    >
      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新建角色' : `编辑角色 #${editingId}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-2">
            <AdminField
              label="角色编码"
              hint={editingId == null ? '2-20 位大写字母或下划线，创建后不可修改' : '角色编码创建后不可修改'}
            >
              <input
                className={`${adminFieldClass} uppercase disabled:cursor-not-allowed disabled:bg-gray-50 disabled:text-gray-500`}
                value={form.code}
                onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })}
                placeholder="例如 NURSE"
                disabled={editingId != null}
                autoComplete="off"
              />
            </AdminField>
            <AdminField label="角色名称" hint="最长 64 位">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="例如 护士"
              />
            </AdminField>
            <AdminField label="描述" hint="选填，最长 500 位">
              <input
                className={adminFieldClass}
                value={form.description}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="这个角色能做什么"
              />
            </AdminField>
            <AdminField label="启用状态">
              <label className="flex h-9 items-center gap-2 text-sm text-gray-700">
                <input
                  type="checkbox"
                  checked={form.enabled}
                  onChange={(e) => setForm({ ...form, enabled: e.target.checked })}
                  className="h-4 w-4 accent-brand-600"
                />
                启用该角色
              </label>
            </AdminField>
          </div>
          <div className="mt-2.5">
            <AdminField label="权限串" hint="逗号分隔，例如 patient:booking,service:read；最长 1000 位">
              <textarea
                className={adminTextareaClass}
                rows={3}
                value={form.permissions}
                onChange={(e) => setForm({ ...form, permissions: e.target.value })}
                placeholder="patient:profile,patient:booking"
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
          className="flex gap-2"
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
            placeholder="搜角色编码或名称"
            aria-label="搜索角色"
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
            <div className="text-sm text-gray-600">还没有角色</div>
            <div className="mt-1 text-xs text-gray-400">
              {query ? '换个关键词试试' : '点右上角「新建角色」添加第一个'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[860px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">编码</th>
                  <th className="px-3 py-2 font-medium">名称</th>
                  <th className="px-3 py-2 font-medium">描述</th>
                  <th className="px-3 py-2 font-medium">权限串</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((r) => {
                  const builtin = BUILTIN_CODES[r.code] === true;
                  return (
                    <tr key={r.id} className="border-b border-gray-100 last:border-0">
                      <td className="px-3 py-2 font-mono text-xs font-medium text-gray-900">
                        {r.code}
                        {builtin ? (
                          <span className="ml-1.5 rounded bg-gray-100 px-1.5 py-0.5 font-sans text-2xs text-gray-500">
                            内置
                          </span>
                        ) : null}
                      </td>
                      <td className="px-3 py-2 text-gray-800">{r.name}</td>
                      <td className="max-w-[200px] px-3 py-2 text-xs text-gray-500">
                        {r.description || '—'}
                      </td>
                      <td className="max-w-[280px] px-3 py-2">
                        {r.permissions ? (
                          <span
                            className="block break-all text-xs leading-relaxed text-gray-600"
                            title={r.permissions}
                          >
                            {r.permissions}
                          </span>
                        ) : (
                          <span className="text-xs text-gray-400">—</span>
                        )}
                      </td>
                      <td className="px-3 py-2">
                        <span
                          className={
                            'inline-flex rounded-full px-2 py-0.5 text-2xs font-medium ' +
                            (r.enabled
                              ? 'bg-done-soft text-done'
                              : 'bg-gray-100 text-gray-500')
                          }
                        >
                          {r.enabled ? '已启用' : '已禁用'}
                        </span>
                      </td>
                      <td className="px-3 py-2 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
                            编辑
                          </Button>
                          <Button
                            size="sm"
                            variant="danger"
                            disabled={builtin}
                            title={builtin ? '内置角色不可删除' : undefined}
                            onClick={() => void remove(r)}
                          >
                            删除
                          </Button>
                          {builtin ? (
                            <span className="text-2xs text-gray-400">不可删除</span>
                          ) : null}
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
