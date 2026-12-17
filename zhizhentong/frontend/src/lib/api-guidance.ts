/* ------------------------------------------------------------------
 * 管理端 · 导诊规则配置 API 客户端
 *
 * 复用 api.ts 的 request()：token、401 清理、失败结构化返回同一套实现。
 * 规则类型：RED_FLAG 急症红线 / DEPARTMENT 分诊科室 / SAFETY 安全审查。
 * ------------------------------------------------------------------ */

import { request, type BackendResult, type PageData } from './api';

export { failureMessage } from './api';
export type { BackendResult, PageData };

export type GuidanceRuleType = 'RED_FLAG' | 'DEPARTMENT' | 'SAFETY';

export interface GuidanceRule {
  id: number;
  ruleType: GuidanceRuleType | string;
  code: string;
  name: string;
  pattern: string;
  departments?: string | null;
  action?: string | null;
  replacement?: string | null;
  content?: string | null;
  enabled: boolean;
  sortOrder: number;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface GuidanceRuleInput {
  ruleType: GuidanceRuleType | string;
  code: string;
  name: string;
  pattern: string;
  departments?: string | null;
  action?: string | null;
  replacement?: string | null;
  content?: string | null;
  enabled: boolean;
  sortOrder: number;
}

export interface GuidanceRuleCounts {
  redFlags: number;
  departmentRules: number;
  safetyRules: number;
}

/** 分页查询规则，可按类型与关键词筛选 */
export function listGuidanceRules(
  params: {
    ruleType?: string;
    keyword?: string;
    page?: number;
    size?: number;
  } = {},
): Promise<BackendResult<PageData<GuidanceRule>>> {
  const q = new URLSearchParams();
  if (params.ruleType) q.set('ruleType', params.ruleType);
  if (params.keyword) q.set('keyword', params.keyword);
  q.set('page', String(params.page ?? 1));
  q.set('size', String(params.size ?? 20));
  return request<PageData<GuidanceRule>>(`/api/admin/guidance-rules?${q.toString()}`);
}

export function createGuidanceRule(input: GuidanceRuleInput) {
  return request<{ id: number }>('/api/admin/guidance-rules', {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export function updateGuidanceRule(id: number, input: GuidanceRuleInput) {
  return request<null>(`/api/admin/guidance-rules/${id}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  });
}

export function deleteGuidanceRule(id: number) {
  return request<null>(`/api/admin/guidance-rules/${id}`, { method: 'DELETE' });
}

/** 手动从数据库重载运行时规则快照，返回各类规则数量 */
export function refreshGuidanceRules() {
  return request<GuidanceRuleCounts>('/api/admin/guidance-rules/refresh', { method: 'POST' });
}
