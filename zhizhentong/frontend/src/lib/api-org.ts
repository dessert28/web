/* ------------------------------------------------------------------
 * 组织目录与预约挂号 API
 *
 * 与 api.ts 共用同一个 request()：公开目录（/api/directory/**）与管理端
 * 组织接口（/api/admin/departments、/api/admin/doctors）都在这里。
 * 失败仍返回结构化 BackendResult，不抛异常。
 * ------------------------------------------------------------------ */

import { request } from './api';
import type { BackendResult, PageData } from './api';

/* ============================ 类型 ============================ */

export interface DirectoryHospital {
  hospitalCode: string;
  name: string;
  level?: string | null;
  city?: string | null;
  departmentCount: number;
  doctorCount: number;
}

export interface DirectoryDepartment {
  id: number;
  hospitalCode: string;
  hospitalName: string;
  name: string;
  description?: string | null;
  location?: string | null;
  doctorCount: number;
  enabled: boolean;
}

export interface DoctorSlot {
  scheduleId: number;
  doctorId: number;
  workDate: string;
  period: 'AM' | 'PM' | string;
  /** ISO 时间，如 2026-12-17T08:30:00 */
  visitTime: string;
  totalSlots: number;
  remainingSlots: number;
}

export interface DirectoryDoctor {
  id: number;
  userId?: number | null;
  hospitalCode: string;
  hospitalName: string;
  departmentId: number;
  departmentName?: string | null;
  name: string;
  title?: string | null;
  specialty?: string | null;
  intro?: string | null;
  enabled: boolean;
  /** 仅详情接口返回：未来排班列表 */
  schedules?: DoctorSlot[];
}

export interface AdminDepartment {
  id: number;
  hospitalCode: string;
  hospitalName?: string | null;
  name: string;
  description?: string | null;
  location?: string | null;
  sortOrder: number;
  enabled: boolean;
}

export interface AdminDoctor {
  id: number;
  userId?: number | null;
  hospitalCode: string;
  hospitalName?: string | null;
  departmentId: number;
  departmentName?: string | null;
  name: string;
  title?: string | null;
  specialty?: string | null;
  intro?: string | null;
  enabled: boolean;
}

export interface AdminDoctorSchedule {
  id: number;
  doctorId: number;
  workDate: string;
  period: 'AM' | 'PM' | string;
  totalSlots: number;
  remainingSlots: number;
  enabled: boolean;
}

export interface AdminDepartmentInput {
  hospitalCode: string;
  name: string;
  description?: string | null;
  location?: string | null;
  sortOrder?: number | null;
  enabled?: boolean;
}

export interface AdminDoctorInput {
  hospitalCode: string;
  departmentId: number;
  userId?: number | null;
  name: string;
  title?: string | null;
  specialty?: string | null;
  intro?: string | null;
  enabled?: boolean;
}

export interface AdminDoctorScheduleInput {
  doctorId: number;
  workDate: string;
  period: 'AM' | 'PM';
  totalSlots: number;
  remainingSlots: number;
  enabled?: boolean;
}

/* ============================ 查询串辅助 ============================ */

function toQuery(params: Record<string, string | number | undefined>): string {
  const q = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === '') continue;
    q.set(key, String(value));
  }
  const s = q.toString();
  return s ? `?${s}` : '';
}

/* ============================ 公开目录 ============================ */

export function listDirectoryHospitals() {
  return request<DirectoryHospital[]>('/api/directory/hospitals');
}

export function listDirectoryDepartments(
  params: { hospitalCode?: string; keyword?: string } = {},
): Promise<BackendResult<DirectoryDepartment[]>> {
  return request<DirectoryDepartment[]>(
    `/api/directory/departments${toQuery({
      hospitalCode: params.hospitalCode,
      keyword: params.keyword,
    })}`,
  );
}

/** 其他切片会直接 import 这个精确签名，不要改函数名与参数形状 */
export function listDirectoryDoctors(params?: {
  hospitalCode?: string;
  departmentId?: number;
  keyword?: string;
}): Promise<BackendResult<DirectoryDoctor[]>> {
  return request<DirectoryDoctor[]>(
    `/api/directory/doctors${toQuery({
      hospitalCode: params?.hospitalCode,
      departmentId: params?.departmentId,
      keyword: params?.keyword,
    })}`,
  );
}

export function getDirectoryDoctor(id: number) {
  return request<DirectoryDoctor>(`/api/directory/doctors/${id}`);
}

export function listDoctorSlots(doctorId: number, date?: string) {
  return request<DoctorSlot[]>(
    `/api/directory/doctors/${doctorId}/slots${toQuery({ date })}`,
  );
}

/* ============================ 管理端 · 科室 ============================ */

export function listAdminDepartments(
  params: {
    hospitalCode?: string;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
) {
  return request<PageData<AdminDepartment>>(
    `/api/admin/departments${toQuery({
      hospitalCode: params.hospitalCode,
      keyword: params.keyword,
      page: params.page ?? 1,
      size: params.size ?? 20,
    })}`,
  );
}

export function createAdminDepartment(input: AdminDepartmentInput) {
  return request<{ id: number }>('/api/admin/departments', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminDepartment(id: number, input: AdminDepartmentInput) {
  return request<null>(`/api/admin/departments/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminDepartment(id: number) {
  return request<null>(`/api/admin/departments/${id}`, { method: 'DELETE' });
}

/* ============================ 管理端 · 医生 ============================ */

export function listAdminDoctors(
  params: {
    hospitalCode?: string;
    departmentId?: number;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
) {
  return request<PageData<AdminDoctor>>(
    `/api/admin/doctors${toQuery({
      hospitalCode: params.hospitalCode,
      departmentId: params.departmentId,
      keyword: params.keyword,
      page: params.page ?? 1,
      size: params.size ?? 20,
    })}`,
  );
}

export function createAdminDoctor(input: AdminDoctorInput) {
  return request<{ id: number }>('/api/admin/doctors', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminDoctor(id: number, input: AdminDoctorInput) {
  return request<null>(`/api/admin/doctors/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminDoctor(id: number) {
  return request<null>(`/api/admin/doctors/${id}`, { method: 'DELETE' });
}

/* ============================ 管理端 · 排班 ============================ */

export function listAdminDoctorSchedules(doctorId: number) {
  return request<AdminDoctorSchedule[]>(`/api/admin/doctors/${doctorId}/schedules`);
}

export function createAdminDoctorSchedule(
  doctorId: number,
  input: AdminDoctorScheduleInput,
) {
  return request<{ id: number }>(`/api/admin/doctors/${doctorId}/schedules`, {
    method: 'POST',
    body: JSON.stringify({ ...input, doctorId }),
  });
}

export function updateAdminDoctorSchedule(
  id: number,
  input: AdminDoctorScheduleInput,
) {
  return request<null>(`/api/admin/doctor-schedules/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminDoctorSchedule(id: number) {
  return request<null>(`/api/admin/doctor-schedules/${id}`, { method: 'DELETE' });
}
