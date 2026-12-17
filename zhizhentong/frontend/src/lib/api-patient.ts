/* ------------------------------------------------------------------
 * 患者中心与公共服务 API
 *
 * 复用 lib/api.ts 的 request：统一带 JWT、统一把失败转成结构化结果，
 * 界面不需要为这组接口另写一套错误处理。
 * ------------------------------------------------------------------ */

import { request, type BackendResult, type PageData } from './api';

export interface Evaluation {
  id: number;
  bookingId: number;
  doctorId: number | null;
  hospitalCode: string | null;
  department: string | null;
  rating: number;
  content: string | null;
  createdAt: string | null;
}

export interface DoctorEvaluations {
  evaluations: Evaluation[];
  averageRating: number;
  count: number;
}

export interface SharedResource {
  id: number;
  hospitalCode: string | null;
  title: string;
  resourceType: string;
  description: string | null;
  url: string | null;
  enabled: boolean;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface ChatMessage {
  id: number;
  hospitalCode: string;
  senderId: number;
  senderName: string | null;
  senderRole: string | null;
  content: string;
  createdAt: string | null;
}

export interface ResourceInput {
  hospitalCode: string;
  title: string;
  resourceType: string;
  description?: string;
  url?: string;
  enabled: boolean;
}

/* ============================ 患者端 ============================ */

export function listMyEvaluations(): Promise<BackendResult<Evaluation[]>> {
  return request<Evaluation[]>('/api/patient/evaluations');
}

export function createEvaluation(input: {
  bookingId: number;
  rating: number;
  content?: string;
}): Promise<BackendResult<{ id: number }>> {
  return request<{ id: number }>('/api/patient/evaluations', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function getDoctorEvaluations(doctorId: number): Promise<BackendResult<DoctorEvaluations>> {
  return request<DoctorEvaluations>(`/api/patient/evaluations/by-doctor/${doctorId}`);
}

/* ============================ 公共服务 ============================ */

export function listResources(
  params: { hospitalCode?: string; resourceType?: string; keyword?: string } = {},
): Promise<BackendResult<SharedResource[]>> {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  if (params.resourceType) q.set('resourceType', params.resourceType);
  if (params.keyword) q.set('keyword', params.keyword);
  const qs = q.toString();
  return request<SharedResource[]>(`/api/services/resources${qs ? `?${qs}` : ''}`);
}

export function listChatMessages(
  hospitalCode: string,
  limit = 50,
): Promise<BackendResult<ChatMessage[]>> {
  const q = new URLSearchParams();
  q.set('hospitalCode', hospitalCode);
  q.set('limit', String(limit));
  return request<ChatMessage[]>(`/api/services/chat-messages?${q.toString()}`);
}

export function postChatMessage(
  hospitalCode: string,
  content: string,
): Promise<BackendResult<ChatMessage>> {
  return request<ChatMessage>('/api/services/chat-messages', {
    method: 'POST',
    body: JSON.stringify({ hospitalCode, content }),
  });
}

/* ============================ 管理端 ============================ */

export function listAdminResources(
  params: {
    hospitalCode?: string;
    resourceType?: string;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
): Promise<BackendResult<PageData<SharedResource>>> {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  if (params.resourceType) q.set('resourceType', params.resourceType);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<SharedResource>>(`/api/admin/resources?${q.toString()}`);
}

export function createAdminResource(input: ResourceInput): Promise<BackendResult<{ id: number }>> {
  return request<{ id: number }>('/api/admin/resources', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateAdminResource(
  id: number,
  input: ResourceInput,
): Promise<BackendResult<null>> {
  return request<null>(`/api/admin/resources/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteAdminResource(id: number): Promise<BackendResult<null>> {
  return request<null>(`/api/admin/resources/${id}`, { method: 'DELETE' });
}

export function listAdminChatMessages(
  params: { hospitalCode?: string; keyword?: string; page?: number; size?: number } = {},
): Promise<BackendResult<PageData<ChatMessage>>> {
  const q = new URLSearchParams();
  if (params.hospitalCode) q.set('hospitalCode', params.hospitalCode);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<ChatMessage>>(`/api/admin/chat-messages?${q.toString()}`);
}

export function deleteAdminChatMessage(id: number): Promise<BackendResult<null>> {
  return request<null>(`/api/admin/chat-messages/${id}`, { method: 'DELETE' });
}
