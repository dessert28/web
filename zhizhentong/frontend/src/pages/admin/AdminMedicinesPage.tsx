/* ------------------------------------------------------------------
 * 药品与统计数据维护
 *
 * 列表返回全部状态（含已停用），筛选支持院区 / 分类 / 名称关键词。
 * 库存、价格、使用次数不允许负数：前端先报错，后端再做一次校验。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import {
  AdminField,
  AdminShell,
  adminFieldClass,
} from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import { SectionTitle } from '../../components/ui/SectionTitle';
import { listAdminHospitals, type AdminHospital } from '../../lib/api';
import {
  createAdminMedicine,
  deleteAdminMedicine,
  failureMessage,
  listAdminMedicines,
  updateAdminMedicine,
  type AdminMedicine,
  type PageData,
} from '../../lib/api-admin';

const PAGE_SIZE = 20;

interface MedicineForm {
  hospitalCode: string;
  name: string;
  category: string;
  spec: string;
  stock: string;
  price: string;
  usageCount: string;
  enabled: boolean;
}

const EMPTY_FORM: MedicineForm = {
  hospitalCode: '',
  name: '',
  category: '',
  spec: '',
  stock: '0',
  price: '0',
  usageCount: '0',
  enabled: true,
};

export default function AdminMedicinesPage() {
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);

  const [hospitalCode, setHospitalCode] = useState('');
  const [categoryInput, setCategoryInput] = useState('');
  const [keywordInput, setKeywordInput] = useState('');
  const [category, setCategory] = useState('');
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<AdminMedicine> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<MedicineForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  // 院区下拉数据失败时静默降级为只保留「全部院区」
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
      const r = await listAdminMedicines({
        hospitalCode: hospitalCode || undefined,
        category: category || undefined,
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
  }, [hospitalCode, category, keyword, page, reloadKey]);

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

  function openEdit(m: AdminMedicine) {
    setEditingId(m.id);
    setForm({
      hospitalCode: m.hospitalCode ?? '',
      name: m.name,
      category: m.category ?? '',
      spec: m.spec ?? '',
      stock: String(m.stock),
      price: String(m.price),
      usageCount: String(m.usageCount),
      enabled: m.enabled,
    });
    setFormError(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    if (!form.name.trim()) {
      setFormError('药品名称必填');
      return;
    }
    if (form.name.trim().length > 128) {
      setFormError('药品名称最长 128 位');
      return;
    }
    if (form.stock.trim() === '' || !Number.isInteger(Number(form.stock)) || Number(form.stock) < 0) {
      setFormError('库存必须是不小于 0 的整数');
      return;
    }
    if (form.price.trim() === '' || !Number.isFinite(Number(form.price)) || Number(form.price) < 0) {
      setFormError('价格必须是不小于 0 的数字');
      return;
    }
    if (
      form.usageCount.trim() === '' ||
      !Number.isInteger(Number(form.usageCount)) ||
      Number(form.usageCount) < 0
    ) {
      setFormError('使用次数必须是不小于 0 的整数');
      return;
    }

    setSaving(true);
    const input = {
      hospitalCode: form.hospitalCode || null,
      name: form.name.trim(),
      category: form.category.trim() || null,
      spec: form.spec.trim() || null,
      stock: Number(form.stock),
      price: Number(form.price),
      usageCount: Number(form.usageCount),
      enabled: form.enabled,
    };
    const r =
      editingId == null
        ? await createAdminMedicine(input)
        : await updateAdminMedicine(editingId, input);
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

  async function remove(m: AdminMedicine) {
    const yes = window.confirm(`确定删除药品「${m.name}」吗？`);
    if (!yes) return;
    const r = await deleteAdminMedicine(m.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
    }
    if (editingId === m.id) {
      setEditorOpen(false);
      setEditingId(null);
    }
    reload();
  }

  return (
    <AdminShell
      title="药品与统计"
      subtitle="维护药品库存、价格与使用次数，供管理概览的药品统计使用"
      action={<Button onClick={openNew}>新建药品</Button>}
    >
      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新建药品' : `编辑药品 #${editingId}`}</SectionTitle>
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
            <AdminField label="药品名称" hint="必填，最长 128 位">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="例如 二甲双胍缓释片"
              />
            </AdminField>
            <AdminField label="分类" hint="统计饼图按分类汇总">
              <input
                className={adminFieldClass}
                value={form.category}
                onChange={(e) => setForm({ ...form, category: e.target.value })}
                placeholder="例如 降糖药"
              />
            </AdminField>
            <AdminField label="规格">
              <input
                className={adminFieldClass}
                value={form.spec}
                onChange={(e) => setForm({ ...form, spec: e.target.value })}
                placeholder="例如 0.5g*30片"
              />
            </AdminField>
            <AdminField label="库存" hint="不小于 0 的整数">
              <input
                className={adminFieldClass}
                type="number"
                min={0}
                step={1}
                value={form.stock}
                onChange={(e) => setForm({ ...form, stock: e.target.value })}
              />
            </AdminField>
            <AdminField label="价格（元）" hint="不小于 0">
              <input
                className={adminFieldClass}
                type="number"
                min={0}
                step="0.01"
                value={form.price}
                onChange={(e) => setForm({ ...form, price: e.target.value })}
              />
            </AdminField>
            <AdminField label="使用次数" hint="不小于 0 的整数">
              <input
                className={adminFieldClass}
                type="number"
                min={0}
                step={1}
                value={form.usageCount}
                onChange={(e) => setForm({ ...form, usageCount: e.target.value })}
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
                启用该药品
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

      <Card pad="sm">
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            setPage(1);
            setCategory(categoryInput.trim());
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
          <input
            className={`${adminFieldClass} w-36 shrink-0`}
            value={categoryInput}
            onChange={(e) => setCategoryInput(e.target.value)}
            placeholder="分类，如 降糖药"
            aria-label="按分类筛选"
          />
          <input
            className={`${adminFieldClass} min-w-[160px] flex-1`}
            value={keywordInput}
            onChange={(e) => setKeywordInput(e.target.value)}
            placeholder="搜药品名称"
            aria-label="搜索药品"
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
            <div className="text-sm text-gray-600">还没有药品数据</div>
            <div className="mt-1 text-xs text-gray-400">
              {hospitalCode || category || keyword
                ? '换个筛选条件试试'
                : '点右上角「新建药品」添加第一条'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[900px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">药品名称</th>
                  <th className="px-3 py-2 font-medium">院区</th>
                  <th className="px-3 py-2 font-medium">分类</th>
                  <th className="px-3 py-2 font-medium">规格</th>
                  <th className="px-3 py-2 text-right font-medium">库存</th>
                  <th className="px-3 py-2 text-right font-medium">价格</th>
                  <th className="px-3 py-2 text-right font-medium">使用次数</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((m) => (
                  <tr key={m.id} className="border-b border-gray-100 last:border-0">
                    <td className="px-3 py-2 font-medium text-gray-900">{m.name}</td>
                    <td className="px-3 py-2 text-xs text-gray-500">{m.hospitalCode || '—'}</td>
                    <td className="px-3 py-2 text-gray-600">{m.category || '—'}</td>
                    <td className="px-3 py-2 text-xs text-gray-500">{m.spec || '—'}</td>
                    <td className="px-3 py-2 text-right tabular-nums text-gray-700">{m.stock}</td>
                    <td className="px-3 py-2 text-right tabular-nums text-gray-700">
                      ¥{Number(m.price).toFixed(2)}
                    </td>
                    <td className="px-3 py-2 text-right tabular-nums text-gray-700">
                      {m.usageCount}
                    </td>
                    <td className="px-3 py-2">
                      <span
                        className={
                          'inline-flex rounded-full px-2 py-0.5 text-2xs font-medium ' +
                          (m.enabled
                            ? 'bg-done-soft text-done'
                            : 'bg-gray-100 text-gray-500')
                        }
                      >
                        {m.enabled ? '已启用' : '已停用'}
                      </span>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <div className="flex items-center justify-end gap-1.5">
                        <Button size="sm" variant="secondary" onClick={() => openEdit(m)}>
                          编辑
                        </Button>
                        <Button size="sm" variant="danger" onClick={() => void remove(m)}>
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
