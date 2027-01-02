import { describe, expect, it } from 'vitest';
import { auditSourceLabel, formatAuditAction } from './PrivacySection';

const EXPECTED_ACTIONS: Array<{
  action: string;
  text: string;
  tone: 'view' | 'warn' | 'ok';
}> = [
  { action: 'VIEW_REPORT_DETAIL', text: '调阅了你的报告', tone: 'view' },
  { action: 'VIEW_REPORT_LIST', text: '查看了你的报告列表', tone: 'view' },
  { action: 'ARCHIVED', text: '已存入该院病案', tone: 'ok' },
  { action: 'DENIED', text: '尝试调阅但被拒绝', tone: 'warn' },
  { action: 'DOCTOR_VIEW', text: '接诊医生查阅了你的健康档案', tone: 'view' },
  { action: 'DOCTOR_DENIED', text: '非接诊医生尝试查阅被拦截', tone: 'warn' },
  { action: 'BRIEF_VIEW_OK', text: '医生通过一次性摘要链接查看', tone: 'ok' },
  { action: 'BRIEF_VIEW_REPLAY', text: '一次性摘要链接被重复访问（已拦截）', tone: 'warn' },
  { action: 'BRIEF_VIEW_EXPIRED', text: '已过期或已撤销的摘要链接被访问', tone: 'warn' },
  { action: 'BRIEF_VIEW_INVALID', text: '无效摘要链接访问尝试', tone: 'warn' },
];

describe('formatAuditAction', () => {
  it('maps all 10 audit actions to localized text without leaking raw enum', () => {
    for (const item of EXPECTED_ACTIONS) {
      const formatted = formatAuditAction(item.action);
      expect(formatted).toEqual({ text: item.text, tone: item.tone });
      expect(formatted.text).not.toBe(item.action);
    }
  });

  it('falls back to raw action with view tone for unknown actions', () => {
    expect(formatAuditAction('CUSTOM_UNKNOWN_ACTION')).toEqual({
      text: 'CUSTOM_UNKNOWN_ACTION',
      tone: 'view',
    });
  });
});

describe('auditSourceLabel', () => {
  it('maps special audit source codes to Chinese labels', () => {
    expect(auditSourceLabel('BRIEF')).toBe('一次性摘要链接');
    expect(auditSourceLabel('WORKBENCH')).toBe('医生工作台');
    expect(auditSourceLabel('ADMIN')).toBe('系统管理员');
  });

  it('passes through hospital codes via hospitalName', () => {
    expect(auditSourceLabel('Z2-JFL')).toBe('Z2-JFL');
  });
});
