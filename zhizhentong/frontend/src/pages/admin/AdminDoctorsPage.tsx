/* ------------------------------------------------------------------
 * 医生档案 —— 医生资料与院区/科室/账号绑定
 *
 * web 版本（Spring Boot 单体）后端使用 doctor/department 表：
 * - 列表接口 GET /api/admin/doctors 分页返回；
 * - 新建/更新要求 hospitalCode + departmentId + name，userId 可选。
 * 页面视觉沿用 zhidao 版本的 AdminShell 表格 + 表单布局。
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
  createAdminDoctor,
  deleteAdminDoctor,
  failureMessage,
  listAdminDepartments,
  listAdminDoctors,
  listAdminHospitals,
  updateAdminDoctor,
  type AdminDepartmentChoice,
  type AdminDoctor,
  type AdminHospital,
} from '../../lib/api';

interface FormState {
  id: number | null;
  userId: string;
  hospitalCode: string;
  departmentId: string;
  name: string;
  title: string;
  specialty: string;
  intro: string;
  enabled: boolean;
}

const EMPTY: FormState = {
  id: null,
  userId: '',
  hospitalCode: '',
  departmentId: '',
  name: '',
  title: '',
  specialty: '',
  intro: '',
  enabled: true,
};

export default function AdminDoctorsPage() {
  const [doctors, setDoctors] = useState<AdminDoctor[]>([]);
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);
  const [departments, setDepartments] = useState<AdminDepartmentChoice[]>([]);
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [formOpen, setFormOpen] = useState(false);
  const [form, setForm] = useState<FormState>(EMPTY);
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
    if (!formOpen || !form.hospitalCode) {
      setDepartments([]);
      return;
    }
    let alive = true;
    void (async () => {
      const r = await listAdminDepartments(form.hospitalCode);
      if (!alive) return;
      if (r.ok) {
        const rows = r.data.records;
        setDepartments(rows);
        setForm((prev) => {
          if (!prev.departmentId && rows[0]) {
            return { ...prev, departmentId: String(rows[0].id) };
          }
          return prev;
        });
      } else {
        setDepartments([]);
      }
    })();
    return () => {
      alive = false;
    };
  }, [formOpen, form.hospitalCode]);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    void (async () => {
      const r = await listAdminDoctors(query || undefined);
      if (!alive) return;
      if (r.ok) setDoctors(r.data);
      else {
        setDoctors([]);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [query, reloadKey]);

  function openCreate() {
    setForm({ ...EMPTY, hospitalCode: hospitals[0]?.hospitalCode ?? '' });
    setFormError(null);
    setFormOpen(true);
  }

  function openEdit(d: AdminDoctor) {
    setForm({
      id: d.id,
      userId: d.userId != null ? String(d.userId) : '',
      hospitalCode: d.hospitalCode,
      departmentId: d.departmentId != null ? String(d.departmentId) : '',
      name: d.name ?? '',
      title: d.title ?? '',
      specialty: d.specialty ?? '',
      intro: d.intro ?? '',
      enabled: d.enabled ?? true,
    });
    setFormError(null);
    setFormOpen(true);
  }

  async function submit() {
    setFormError(null);
    const userId = form.userId.trim() ? Number(form.userId) : undefined;
    if (userId !== undefined && (!Number.isFinite(userId) || userId <= 0)) {
      setFormError('医生用户 ID 必须是正整数');
      return;
    }
    const departmentId = Number(form.departmentId);
    if (!form.hospitalCode || !Number.isFinite(departmentId) || departmentId <= 0) {
      setFormError('院区和科室必填');
      return;
    }
    if (!form.name.trim()) {
      setFormError('医生姓名不能为空');
      return;
    }
    setSaving(true);
    const payload = {
      userId,
      hospitalCode: form.hospitalCode,
      departmentId,
      name: form.name.trim(),
      title: form.title.trim() || undefined,
      specialty: form.specialty.trim() || undefined,
      intro: form.intro.trim() || undefined,
      enabled: form.enabled,
    };
    const r = form.id == null
      ? await createAdminDoctor(payload)
      : await updateAdminDoctor(form.id, payload);
    setSaving(false);
    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }
    setFormOpen(false);
    setForm(EMPTY);
    setReloadKey((k) => k + 1);
  }

  async function remove(d: AdminDoctor) {
    const yes = window.confirm(`确定删除医生「${d.name}」吗？其名下排班也会一并逻辑删除。`);
    if (!yes) return;
    const r = await deleteAdminDoctor(d.id);
    if (!r.ok) setError(failureMessage(r.failure));
    setReloadKey((k) => k + 1);
  }

  return (
    <AdminShell
      title="医生档案"
      subtitle="维护医生资料并绑定院区、科室与 DOCTOR 账号；挂号与医生工作台按此归属"
      action={
        <Button variant={formOpen ? 'secondary' : 'primary'} onClick={() => (formOpen ? setFormOpen(false) : openCreate())}>
          {formOpen ? '收起表单' : '新建医生'}
        </Button>
      }
    >
      {formOpen ? (
        <Card className="mb-3">
          <SectionTitle>{form.id == null ? '新建医生' : `编辑医生 #${form.id}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-3">
            <AdminField label="医生姓名">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="例如 王医生"
              />
            </AdminField>
            <AdminField label="医生用户 ID" hint="选填；填了则绑定对应 DOCTOR 账号">
              <input
                className={adminFieldClass}
                value={form.userId}
                onChange={(e) => setForm({ ...form, userId: e.target.value })}
                placeholder="先在用户管理创建 DOCTOR 账号"
                inputMode="numeric"
              />
            </AdminField>
            <AdminField label="院区">
              <select
                className={adminFieldClass}
                value={form.hospitalCode}
                onChange={(e) => setForm({ ...form, hospitalCode: e.target.value, departmentId: '' })}
              >
                {hospitals.map((h) => (
                  <option key={h.hospitalCode} value={h.hospitalCode}>
                    {h.name}
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="科室">
              <select
                className={adminFieldClass}
                value={form.departmentId}
                onChange={(e) => setForm({ ...form, departmentId: e.target.value })}
              >
                <option value="">请选择科室</option>
                {departments.map((d) => (
                  <option key={d.id} value={String(d.id)}>
                    {d.name}
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="职称" hint="选填">
              <input
                className={adminFieldClass}
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="例如 副主任医师"
              />
            </AdminField>
            <AdminField label="擅长领域" hint="选填">
              <input
                className={adminFieldClass}
                value={form.specialty}
                onChange={(e) => setForm({ ...form, specialty: e.target.value })}
                placeholder="例如 高血压、冠心病"
              />
            </AdminField>
            <AdminField label="医生简介" hint="选填">
              <textarea
                className={adminTextareaClass}
                value={form.intro}
                onChange={(e) => setForm({ ...form, intro: e.target.value })}
                rows={2}
                placeholder="一句话介绍"
              />
            </AdminField>
            <AdminField label="状态">
              <label className="flex h-9 items-center gap-2 text-sm text-gray-700">
                <input
                  type="checkbox"
                  checked={form.enabled}
                  onChange={(e) => setForm({ ...form, enabled: e.target.checked })}
                  className="h-4 w-4 accent-brand-600"
                />
                启用（不勾选=停诊）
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
            <Button variant="ghost" onClick={() => setFormOpen(false)} disabled={saving}>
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
            setQuery(keyword.trim());
          }}
        >
          <input
            className={adminFieldClass + ' max-w-xs'}
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            placeholder="搜姓名/院区/科室"
          />
          <Button type="submit" variant="secondary">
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
          <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
        ) : doctors.length === 0 ? (
          <div className="py-12 text-center text-xs text-gray-400">还没有医生档案</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">医生</th>
                  <th className="px-3 py-2 font-medium">院区</th>
                  <th className="px-3 py-2 font-medium">科室</th>
                  <th className="px-3 py-2 font-medium">职称</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {doctors.map((d) => (
                  <tr key={d.id} className="border-b border-gray-100 last:border-0">
                    <td className="px-3 py-2">
                      <div className="font-medium text-gray-900">{d.name}</div>
                      <div className="text-2xs text-gray-400">
                        {d.userId != null ? `用户 #${d.userId}` : '未绑定账号'} · ID {d.id}
                      </div>
                    </td>
                    <td className="px-3 py-2 text-xs text-gray-600">
                      {d.hospitalName || d.hospitalCode}
                    </td>
                    <td className="px-3 py-2 text-xs text-gray-600">{d.departmentName || '—'}</td>
                    <td className="px-3 py-2 text-xs text-gray-600">{d.title || '—'}</td>
                    <td className="px-3 py-2">
                      <span
                        className={
                          'rounded-full px-2 py-0.5 text-xs ' +
                          (d.enabled === false
                            ? 'bg-gray-100 text-gray-500'
                            : 'bg-done-soft text-done')
                        }
                      >
                        {d.enabled === false ? '停诊' : '出诊'}
                      </span>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <div className="flex justify-end gap-1.5">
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
    </AdminShell>
  );
}
