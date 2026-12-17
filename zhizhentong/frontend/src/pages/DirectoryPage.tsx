/* ------------------------------------------------------------------
 * 医院与医生目录（公开页）
 *
 * 未登录也能浏览：医院卡片 → 科室筛选 → 医生卡片 → 查看医生未来 7 天号源。
 * 所有请求都用结构化 BackendResult 处理，失败时只显示友好提示，不抛异常。
 * 点击号源跳转到挂号页并带上院区/科室/日期/时段参数，由挂号页复用原确认链路。
 * ------------------------------------------------------------------ */

import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { PageHeader } from '../components/ui/PageHeader';
import { Card } from '../components/ui/Card';
import { Callout } from '../components/ui/Callout';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Stat } from '../components/ui/Stat';
import { Button, buttonClass } from '../components/ui/Button';
import { failureMessage, type BackendFailure } from '../lib/api';
import {
  getDirectoryDoctor,
  listDirectoryDepartments,
  listDirectoryDoctors,
  listDirectoryHospitals,
  type DirectoryDepartment,
  type DirectoryDoctor,
  type DirectoryHospital,
  type DoctorSlot,
} from '../lib/api-org';

const WEEKDAY = ['日', '一', '二', '三', '四', '五', '六'];

function formatDay(dateStr: string): string {
  const [y, m, d] = dateStr.split('-').map(Number);
  if (!y || !m || !d) return dateStr;
  const dt = new Date(y, m - 1, d);
  return `${m}月${d}日 周${WEEKDAY[dt.getDay()]}`;
}

function friendlyFailure(label: string, failure: BackendFailure): string {
  if (failure.kind === 'unreachable') {
    return '目录服务暂时连不上，请确认后端已启动后重试。';
  }
  if (failure.kind === 'unauthorized') {
    return '登录状态已失效，请重新登录后再试。';
  }
  return `${label}加载失败：${failureMessage(failure)}`;
}

