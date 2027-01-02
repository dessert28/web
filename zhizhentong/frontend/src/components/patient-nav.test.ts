import { describe, expect, it } from 'vitest';
import {
  CONSULT_TABS,
  MEDICAL_TABS,
  MINE_NAV_PATHS,
  PATIENT_NAV,
  RECORDS_TABS,
  getChannelForPath,
  isPatientNavActive,
} from './patient-nav';

function activeTos(pathname: string): string[] {
  return PATIENT_NAV.filter((n) => isPatientNavActive(pathname, n.to)).map((n) => n.to);
}

describe('isPatientNavActive', () => {
  it('根路径只有首页激活', () => {
    expect(activeTos('/')).toEqual(['/']);
  });

  it('五个一级入口各自命中', () => {
    expect(activeTos('/chat')).toEqual(['/chat']);
    expect(activeTos('/booking')).toEqual(['/booking']);
    expect(activeTos('/records')).toEqual(['/records']);
    expect(activeTos('/mine')).toEqual(['/mine']);
  });

  it('导诊频道子页面全部归到导诊', () => {
    for (const tab of CONSULT_TABS) {
      expect(activeTos(tab.to)).toEqual(['/chat']);
      expect(getChannelForPath(tab.to)?.key).toBe('consult');
    }
  });

  it('就医频道子页面全部归到就医', () => {
    for (const tab of MEDICAL_TABS) {
      expect(activeTos(tab.to)).toEqual(['/booking']);
      expect(getChannelForPath(tab.to)?.key).toBe('medical');
    }
    expect(activeTos('/booking/123')).toEqual(['/booking']);
    expect(activeTos('/visit/abc')).toEqual(['/booking']);
  });

  it('档案频道子页面全部归到档案', () => {
    for (const tab of RECORDS_TABS) {
      expect(activeTos(tab.to)).toEqual(['/records']);
      expect(getChannelForPath(tab.to)?.key).toBe('records');
    }
    expect(activeTos('/records/42')).toEqual(['/records']);
  });

  it('「我的」仅保留个人/通知/隐私/设置子路径', () => {
    for (const p of MINE_NAV_PATHS) {
      expect(activeTos(p)).toEqual(['/mine']);
    }
    expect(getChannelForPath('/mine')).toBeNull();
    expect(getChannelForPath('/privacy')).toBeNull();
  });

  it('已废弃路径和未知路径没有任何导航激活', () => {
    expect(activeTos('/server')).toEqual([]);
    expect(activeTos('/unknown')).toEqual([]);
  });
});
