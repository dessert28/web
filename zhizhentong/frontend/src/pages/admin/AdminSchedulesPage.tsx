/* ------------------------------------------------------------------
 * 排班与号源
 *
 * web 版本（Spring Boot 单体）后端按医生维护排班：
 *   GET/POST  /api/admin/doctors/{doctorId}/schedules
 *   PUT/DELETE /api/admin/doctor-schedules/{id}
 * 每条排班对应「日期 + AM/PM 时段」，有总号源与剩余号源两列。
 * 页面视觉沿用 zhidao 版本的 AdminShell 表格 + 表单布局。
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
import {
  createDoctorSchedule,
  deleteDoctorSchedule,
  failureMessage,
  listAdminDoctors,
  listDoctorSchedules,
  updateDoctorSchedule,
  type AdminDoctor,
  type AdminSchedule,
} from '../../lib/api';

interface FormState {
  id: number | null;
  doctorId: string;
  workDate: string;
  period: 'AM' | 'PM';
  totalSlots: string;
  remainingSlots: string;
  enabled: boolean;
}

const TODAY = new Date().toLocaleDateString('sv-SE');

const EMPTY: FormState = {
  id: null,
  doctorId: '',
  workDate: TODAY,
  period: 'AM',
  totalSlots: '10',
  remainingSlots: '10',
  enabled: true,
};

export default function AdminSchedulesPage() {
  const [doctors, setDoctors] = useState<AdminDoctor[]>([]);
  const [selectedDoctorId, setSelectedDoctorId] = useState('');
  const [schedules, setSchedules] = useState<AdminSchedule[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);
  const [formOpen, setFormOpen] = useState(false);
  const [form, setForm] = useState<FormState>(EMPTY);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    void (async () => {
      const r = await listAdminDoctors();
      if (!alive) return;
      if (r.ok) {
        setDoctors(r.data);
        setSelectedDoctorId((prev) => {
          if (prev && r.data.some((d) => String(d.id) === prev)) return prev;
          return r.data[0] ? String(r.data[0].id) : '';
        });
      } else {
        setDoctors([]);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [reloadKey]);

  useEffect(() => {
    let alive = true;
    if (!selectedDoctorId) {
      setSchedules([]);
      setLoading(false);
      return () => {
        alive = false;
      };
    }
    setLoading(true);
    setError(null);
    void (async () => {
      const r = await listDoctorSchedules(Number(selectedDoctorId));
      if (!alive) return;
      if (r.ok) setSchedules(r.data);
      else {
        setSchedules([]);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [selectedDoctorId, reloadKey]);

  const selectedDoctor = doctors.find((d) => String(d.id) === selectedDoctorId);

  function openCreate() {
    setForm({ ...EMPTY, doctorId: selectedDoctorId });
    setFormError(null);
    setFormOpen(true);
  }

  function openEdit(s: AdminSchedule) {
    setForm({
      id: s.id,
      doctorId: String(s.doctorId),
      workDate: s.workDate,
      period: s.period === 'PM' ? 'PM' : 'AM',
      totalSlots: String(s.totalSlots),
      remainingSlots: String(s.remainingSlots),
      enabled: s.enabled,
    });
    setFormError(null);
    setFormOpen(true);
  }

  async function submit() {
    setFormError(null);
    const doctorId = Number(form.doctorId || selectedDoctorId);
    const totalSlots = Number(form.totalSlots);
    const remainingSlots = Number(form.remainingSlots);
    if (!Number.isFinite(doctorId) || doctorId <= 0) {
      setFormError('请选择医生');
      return;
    }
    if (!form.workDate) {
      setFormError('日期必填');
      return;
    }
    if (!Number.isFinite(totalSlots) || totalSlots < 0 || !Number.isFinite(remainingSlots) || remainingSlots < 0) {
      setFormError('号源数量不能小于 0');
      return;
    }
    if (remainingSlots > totalSlots) {
      setFormError('剩余号源不能大于总号源');
      return;
    }
    setSaving(true);
    const payload = {
      doctorId,
      workDate: form.workDate,
      period: form.period,
      totalSlots,
      remainingSlots,
      enabled: form.enabled,
    };
    const r = form.id == null
      ? await createDoctorSchedule(doctorId, payload)
      : await updateDoctorSchedule(form.id, payload);
    setSaving(false);
    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }
    setFormOpen(false);
    setReloadKey((k) => k + 1);
  }

  async function toggle(s: AdminSchedule) {
    const r = await updateDoctorSchedule(s.id, {
      doctorId: s.doctorId,
      workDate: s.workDate,
      period: s.period,
      totalSlots: s.totalSlots,
      remainingSlots: s.remainingSlots,
      enabled: !s.enabled,
    });
    if (!r.ok) setError(failureMessage(r.failure));
    setReloadKey((k) => k + 1);
  }

  async function remove(s: AdminSchedule) {
    if (!window.confirm(`确定删除 ${s.workDate} ${s.period === 'PM' ? '下午' : '上午'} 的排班吗？`)) return;
    const r = await deleteDoctorSchedule(s.id);
    if (!r.ok) setError(failureMessage(r.failure));
    setReloadKey((k) => k + 1);
  }

  return (
    <AdminShell
      title="排班与号源"
      subtitle="按医生维护出诊排班；上午/下午两档，剩余号源不能超过总号源；停用即停诊"
      action={
        <Button
          variant={formOpen ? 'secondary' : 'primary'}
          onClick={() => (formOpen ? setFormOpen(false) : openCreate())}
          disabled={!selectedDoctorId}
        >
          {formOpen ? '收起表单' : '新建排班'}
        </Button>
      }
    >
      {error ? (
        <Callout tone="critical" dense title="操作未完成" className="mb-2">
          {error}
        </Callout>
      ) : null}

      <Card pad="sm" className="mb-2">
        <div className="flex flex-wrap items-end gap-2">
          <AdminField label="选择医生">
            <select
              className={adminFieldClass + ' min-w-[260px]'}
              value={selectedDoctorId}
              onChange={(e) => {
                setSelectedDoctorId(e.target.value);
                setFormOpen(false);
              }}
            >
              {doctors.length === 0 ? <option value="">暂无医生</option> : null}
              {doctors.map((d) => (
                <option key={d.id} value={String(d.id)}>
                  {d.name}
                  {d.title ? ` · ${d.title}` : ''}（{d.hospitalName || d.hospitalCode}·
                  {d.departmentName || '未分科'}）
                </option>
              ))}
            </select>
          </AdminField>
          {selectedDoctor ? (
            <div className="pb-2 text-xs text-gray-500">
              {selectedDoctor.name} · {selectedDoctor.hospitalName || selectedDoctor.hospitalCode} ·{' '}
              {selectedDoctor.departmentName || '未分科'}
            </div>
          ) : null}
        </div>
      </Card>

      {formOpen ? (
        <Card className="mb-3">
          <SectionTitle>{form.id == null ? '新建排班' : `编辑排班 #${form.id}`}</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-4">
            <AdminField label="日期">
              <input
                type="date"
                className={adminFieldClass}
                value={form.workDate}
                onChange={(e) => setForm({ ...form, workDate: e.target.value })}
              />
            </AdminField>
            <AdminField label="时段">
              <select
                className={adminFieldClass}
                value={form.period}
                onChange={(e) =>
                  setForm({ ...form, period: e.target.value === 'PM' ? 'PM' : 'AM' })
                }
              >
                <option value="AM">上午（AM）</option>
                <option value="PM">下午（PM）</option>
              </select>
            </AdminField>
            <AdminField label="总号源">
              <input
                className={adminFieldClass}
                value={form.totalSlots}
                onChange={(e) => setForm({ ...form, totalSlots: e.target.value })}
                inputMode="numeric"
              />
            </AdminField>
            <AdminField label="剩余号源" hint="不能大于总号源">
              <input
                className={adminFieldClass}
                value={form.remainingSlots}
                onChange={(e) => setForm({ ...form, remainingSlots: e.target.value })}
                inputMode="numeric"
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

      <Card pad="none" className="overflow-hidden">
        {loading ? (
          <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
        ) : !selectedDoctorId ? (
          <div className="py-12 text-center text-xs text-gray-400">请先创建医生档案</div>
        ) : schedules.length === 0 ? (
          <div className="py-12 text-center text-xs text-gray-400">该医生还没有排班</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[680px] border-collapse text-left text-xs">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-gray-500">
                  <th className="px-3 py-2 font-medium">医生</th>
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
                    <td className="px-3 py-2 text-gray-800">{selectedDoctor?.name ?? `医生 #${s.doctorId}`}</td>
                    <td className="px-3 py-2 tabular-nums text-gray-700">{s.workDate}</td>
                    <td className="px-3 py-2 text-gray-600">{s.period === 'PM' ? '下午' : '上午'}</td>
                    <td className="px-3 py-2 tabular-nums text-gray-600">{s.totalSlots}</td>
                    <td className="px-3 py-2 tabular-nums text-gray-600">{s.remainingSlots}</td>
                    <td className="px-3 py-2">
                      <button
                        type="button"
                        onClick={() => void toggle(s)}
                        className={
                          'rounded-full px-2 py-0.5 ' +
                          (s.enabled ? 'bg-done-soft text-done' : 'bg-gray-100 text-gray-500')
                        }
                      >
                        {s.enabled ? '出诊' : '停诊'}
                      </button>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <div className="flex justify-end gap-1.5">
                        <Button size="sm" variant="secondary" onClick={() => openEdit(s)}>
                          编辑
                        </Button>
                        <Button size="sm" variant="danger" onClick={() => void remove(s)}>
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