export default function DirectoryPage() {
  const [hospitals, setHospitals] = useState<DirectoryHospital[]>([]);
  const [departments, setDepartments] = useState<DirectoryDepartment[]>([]);
  const [doctors, setDoctors] = useState<DirectoryDoctor[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedHospital, setSelectedHospital] = useState('');
  const [selectedDepartmentId, setSelectedDepartmentId] = useState<number | null>(null);

  const [selectedDoctor, setSelectedDoctor] = useState<DirectoryDoctor | null>(null);
  const [doctorDetail, setDoctorDetail] = useState<DirectoryDoctor | null>(null);
  const [loadingDoctor, setLoadingDoctor] = useState(false);
  const [doctorError, setDoctorError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);

    void (async () => {
      try {
        const [h, d, doc] = await Promise.all([
          listDirectoryHospitals(),
          listDirectoryDepartments(),
          listDirectoryDoctors(),
        ]);
        if (!alive) return;

        if (h.ok) setHospitals(h.data);
        if (d.ok) setDepartments(d.data);
        if (doc.ok) setDoctors(doc.data);

        const failures: string[] = [];
        if (!h.ok) failures.push(friendlyFailure('医院目录', h.failure));
        if (!d.ok) failures.push(friendlyFailure('科室目录', d.failure));
        if (!doc.ok) failures.push(friendlyFailure('医生目录', doc.failure));
        if (failures.length > 0) setError(failures[0]!);
      } catch {
        if (alive) setError('目录加载失败，请稍后重试。');
      } finally {
        if (alive) setLoading(false);
      }
    })();

    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedDoctor) {
      setDoctorDetail(null);
      setDoctorError(null);
      return;
    }
    let alive = true;
    setLoadingDoctor(true);
    setDoctorError(null);
    setDoctorDetail(null);

    void (async () => {
      try {
        const r = await getDirectoryDoctor(selectedDoctor.id);
        if (!alive) return;
        if (r.ok) setDoctorDetail(r.data);
        else setDoctorError(friendlyFailure('医生详情', r.failure));
      } catch {
        if (alive) setDoctorError('医生详情加载失败，请稍后重试。');
      } finally {
        if (alive) setLoadingDoctor(false);
      }
    })();

    return () => {
      alive = false;
    };
  }, [selectedDoctor]);

  const visibleDepartments = useMemo(
    () => departments.filter((d) => !selectedHospital || d.hospitalCode === selectedHospital),
    [departments, selectedHospital],
  );

  const visibleDoctors = useMemo(
    () =>
      doctors.filter((d) => {
        if (selectedHospital && d.hospitalCode !== selectedHospital) return false;
        if (selectedDepartmentId != null && d.departmentId !== selectedDepartmentId) return false;
        return true;
      }),
    [doctors, selectedHospital, selectedDepartmentId],
  );

  const scheduleDays = useMemo(() => {
    const map = new Map<string, DoctorSlot[]>();
    for (const s of doctorDetail?.schedules ?? []) {
      const list = map.get(s.workDate) ?? [];
      list.push(s);
      map.set(s.workDate, list);
    }
    return Array.from(map.entries())
      .sort(([a], [b]) => a.localeCompare(b))
      .slice(0, 7)
      .map(([date, slots]) => ({
        date,
        slots: [...slots].sort((a, b) => a.period.localeCompare(b.period)),
      }));
  }, [doctorDetail]);

  function selectHospital(code: string) {
    const next = selectedHospital === code ? '' : code;
    setSelectedHospital(next);
    const dep = departments.find((d) => d.id === selectedDepartmentId);
    if (dep && next && dep.hospitalCode !== next) setSelectedDepartmentId(null);
  }

  function selectDoctor(d: DirectoryDoctor) {
    setSelectedDoctor(selectedDoctor?.id === d.id ? null : d);
  }

  return (
    <div className="space-y-5">
      <PageHeader
        title="医院与医生"
        subtitle="先浏览院区、科室与医生介绍；选好医生和号源后再登录预约。"
      />

      {error ? (
        <Callout tone="alert" title="部分目录暂时不可用" dense>
          {error}
        </Callout>
      ) : null}

      {/* ---------- 医院 ---------- */}
      <section>
        <SectionTitle count={`${hospitals.length} 家院区`}>选择医院</SectionTitle>
        {loading ? (
          <div className="grid gap-3 sm:grid-cols-2">
            {[0, 1].map((i) => (
              <div key={i} className="h-32 animate-pulse rounded-2xl bg-gray-100" />
            ))}
          </div>
        ) : hospitals.length === 0 ? (
          <p className="rounded-xl border border-gray-200 bg-surface px-3 py-3 text-sm text-gray-500">
            暂无可浏览的院区信息。
          </p>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2">
            {hospitals.map((h) => {
              const active = selectedHospital === h.hospitalCode;
              return (
                <Card
                  key={h.hospitalCode}
                  className={active ? 'border-brand-400 bg-brand-50/40' : ''}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <h3 className="text-sm font-semibold text-gray-900">{h.name}</h3>
                      <p className="mt-0.5 text-xs text-gray-500">
                        {[h.level, h.city].filter(Boolean).join(' · ') || h.hospitalCode}
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant={active ? 'primary' : 'secondary'}
                      onClick={() => selectHospital(h.hospitalCode)}
                    >
                      {active ? '已选院区' : '查看该院区'}
                    </Button>
                  </div>
                  <div className="mt-3 grid grid-cols-2 gap-2">
                    <Stat label="科室" value={h.departmentCount} />
                    <Stat label="医生" value={h.doctorCount} />
                  </div>
                </Card>
              );
            })}
          </div>
        )}
      </section>

      {/* ---------- 科室筛选 ---------- */}
      <section>
        <SectionTitle>按科室筛选</SectionTitle>
        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => setSelectedDepartmentId(null)}
            className={
              'rounded-lg border px-3 py-1.5 text-sm transition-colors ' +
              (selectedDepartmentId == null
                ? 'border-brand-500 bg-action text-white'
                : 'border-gray-200 bg-surface text-gray-700 hover:border-gray-300')
            }
          >
            全部科室
          </button>
          {visibleDepartments.map((d) => {
            const active = selectedDepartmentId === d.id;
            return (
              <button
                key={d.id}
                type="button"
                onClick={() => setSelectedDepartmentId(active ? null : d.id)}
                className={
                  'rounded-lg border px-3 py-1.5 text-sm transition-colors ' +
                  (active
                    ? 'border-brand-500 bg-action text-white'
                    : 'border-gray-200 bg-surface text-gray-700 hover:border-gray-300')
                }
              >
                {d.name}
                <span className={active ? 'ml-1 text-2xs text-white/80' : 'ml-1 text-2xs text-gray-400'}>
                  {d.hospitalName}
                </span>
              </button>
            );
          })}
        </div>
      </section>

      {/* ---------- 医生列表 ---------- */}
      <section>
        <SectionTitle count={`${visibleDoctors.length} 位医生`}>医生</SectionTitle>
        {loading ? (
          <div className="grid gap-3 sm:grid-cols-2">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="h-28 animate-pulse rounded-2xl bg-gray-100" />
            ))}
          </div>
        ) : visibleDoctors.length === 0 ? (
          <p className="rounded-xl border border-gray-200 bg-surface px-3 py-3 text-sm text-gray-500">
            当前筛选条件下没有医生，换一个院区或科室看看。
          </p>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2">
            {visibleDoctors.map((d) => {
              const active = selectedDoctor?.id === d.id;
              return (
                <Card key={d.id} className={active ? 'border-brand-400 bg-brand-50/40' : ''}>
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <h3 className="text-sm font-semibold text-gray-900">
                        {d.name}
                        {d.title ? (
                          <span className="ml-1.5 text-xs font-normal text-gray-500">{d.title}</span>
                        ) : null}
                      </h3>
                      <p className="mt-0.5 text-xs text-gray-500">
                        {d.hospitalName} · {d.departmentName ?? '未分科'}
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant={active ? 'primary' : 'secondary'}
                      onClick={() => selectDoctor(d)}
                    >
                      {active ? '收起号源' : '查看号源'}
                    </Button>
                  </div>
                  {d.specialty ? (
                    <p className="mt-2 text-xs leading-relaxed text-gray-600">
                      <span className="text-gray-400">擅长：</span>
                      {d.specialty}
                    </p>
                  ) : null}
                  {d.intro ? (
                    <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-gray-500">
                      {d.intro}
                    </p>
                  ) : null}
                </Card>
              );
            })}
          </div>
        )}
      </section>

      {/* ---------- 选中医生未来 7 天号源 ---------- */}
      {selectedDoctor ? (
        <Card>
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <h2 className="text-base font-semibold text-gray-900">
                {selectedDoctor.name}
                {selectedDoctor.title ? (
                  <span className="ml-1.5 text-xs font-normal text-gray-500">
                    {selectedDoctor.title}
                  </span>
                ) : null}
              </h2>
              <p className="mt-1 text-xs text-gray-500">
                {selectedDoctor.hospitalName} · {selectedDoctor.departmentName ?? '未分科'}
              </p>
            </div>
            {selectedDoctor.departmentName ? (
              <Link
                to={`/booking?hospital=${encodeURIComponent(selectedDoctor.hospitalCode)}&department=${encodeURIComponent(selectedDoctor.departmentName ?? '')}`}
                className={buttonClass({ size: 'sm', variant: 'secondary' })}
              >
                按科室挂号
              </Link>
            ) : null}
          </div>

          {selectedDoctor.specialty ? (
            <p className="mt-2 text-xs leading-relaxed text-gray-600">
              <span className="text-gray-400">擅长：</span>
              {selectedDoctor.specialty}
            </p>
          ) : null}
          {selectedDoctor.intro ? (
            <p className="mt-1 text-xs leading-relaxed text-gray-500">{selectedDoctor.intro}</p>
          ) : null}

          {loadingDoctor ? (
            <p className="mt-4 text-xs text-gray-400">正在加载排班…</p>
          ) : doctorError ? (
            <Callout tone="alert" dense className="mt-4">
              {doctorError}
            </Callout>
          ) : scheduleDays.length === 0 ? (
            <p className="mt-4 rounded-lg border border-gray-200 bg-gray-50 px-3 py-3 text-sm text-gray-600">
              这位医生未来暂未排班，可以换一位医生或直接按科室挂号。
            </p>
          ) : (
            <div className="mt-4 space-y-3">
              <SectionTitle>未来 7 天号源</SectionTitle>
              {scheduleDays.map(({ date, slots }) => (
                <div key={date} className="rounded-xl border border-gray-200 bg-surface p-3">
                  <div className="text-sm font-medium text-gray-800">{formatDay(date)}</div>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {slots.map((s) => {
                      const full = s.remainingSlots <= 0;
                      const label = `${s.period === 'AM' ? '上午' : '下午'} ${s.visitTime.slice(11, 16)}`;
                      if (full) {
                        return (
                          <span
                            key={s.scheduleId}
                            className="inline-flex items-center rounded-lg border border-gray-100 bg-gray-50 px-3 py-1.5 text-xs text-gray-400"
                          >
                            {label} · 已满
                          </span>
                        );
                      }
                      return (
                        <Link
                          key={s.scheduleId}
                          to={`/booking?hospital=${encodeURIComponent(selectedDoctor.hospitalCode)}&department=${encodeURIComponent(selectedDoctor.departmentName ?? '')}&date=${encodeURIComponent(s.workDate)}&slot=${encodeURIComponent(s.visitTime)}`}
                          className="inline-flex items-center rounded-lg border border-brand-300 bg-brand-50/50 px-3 py-1.5 text-xs font-medium text-brand-700 transition-colors hover:border-brand-500"
                        >
                          {label} · 余 {s.remainingSlots}
                        </Link>
                      );
                    })}
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      ) : null}

      <p className="text-xs leading-relaxed text-gray-400">
        医生与排班为演示数据；预约需登录，号源以挂号页实时查询为准。
      </p>
    </div>
  );
}
