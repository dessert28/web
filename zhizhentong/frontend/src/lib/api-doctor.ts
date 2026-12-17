/* ------------------------------------------------------------------
 * 医生端 / 在线咨询 API 客户端
 *
 * 与患者端共用 lib/api 的 request()：token、401 处理、后端不可达提示
 * 都只有一份实现，不另起一套客户端。
 * ------------------------------------------------------------------ */

import { request, type BackendResult, type PageData } from './api';

export interface ConsultationView {
  id: number;
  userId: number;
  patientName: string;
  doctorId: number;
  doctorName: string;
  title: string;
  symptom?: string | null;
  status: string;
  createdAt: string;
  updatedAt: string;
  lastMessage?: string | null;
  messageCount: number;
}

export interface ConsultationMessageView {
  id: number;
  senderId: number;
  senderRole: string;
  senderName: string;
  content: string;
  createdAt: string;
}

export interface ConsultationDetailView extends ConsultationView {
  messages: ConsultationMessageView[];
}

export interface DoctorAiDiagnosis {
  summary: string;
  suggestions: string[];
  suggestedDepartments: string[];
  alerts: string[];
  source: 'LLM' | 'RULE' | string;
  disclaimer: string;
}

export interface DoctorRecordInput {
  visitDate: string;
  hospitalCode: string;
  department?: string | null;
  diagnosisBrief: string;
  ocrText?: string | null;
}

/* ---------------- 患者端咨询 ---------------- */

export function listMyConsultations(): Promise<BackendResult<ConsultationView[]>> {
  return request<ConsultationView[]>('/api/patient/consultations');
}

export function createConsultation(input: {
  doctorId: number;
  title: string;
  symptom?: string;
}): Promise<BackendResult<{ id: number }>> {
  return request<{ id: number }>('/api/patient/consultations', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function getMyConsultation(id: number): Promise<BackendResult<ConsultationDetailView>> {
  return request<ConsultationDetailView>(`/api/patient/consultations/${id}`);
}

export function sendPatientMessage(
  id: number,
  content: string,
): Promise<BackendResult<ConsultationMessageView>> {
  return request<ConsultationMessageView>(`/api/patient/consultations/${id}/messages`, {
    method: 'POST',
    body: JSON.stringify({ content }),
  });
}

/* ---------------- 医生 / 管理员端咨询 ---------------- */

export function listDoctorConsultations(
  params: { status?: string; keyword?: string; page?: number; size?: number } = {},
): Promise<BackendResult<PageData<ConsultationView>>> {
  const q = new URLSearchParams();
  if (params.status) q.set('status', params.status);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<ConsultationView>>(`/api/doctor/consultations?${q.toString()}`);
}

export function getDoctorConsultation(id: number): Promise<BackendResult<ConsultationDetailView>> {
  return request<ConsultationDetailView>(`/api/doctor/consultations/${id}`);
}

export function sendDoctorMessage(
  id: number,
  content: string,
): Promise<BackendResult<ConsultationMessageView>> {
  return request<ConsultationMessageView>(`/api/doctor/consultations/${id}/messages`, {
    method: 'POST',
    body: JSON.stringify({ content }),
  });
}

export function closeConsultation(id: number): Promise<BackendResult<null>> {
  return request<null>(`/api/doctor/consultations/${id}/close`, {
    method: 'POST',
  });
}

/* ---------------- 医生端患者管理 / AI 辅助诊断 ---------------- */

export function createDoctorRecord(
  userId: number,
  input: DoctorRecordInput,
): Promise<BackendResult<{ id: number }>> {
  return request<{ id: number }>(`/api/doctor/patients/${userId}/records`, {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function runDoctorAiDiagnosis(
  userId: number,
): Promise<BackendResult<DoctorAiDiagnosis>> {
  return request<DoctorAiDiagnosis>(`/api/doctor/patients/${userId}/ai-diagnosis`, {
    method: 'POST',
  });
}

/* ---------------- 医生端患者病历与预约管理 ---------------- */

/** 医生端查看完整病历时返回的记录项 */
export interface DoctorRecordItem {
  id: number;
  visitDate: string;
  hospitalCode: string;
  department: string | null;
  diagnosisBrief: string | null;
  ocrText: string | null;
  fileName: string | null;
  fileSize: number | null;
  source: string;
  createdAt: string | null;
  updatedAt: string | null;
}

/** 医生端查看完整预约列表时的预约项 */
export interface DoctorBookingItem {
  id: number;
  hospitalCode: string;
  department: string;
  visitTime: string;
  status: string;
  doctorId: number | null;
  doctorName: string | null;
  remark: string | null;
  externalOrderNo: string | null;
  checkinAt: string | null;
  createdAt: string | null;
}

/** 分页查看患者全部病历记录 */
export function listDoctorPatientRecords(
  userId: number,
  params: { page?: number; size?: number } = {},
): Promise<BackendResult<PageData<DoctorRecordItem>>> {
  const q = new URLSearchParams();
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 50));
  return request<PageData<DoctorRecordItem>>(
    `/api/doctor/patients/${userId}/records?${q.toString()}`,
  );
}

/** 医生修改一条患者病历记录 */
export function updateDoctorRecord(
  userId: number,
  recordId: number,
  input: DoctorRecordInput,
): Promise<BackendResult<null>> {
  return request<null>(`/api/doctor/patients/${userId}/records/${recordId}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

/** 医生逻辑删除一条患者病历记录 */
export function deleteDoctorRecord(
  userId: number,
  recordId: number,
): Promise<BackendResult<null>> {
  return request<null>(`/api/doctor/patients/${userId}/records/${recordId}`, {
    method: 'DELETE',
  });
}

/** 分页查看患者全部预约记录 */
export function listDoctorPatientBookings(
  userId: number,
  params: { status?: string; page?: number; size?: number } = {},
): Promise<BackendResult<PageData<DoctorBookingItem>>> {
  const q = new URLSearchParams();
  if (params.status) q.set('status', params.status);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 50));
  return request<PageData<DoctorBookingItem>>(
    `/api/doctor/patients/${userId}/bookings?${q.toString()}`,
  );
}

/** 医生变更患者预约状态：CONFIRMED / COMPLETED / CANCELLED */
export function changeDoctorBookingStatus(
  userId: number,
  bookingId: number,
  status: 'CONFIRMED' | 'COMPLETED' | 'CANCELLED',
): Promise<BackendResult<null>> {
  return request<null>(`/api/doctor/patients/${userId}/bookings/${bookingId}/status`, {
    method: 'POST',
    body: JSON.stringify({ status }),
  });
}
