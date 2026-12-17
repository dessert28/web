/* ------------------------------------------------------------------
 * 医生与排班管理
 *
 * 医生列表支持院区/科室/关键词筛选与分页；选中医生后在下方维护排班。
 * 排班提交前校验「剩余号源 <= 总号源」，与后端 Service 校验保持一致。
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
  createAdminDoctor,
  createAdminDoctorSchedule,
  deleteAdminDoctor,
  deleteAdminDoctorSchedule,
  listAdminDepartments,
  listAdminDoctors,
  listAdminDoctorSchedules,
  updateAdminDoctor,
  updateAdminDoctorSchedule,
  type AdminDepartment,
  type AdminDoctor,
  type AdminDoctorSchedule,
} from '../../lib/api-org';

const PAGE_SIZE = 20;

interface DoctorForm {
  hospitalCode: string;
  departmentId: string;
  userId: string;
  name: string;
  title: string;
  specialty: string;
  intro: string;
  enabled: boolean;
}

const EMPTY_DOCTOR_FORM: DoctorForm = {
  hospitalCode: '',
  departmentId: '',
  userId: '',
  name: '',
  title: '',
  specialty: '',
  intro: '',
  enabled: true,
};

interface ScheduleForm {
  workDate: string;
  period: 'AM' | 'PM';
  totalSlots: string;
  remainingSlots: string;
  enabled: boolean;
}

function emptyScheduleForm(): ScheduleForm {
  return {
    workDate: new Date().toLocaleDateString('sv-SE'),
    period: 'AM',
    totalSlots: '3',
    remainingSlots: '3',
    enabled: true,
  };
}

function periodLabel(period: string): string {
  if (period === 'AM') return '上午（08:30）';
  if (period === 'PM') return '下午（14:00）';
  return period;
}

export default function AdminDoctorsPage() {
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);
  const [allDepartments, setAllDepartments] = useState<AdminDepartment[]>([]);

  const [hospitalFilter, setHospitalFilter] = useState('');
  const [departmentFilter, setDepartmentFilter] = useState('');
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<AdminDoctor> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<DoctorForm>(EMPTY_DOCTOR_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const [selectedDoctor, setSelectedDoctor] = useState<AdminDoctor | null>(null);
  const [schedules, setSchedules] = useState<AdminDoctorSchedule[]>([]);
  const [scheduleLoading, setScheduleLoading] = useState(false);
  const [scheduleError, setScheduleError] = useState<string | null>(null);
  const [scheduleReloadKey, setScheduleReloadKey] = useState(0);

  const [scheduleFormOpen, setScheduleFormOpen] = useState(false);
  const [editingScheduleId, setEditingScheduleId] = useState<number | null>(null);
  const [scheduleForm, setScheduleForm] = useState<ScheduleForm>(emptyScheduleForm);
  const [scheduleFormError, setScheduleFormError] = useState<string | null>(null);
  const [scheduleSaving, setScheduleSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const [h, d] = await Promise.all([
        listAdminHospitals({ page: 1, size: 100 }),
        listAdminDepartments({ page: 1, size: 100 }),
      ]);
      if (!alive) return;
      if (h.ok) setHospitals(h.data.records);
      if (d.ok) setAllDepartments(d.data.records);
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
      const r = await listAdminDoctors({
        hospitalCode: hospitalFilter || undefined,
        departmentId: departmentFilter ? Number(departmentFilter) : undefined,
        keyword: query || undefined,
        page,
        size: PAGE_SIZE,
      });
      if (!alive) return;
      if (r.ok) {
        setData(r.data);
        setSelectedDoctor((prev) => {
          const prevId = prev?.id;
          if (prevId == null) return null;
          return r.data.records.find((d) => d.id === prevId) ?? prev;
        });
      } else {
        setData(null);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [hospitalFilter, departmentFilter, query, page, reloadKey]);

  const selectedDoctorId = selectedDoctor?.id ?? null;

  useEffect(() => {
    let alive = true;
    if (selectedDoctorId == null) {
      setSchedules([]);
      setScheduleError(null);
      return;
    }
    setScheduleLoading(true);
    setScheduleError(null);
    void (async () => {
      const r = await listAdminDoctorSchedules(selectedDoctorId);
      if (!alive) return;
      if (r.ok) setSchedules(r.data);
      else {
        setSchedules([]);
        setScheduleError(failureMessage(r.failure));
      }
      setScheduleLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [selectedDoctorId, scheduleReloadKey]);

  const reload = () => setReloadKey((k) => k + 1);
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];
  const filterDepartments = allDepartments.filter(
    (d) => !hospitalFilter || d.hospitalCode === hospitalFilter,
  );
  const formDepartments = allDepartments.filter(
    (d) => !form.hospitalCode || d.hospitalCode === form.hospitalCode,
  );

  function openNewDoctor() {
    setEditingId(null);
    setForm({
      ...EMPTY_DOCTOR_FORM,
      hospitalCode: hospitalFilter || hospitals[0]?.hospitalCode || '',
    });
    setFormError(null);
    setFormOpen(true);
  }

  function openEditDoctor(d: AdminDoctor) {
    setEditingId(d.id);
    setForm({
      hospitalCode: d.hospitalCode,
      departmentId: String(d.departmentId),
      userId: d.userId == null ? '' : String(d.userId),
      name: d.name,
      title: d.title ?? '',
      specialty: d.specialty ?? '',
      intro: d.intro ?? '',
      enabled: d.enabled,
    });
    setFormError(null);
    setFormOpen(true);
  }

  async function submitDoctor() {
    setFormError(null);
    if (!form.hospitalCode) {
      setFormError('请选择院区');
      return;
    }
    if (!form.departmentId) {
      setFormError('请选择所属科室');
      return;
    }
    if (!form.name.trim()) {
      setFormError('医生姓名必填');
      return;
    }
    let userId: number | null = null;
    if (form.userId.trim()) {
      const parsed = Number(form.userId.trim());
      if (!Number.isInteger(parsed) || parsed <= 0) {
        setFormError('绑定的用户 ID 必须是正整数');
        return;
      }
      userId = parsed;
    }

    const input = {
      hospitalCode: form.hospitalCode,
      departmentId: Number(form.departmentId),
      userId,
      name: form.name.trim(),
      title: form.title.trim() || null,
      specialty: form.specialty.trim() || null,
      intro: form.intro.trim() || null,
      enabled: form.enabled,
    };

    setSaving(true);
    const r =
      editingId == null
        ? await createAdminDoctor(input)
        : await updateAdminDoctor(editingId, input);
    setSaving(false);

    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    setFormOpen(false);
    setEditingId(null);
    setForm(EMPTY_DOCTOR_FORM);
    if (editingId == null) setPage(1);
    reload();
  }

  async function removeDoctor(d: AdminDoctor) {
    const yes = window.confirm(
      `确定删除医生「${d.name}」吗？其名下排班也会一并逻辑删除。`,
    );
    if (!yes) return;
    const r = await deleteAdminDoctor(d.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    if (selectedDoctorId === d.id) {
      setSelectedDoctor(null);
      setScheduleFormOpen(false);
      setEditingScheduleId(null);
    }
    if (editingId === d.id) {
      setFormOpen(false);
      setEditingId(null);
    }
    reload();
  }

  function openNewSchedule() {
    setEditingScheduleId(null);
    setScheduleForm(emptyScheduleForm());
    setScheduleFormError(null);
    setScheduleFormOpen(true);
  }

  function openEditSchedule(s: AdminDoctorSchedule) {
    setEditingScheduleId(s.id);
    setScheduleForm({
      workDate: s.workDate,
      period: s.period === 'PM' ? 'PM' : 'AM',
      totalSlots: String(s.totalSlots),
      remainingSlots: String(s.remainingSlots),
      enabled: s.enabled,
    });
    setScheduleFormError(null);
    setScheduleFormOpen(true);
  }

  async function submitSchedule() {
    if (!selectedDoctorId) return;
    setScheduleFormError(null);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(scheduleForm.workDate)) {
      setScheduleFormError('请选择排班日期');
      return;
    }
    const totalSlots = Number(scheduleForm.totalSlots);
    const remainingSlots = Number(scheduleForm.remainingSlots);
    if (!Number.isInteger(totalSlots) || totalSlots < 0) {
      setScheduleFormError('总号源必须是非负整数');
      return;
    }
    if (!Number.isInteger(remainingSlots) || remainingSlots < 0) {
      setScheduleFormError('剩余号源必须是非负整数');
      return;
    }
    if (remainingSlots > totalSlots) {
      setScheduleFormError('剩余号源不能大于总号源');
      return;
    }

    const input = {
      doctorId: selectedDoctorId,
      workDate: scheduleForm.workDate,
      period: scheduleForm.period,
      totalSlots,
      remainingSlots,
      enabled: scheduleForm.enabled,
    };

    setScheduleSaving(true);
    const r =
      editingScheduleId == null
        ? await createAdminDoctorSchedule(selectedDoctorId, input)
        : await updateAdminDoctorSchedule(editingScheduleId, input);
    setScheduleSaving(false);

    if (!r.ok) {
      setScheduleFormError(failureMessage(r.failure));
      return;
    }

    setScheduleFormOpen(false);
    setEditingScheduleId(null);
    setScheduleForm(emptyScheduleForm());
    setScheduleReloadKey((k) => k + 1);
    reload();
  }

  async function removeSchedule(s: AdminDoctorSchedule) {
    const yes = window.confirm(`确定删除 ${s.workDate} ${periodLabel(s.period)} 的排班吗？`);
    if (!yes) return;
    const r = await deleteAdminDoctorSchedule(s.id);
    if (!r.ok) {
      setScheduleError(failureMessage(r.failure));
      return;
    }
    if (editingScheduleId === s.id) {
      setScheduleFormOpen(false);
      setEditingScheduleId(null);
    }
    setScheduleReloadKey((k) => k + 1);
  }

  return (
    <AdminShell
      title="医生管理"
      subtitle="维护医生资料、绑定医生账号并管理排班号源"
      action={
        <Button
          variant={formOpen ? 'secondary' : 'primary'}
          onClick={() => (formOpen ? setFormOpen(false) : openNewDoctor())}
        >
          {formOpen ? '收起表单' : '新建医生'}
        </Button>
      }
    >
      {formOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新建医生' : `编辑医生 #${editingId}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-2">
            <AdminField label="院区">
              <select
                className={adminFieldClass}
                value={form.hospitalCode}
                onChange={(e) =>
                  setForm({ ...form, hospitalCode: e.target.value, departmentId: '' })
                }
              >
                <option value="">请选择院区</option>
                {hospitals.map((h) => (
                  <option key={h.hospitalCode} value={h.hospitalCode}>
                    {h.name}（{h.hospitalCode}）
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="所属科室">
              <select
                className={adminFieldClass}
                value={form.departmentId}
                onChange={(e) => setForm({ ...form, departmentId: e.target.value })}
              >
                <option value="">请选择科室</option>
                {formDepartments.map((d) => (
                  <option key={d.id} value={String(d.id)}>
                    {d.name}
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="医生姓名" hint="必填，患者端展示">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="例如 王医生（演示）"
              />
            </AdminField>
            <AdminField label="职称">
              <input
                className={adminFieldClass}
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="主任医师 / 副主任医师 / 主治医师"
              />
            </AdminField>
            <AdminField label="擅长领域">
              <input
                className={adminFieldClass}
                value={form.specialty}
                onChange={(e) => setForm({ ...form, specialty: e.target.value })}
                placeholder="例如 高血压、冠心病"
              />
            </AdminField>
            <AdminField label="绑定医生账号 ID" hint="选填；必须是角色为 DOCTOR 的用户 ID">
              <input
                className={adminFieldClass}
                type="number"
                value={form.userId}
                onChange={(e) => setForm({ ...form, userId: e.target.value })}
                placeholder="不填表示仅用于目录展示"
              />
            </AdminField>
            <AdminField label="简介" className="md:col-span-2">
              <textarea
                className={adminTextareaClass}
                rows={3}
                value={form.intro}
                onChange={(e) => setForm({ ...form, intro: e.target.value })}
                placeholder="医生从业背景与诊疗特色"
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
            <Button onClick={() => void submitDoctor()} disabled={saving}>
              {saving ? '保存中…' : '保存'}
            </Button>
            <Button variant="ghost" onClick={() => setFormOpen(false)} disabled={saving}>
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
              placeholder="搜医生姓名 / 职称 / 擅长"
              aria-label="搜索医生"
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
              setDepartmentFilter('');
            }}
          >
            <option value="">全部院区</option>
            {hospitals.map((h) => (
              <option key={h.hospitalCode} value={h.hospitalCode}>
                {h.name}
              </option>
            ))}
          </select>
          <select
            className={adminFieldClass + ' w-auto shrink-0'}
            value={departmentFilter}
            aria-label="按科室筛选"
            onChange={(e) => {
              setPage(1);
              setDepartmentFilter(e.target.value);
            }}
          >
            <option value="">全部科室</option>
            {filterDepartments.map((d) => (
              <option key={d.id} value={String(d.id)}>
                {d.name}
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
            <div className="text-sm text-gray-600">还没有医生</div>
            <div className="mt-1 text-xs text-gray-400">
              {query || hospitalFilter || departmentFilter
                ? '换个关键词或清掉筛选试试'
                : '点右上角「新建医生」添加第一位'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[820px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">医生</th>
                  <th className="px-3 py-2 font-medium">院区 / 科室</th>
                  <th className="px-3 py-2 font-medium">擅长</th>
                  <th className="px-3 py-2 font-medium">账号</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((d) => {
                  const selected = selectedDoctorId === d.id;
                  return (
                    <tr
                      key={d.id}
                      className={
                        'border-b border-gray-100 last:border-0 ' +
                        (selected ? 'bg-brand-50/40' : '')
                      }
                    >
                      <td className="px-3 py-2.5">
                        <div className="font-medium text-gray-900">{d.name}</div>
                        {d.title ? <div className="mt-0.5 text-xs text-gray-500">{d.title}</div> : null}
                      </td>
                      <td className="px-3 py-2.5 text-gray-600">
                        <div>{d.hospitalName || d.hospitalCode}</div>
                        <div className="mt-0.5 text-xs text-gray-400">
                          {d.departmentName ?? '—'}
                        </div>
                      </td>
                      <td className="max-w-[220px] truncate px-3 py-2.5 text-gray-600">
                        {d.specialty || '—'}
                      </td>
                      <td className="px-3 py-2.5 tabular-nums text-gray-500">
                        {d.userId == null ? '—' : `#${d.userId}`}
                      </td>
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
                          <Button
                            size="sm"
                            variant={selected ? 'primary' : 'secondary'}
                            onClick={() => {
                              setSelectedDoctor(d);
                              setScheduleFormOpen(false);
                              setEditingScheduleId(null);
                            }}
                          >
                            {selected ? '管理中' : '排班'}
                          </Button>
                          <Button size="sm" variant="secondary" onClick={() => openEditDoctor(d)}>
                            编辑
                          </Button>
                          <Button size="sm" variant="danger" onClick={() => void removeDoctor(d)}>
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

      {/* ---------- 排班管理 ---------- */}
      {selectedDoctor ? (
        <Card className="mt-4">
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <SectionTitle className="mb-0">
                {selectedDoctor.name} 的排班
              </SectionTitle>
              <p className="mt-1 text-xs text-gray-500">
                {selectedDoctor.hospitalName || selectedDoctor.hospitalCode} ·{' '}
                {selectedDoctor.departmentName ?? '未分科'}
              </p>
            </div>
            <Button
              size="sm"
              variant={scheduleFormOpen ? 'secondary' : 'primary'}
              onClick={() => (scheduleFormOpen ? setScheduleFormOpen(false) : openNewSchedule())}
            >
              {scheduleFormOpen ? '收起排班表单' : '新建排班'}
            </Button>
          </div>

          {scheduleFormOpen ? (
            <div className="mt-3 rounded-xl border border-gray-200 bg-gray-50/60 p-3">
              <div className="grid gap-2.5 md:grid-cols-3">
                <AdminField label="排班日期">
                  <input
                    className={adminFieldClass}
                    type="date"
                    value={scheduleForm.workDate}
                    onChange={(e) => setScheduleForm({ ...scheduleForm, workDate: e.target.value })}
                  />
                </AdminField>
                <AdminField label="时段">
                  <select
                    className={adminFieldClass}
                    value={scheduleForm.period}
                    onChange={(e) =>
                      setScheduleForm({
                        ...scheduleForm,
                        period: e.target.value === 'PM' ? 'PM' : 'AM',
                      })
                    }
                  >
                    <option value="AM">上午（08:30）</option>
                    <option value="PM">下午（14:00）</option>
                  </select>
                </AdminField>
                <AdminField label="启用状态">
                  <select
                    className={adminFieldClass}
                    value={scheduleForm.enabled ? 'true' : 'false'}
                    onChange={(e) =>
                      setScheduleForm({ ...scheduleForm, enabled: e.target.value === 'true' })
                    }
                  >
                    <option value="true">启用</option>
                    <option value="false">停用</option>
                  </select>
                </AdminField>
                <AdminField label="总号源">
                  <input
                    className={adminFieldClass}
                    type="number"
                    min={0}
                    value={scheduleForm.totalSlots}
                    onChange={(e) =>
                      setScheduleForm({ ...scheduleForm, totalSlots: e.target.value })
                    }
                  />
                </AdminField>
                <AdminField label="剩余号源" hint="不能大于总号源">
                  <input
                    className={adminFieldClass}
                    type="number"
                    min={0}
                    value={scheduleForm.remainingSlots}
                    onChange={(e) =>
                      setScheduleForm({ ...scheduleForm, remainingSlots: e.target.value })
                    }
                  />
                </AdminField>
              </div>

              {scheduleFormError ? (
                <Callout tone="critical" dense className="mt-2.5">
                  {scheduleFormError}
                </Callout>
              ) : null}

              <div className="mt-3 flex gap-2">
                <Button size="sm" onClick={() => void submitSchedule()} disabled={scheduleSaving}>
                  {scheduleSaving ? '保存中…' : editingScheduleId == null ? '新建排班' : '保存修改'}
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() => setScheduleFormOpen(false)}
                  disabled={scheduleSaving}
                >
                  取消
                </Button>
              </div>
            </div>
          ) : null}

          {scheduleError ? (
            <Callout tone="critical" dense className="mt-2.5">
              {scheduleError}
            </Callout>
          ) : null}

          {scheduleLoading ? (
            <p className="mt-3 text-xs text-gray-400">正在加载排班…</p>
          ) : schedules.length === 0 ? (
            <p className="mt-3 rounded-lg border border-gray-200 bg-gray-50 px-3 py-3 text-sm text-gray-600">
              这位医生还没有排班，点「新建排班」添加。
            </p>
          ) : (
            <div className="mt-3 overflow-x-auto">
              <table className="w-full min-w-[620px] border-collapse text-left text-sm">
                <thead>
                  <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                    <th className="px-3 py-2 font-medium">日期</th>
                    <th className="px-3 py-2 font-medium">时段</th>
                    <th className="px-3 py-2 font-medium">总号源</th>
                    <th className="px-3 py-2 font-medium">剩余号源</th>
                    <th className="px-3 py-2 font-medium">状态</th>
                    <th className="px-3 py-2 text-right font-medium">操作</th>
                  </tr>
                </thead>
                <tbody>
                  {schedules.map((s) => (
                    <tr key={s.id} className="border-b border-gray-100 last:border-0">
                      <td className="px-3 py-2 tabular-nums text-gray-800">{s.workDate}</td>
                      <td className="px-3 py-2 text-gray-600">{periodLabel(s.period)}</td>
                      <td className="px-3 py-2 tabular-nums text-gray-600">{s.totalSlots}</td>
                      <td className="px-3 py-2 tabular-nums text-gray-600">{s.remainingSlots}</td>
                      <td className="px-3 py-2">
                        <span
                          className={
                            'inline-flex rounded-full px-2.5 py-0.5 text-xs font-medium ' +
                            (s.enabled ? 'bg-done-soft text-done' : 'bg-gray-100 text-gray-500')
                          }
                        >
                          {s.enabled ? '已启用' : '已停用'}
                        </span>
                      </td>
                      <td className="px-3 py-2 text-right">
                        <div className="inline-flex gap-2">
                          <Button size="sm" variant="secondary" onClick={() => openEditSchedule(s)}>
                            编辑
                          </Button>
                          <Button size="sm" variant="danger" onClick={() => void removeSchedule(s)}>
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
      ) : null}
    </AdminShell>
  );
}
