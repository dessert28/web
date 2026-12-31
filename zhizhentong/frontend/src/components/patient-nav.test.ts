import { describe, expect, it } from 'vitest';
import { MINE_NAV_PATHS, PATIENT_NAV, isPatientNavActive } from './patient-nav';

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
    expect(activeTos('/visit')).toEqual(['/visit']);
    expect(activeTos('/mine')).toEqual(['/mine']);
  });

  it('二级路径命中父入口', () => {
    expect(activeTos('/booking/123')).toEqual(['/booking']);
    expect(activeTos('/visit/abc')).toEqual(['/visit']);
  });

  it('「我的」子页面全部归到我的', () => {
    for (const p of MINE_NAV_PATHS) {
      expect(activeTos(p)).toEqual(['/mine']);
    }
    expect(activeTos('/records/42')).toEqual(['/mine']);
  });

  it('「我的」涵盖原顶栏收入的关键路径', () => {
    expect(activeTos('/records')).toEqual(['/mine']);
    expect(activeTos('/health')).toEqual(['/mine']);
    expect(activeTos('/family')).toEqual(['/mine']);
    expect(activeTos('/care')).toEqual(['/mine']);
    expect(activeTos('/summary')).toEqual(['/mine']);
    expect(activeTos('/privacy')).toEqual(['/mine']);
    expect(activeTos('/settings')).toEqual(['/mine']);
    expect(activeTos('/server')).toEqual(['/mine']);
  });

  it('未知路径没有任何导航激活', () => {
    expect(activeTos('/unknown')).toEqual([]);
  });
});
