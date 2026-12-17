/* ------------------------------------------------------------------
 * 管理端治理与公共内容 API 客户端
 *
 * 复用 api.ts 的 request()：token、401 清凭证、失败结构化返回都走同一处。
 * 失败不抛异常，调用方按 BackendResult 分支展示提示。
 * ------------------------------------------------------------------ */

import { request, type BackendResult, type PageData } from './api';

export { failureMessage } from './api';
export type { BackendResult, PageData };

/* ============================ 类型 ============================ */

export interface AdminRole {
  id: number;
  code: string;
  name: string;
  description?: string | null;
  permissions?: string | null;
  enabled: boolean;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface AdminRoleInput {
  code: string;
  name: string;
  description?: string | null;
  permissions?: string | null;
  enabled?: boolean;
}

export interface AdminMedicine {
  id: number;
  hospitalCode?: string | null;
  name: string;
  category?: string | null;
  spec?: string | null;
  stock: number;
  price: number;
  usageCount: number;
  enabled: boolean;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface AdminMedicineInput {
  hospitalCode?: string | null;
  name: string;
  category?: string | null;
  spec?: string | null;
  stock: number;
  price: number;
  usageCount: number;
  enabled: boolean;
}

export interface MedicineUsage {
  name: string;
  usageCount: number;
}

export interface MedicineCategoryStat {
  name: string;
  value: number;
}

export interface MedicineStats {
  totalKinds: number;
  totalStock: number;
  totalUsage: number;
  topUsed: MedicineUsage[];
  categories: MedicineCategoryStat[];
}

export type WeeklyReportStatus = 'DRAFT' | 'SUBMITTED' | 'PUBLISHED';

export interface AdminWeeklyReport {
  id: number;
  hospitalCode?: string | null;
  title: string;
  weekStart: string;
  weekEnd: string;
  content: string;
  submitter?: string | null;
  status: string;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface AdminWeeklyReportInput {
  hospitalCode?: string | null;
  title: string;
  weekStart: string;
  weekEnd: string;
  content: string;
  submitter?: string | null;
  status: string;
}

/** 公开接口返回已发布周报，字段形状与管理端一致 */
export type PublicWeeklyReport = AdminWeeklyReport;

/* ============================ 角色权限 ============================ */

export function listAdminRoles(params: { keyword?: string; page?: number; size?: number } = {}) {
  const q = new URLSearchParams();
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<AdminRole>>(`/api/admin/roles?${q.toString()}`);
}

export function createAdminRole(input: AdminRoleInput) {
  return request<{ id: number }>('/api/admin/roles', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminRole(id: number, input: AdminRoleInput) {
  return request<null>(`/api/admin/roles/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminRole(id: number) {
  return request<null>(`/api/admin/roles/${id}`, { method: 'DELETE' });
}

/* ============================ 药品数据 ============================ */

export function listAdminMedicines(
  params: {
    hospitalCode?: string;
    category?: string;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
) {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  if (params.category) q.set('category', params.category);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<AdminMedicine>>(`/api/admin/medicines?${q.toString()}`);
}

export function createAdminMedicine(input: AdminMedicineInput) {
  return request<{ id: number }>('/api/admin/medicines', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminMedicine(id: number, input: AdminMedicineInput) {
  return request<null>(`/api/admin/medicines/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminMedicine(id: number) {
  return request<null>(`/api/admin/medicines/${id}`, { method: 'DELETE' });
}

/** 药品统计。hospitalCode 省略 = 全部院区汇总 */
export function getMedicineStats(hospitalCode?: string) {
  const scope = hospitalCode ? `?hospitalCode=${encodeURIComponent(hospitalCode)}` : '';
  return request<MedicineStats>(`/api/admin/stats/medicines${scope}`);
}

/* ============================ 周报 ============================ */

export function listAdminWeeklyReports(
  params: {
    hospitalCode?: string;
    status?: string;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
) {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  if (params.status) q.set('status', params.status);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<AdminWeeklyReport>>(`/api/admin/weekly-reports?${q.toString()}`);
}

export function createAdminWeeklyReport(input: AdminWeeklyReportInput) {
  return request<{ id: number }>('/api/admin/weekly-reports', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminWeeklyReport(id: number, input: AdminWeeklyReportInput) {
  return request<null>(`/api/admin/weekly-reports/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminWeeklyReport(id: number) {
  return request<null>(`/api/admin/weekly-reports/${id}`, { method: 'DELETE' });
}

/** 公开：已发布周报，按周起始日期倒序。匿名可用 */
export function listPublicWeeklyReports(
  params: { hospitalCode?: string; limit?: number } = {},
) {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  q.set('limit', String(params.limit ?? 20));
  return request<PublicWeeklyReport[]>(`/api/weekly-reports?${q.toString()}`);
}
