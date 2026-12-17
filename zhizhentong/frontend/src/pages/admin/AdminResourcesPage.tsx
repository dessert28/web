/* ------------------------------------------------------------------
 * 院内公共资源管理
 *
 * 管理端分页能看到启用与停用两种状态；患者端只拉 enabled=true。
 * 每次写操作后统一重拉列表，避免本地"假装成功"掩盖后端失败。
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
  hospitalName,
  loadHospitalCatalog,
  type HospitalCatalogEntry,
  type PageData,
} from '../../lib/api';
import {
  createAdminResource,
  deleteAdminResource,
  listAdminResources,
  updateAdminResource,
  type ResourceInput,
  type SharedResource,
} from '../../lib/api-patient';

const PAGE_SIZE = 20;

const TYPE_OPTIONS = [
  { value: 'GUIDE', label: '就医指南' },
  { value: 'EDUCATION', label: '健康教育' },
  { value: 'NOTICE', label: '通知公告' },
  { value: 'SERVICE', label: '便民服务' },
  { value: 'OTHER', label: '其他' },
];

const TYPE_LABELS: Record<string, string> = Object.fromEntries(
  TYPE_OPTIONS.map((o) => [o.value, o.label]),
);

const EMPTY_FORM: ResourceInput = {
  hospitalCode: '',
  title: '',
  resourceType: 'GUIDE',
  description: '',
  url: '',
  enabled: true,
};

export default function AdminResourcesPage() {
  const [catalog, setCatalog] = useState<HospitalCatalogEntry[]>([]);
  const [catalogError, setCatalogError] = useState<string | null>(null);

  const [hospitalCode, setHospitalCode] = useState('');
  const [resourceType, setResourceType] = useState('');
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<SharedResource> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<ResourceInput>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await loadHospitalCatalog();
      if (!alive) return;
      if (r.ok) {
        setCatalog(r.data);
        setForm((f) => (f.hospitalCode ? f : { ...f, hospitalCode: r.data[0]?.code ?? '' }));
      } else {
        setCatalogError(failureMessage(r.failure));
      }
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
      const r = await listAdminResources({
        hospitalCode: hospitalCode || undefined,
        resourceType: resourceType || undefined,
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
  }, [hospitalCode, resourceType, query, page, reloadKey]);

  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  function openNew() {
    setEditingId(null);
    setForm({
      ...EMPTY_FORM,
      hospitalCode: hospitalCode || catalog[0]?.code || '',
      resourceType: resourceType || 'GUIDE',
    });
    setFormError(null);
    setEditorOpen(true);
  }

  function openEdit(r: SharedResource) {
    setEditingId(r.id);
    setForm({
      hospitalCode: r.hospitalCode ?? '',
      title: r.title,
      resourceType: r.resourceType,
      description: r.description ?? '',
      url: r.url ?? '',
      enabled: r.enabled,
    });
    setFormError(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    if (!form.hospitalCode.trim()) {
      setFormError('院区必填');
      return;
    }
    if (!form.title.trim()) {
      setFormError('资源标题必填');
      return;
    }

    const input: ResourceInput = {
      hospitalCode: form.hospitalCode.trim(),
      title: form.title.trim(),
      resourceType: form.resourceType,
      description: form.description?.trim() || undefined,
      url: form.url?.trim() || undefined,
      enabled: form.enabled,
    };

    setSaving(true);
    const r =
      editingId == null
        ? await createAdminResource(input)
        : await updateAdminResource(editingId, input);
    setSaving(false);

    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }
    setEditorOpen(false);
    setEditingId(null);
    setForm(EMPTY_FORM);
    setReloadKey((k) => k + 1);
  }

  async function remove(r: SharedResource) {
    const yes = window.confirm(`确定删除公共资源「${r.title}」吗？患者端将不再显示它。`);
    if (!yes) return;
    const res = await deleteAdminResource(r.id);
    if (!res.ok) {
      setError(failureMessage(res.failure));
      return;
    }
    if (editingId === r.id) {
      setEditorOpen(false);
      setEditingId(null);
    }
    setReloadKey((k) => k + 1);
  }

  return (
    <AdminShell
      title="院内公共资源"
      subtitle="维护患者端「院内公共服务」里的就医指南与健康教育资料"
      action={<Button onClick={openNew}>新建资源</Button>}
    >
      {catalogError ? (
        <Callout tone="critical" dense className="mb-3" title="院区目录没取到">
          {catalogError}
        </Callout>
      ) : null}

      <Card className="mb-3">
        <form
          className="grid gap-2.5 sm:grid-cols-4"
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

          <AdminField label="资源类型">
            <select
              className={adminFieldClass}
              value={resourceType}
              onChange={(e) => {
                setResourceType(e.target.value);
                setPage(1);
              }}
            >
              <option value="">全部类型</option>
              {TYPE_OPTIONS.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          </AdminField>

          <AdminField label="关键词" hint="匹配标题或简介">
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
                setResourceType('');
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

      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>
            {editingId == null ? '新建资源' : `编辑资源 #${editingId}`}
          </SectionTitle>

          <div className="space-y-2.5">
            <div className="grid gap-2.5 sm:grid-cols-2">
              <AdminField label="所属院区">
                <select
                  className={adminFieldClass}
                  value={form.hospitalCode}
                  onChange={(e) => setForm({ ...form, hospitalCode: e.target.value })}
                >
                  <option value="">请选择院区</option>
                  {catalog.map((h) => (
                    <option key={h.code} value={h.code}>
                      {h.name}
                    </option>
                  ))}
                </select>
              </AdminField>

              <AdminField label="资源类型">
                <select
                  className={adminFieldClass}
                  value={form.resourceType}
                  onChange={(e) => setForm({ ...form, resourceType: e.target.value })}
                >
                  {TYPE_OPTIONS.map((o) => (
                    <option key={o.value} value={o.value}>
                      {o.label}
                    </option>
                  ))}
                </select>
              </AdminField>
            </div>

            <AdminField label="标题">
              <input
                className={adminFieldClass}
                maxLength={200}
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="例如 空腹抽血注意事项"
              />
            </AdminField>

            <AdminField label="简介" hint="选填，最多 1000 字">
              <textarea
                className={adminTextareaClass}
                rows={3}
                maxLength={1000}
                value={form.description ?? ''}
                onChange={(e) => setForm({ ...form, description: e.target.value })}
                placeholder="用一两句话说明这份资料的用途"
              />
            </AdminField>

            <AdminField label="跳转链接" hint="选填；站内路径如 /notices，或完整 https 链接">
              <input
                className={adminFieldClass}
                maxLength={500}
                value={form.url ?? ''}
                onChange={(e) => setForm({ ...form, url: e.target.value })}
                placeholder="/services 或 https://..."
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
                启用后患者端可见
              </label>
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

      {error ? (
        <Callout tone="critical" dense title="资源列表没取到" className="mb-2">
          {error}
        </Callout>
      ) : null}

      {loading ? (
        <div className="py-16 text-center text-xs text-gray-400">载入中…</div>
      ) : records.length === 0 ? (
        <Card>
          <div className="py-10 text-center">
            <div className="text-sm text-gray-600">没有符合条件的资源</div>
            <div className="mt-1 text-xs text-gray-400">
              调整筛选条件，或点右上角「新建资源」
            </div>
          </div>
        </Card>
      ) : (
        <ul className="space-y-2">
          {records.map((r) => (
            <li key={r.id}>
              <Card pad="sm">
                <div className="flex flex-wrap items-center gap-1.5">
                  <span className="rounded border border-appt-line bg-appt-soft px-1.5 py-0.5 text-2xs text-appt">
                    {TYPE_LABELS[r.resourceType] ?? r.resourceType}
                  </span>
                  <span
                    className={
                      'rounded px-1.5 py-0.5 text-2xs ' +
                      (r.enabled
                        ? 'bg-brand-50 text-brand-700'
                        : 'bg-gray-100 text-gray-500')
                    }
                  >
                    {r.enabled ? '已启用' : '已停用'}
                  </span>
                  <span className="text-2xs text-gray-400">
                    {r.hospitalCode ? hospitalName(r.hospitalCode) : '全院共享'}
                  </span>
                  <span className="ml-auto text-2xs tabular-nums text-gray-400">
                    {(r.updatedAt ?? r.createdAt ?? '').slice(0, 16).replace('T', ' ')}
                  </span>
                </div>

                <div className="mt-1.5 text-sm font-medium text-gray-900">{r.title}</div>
                {r.description ? (
                  <div className="mt-1 line-clamp-3 text-xs leading-relaxed text-gray-500">
                    {r.description}
                  </div>
                ) : null}
                {r.url ? (
                  <div className="mt-1 break-all text-2xs text-gray-400">链接：{r.url}</div>
                ) : null}

                <div className="mt-2 flex gap-1.5">
                  <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
                    编辑
                  </Button>
                  <Button size="sm" variant="danger" onClick={() => void remove(r)}>
                    删除
                  </Button>
                </div>
              </Card>
            </li>
          ))}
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
