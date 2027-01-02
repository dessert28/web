import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it } from 'vitest';
import ChannelTabBar from './ChannelTabBar';

afterEach(() => {
  cleanup();
});

function LocationProbe() {
  const { pathname } = useLocation();
  return <span data-testid="pathname">{pathname}</span>;
}

function renderAt(pathname: string) {
  return render(
    <MemoryRouter initialEntries={[pathname]}>
      <ChannelTabBar />
      <LocationProbe />
    </MemoryRouter>,
  );
}

describe('ChannelTabBar', () => {
  it('在导诊频道渲染 2 项并支持点击切换', () => {
    renderAt('/chat');
    const nav = screen.getByRole('navigation', { name: '导诊频道分页' });
    const links = Array.from(nav.querySelectorAll('a'));
    expect(links.map((a) => a.textContent)).toEqual(['AI 导诊', '在线咨询']);
    expect(screen.getByRole('link', { name: 'AI 导诊' }).getAttribute('aria-current')).toBe('page');

    fireEvent.click(screen.getByRole('link', { name: '在线咨询' }));
    expect(screen.getByTestId('pathname').textContent).toBe('/consult');
    expect(screen.getByRole('link', { name: '在线咨询' }).getAttribute('aria-current')).toBe('page');
  });

  it('在就医频道渲染 5 项并准确高亮当前子页', () => {
    renderAt('/directory');
    const nav = screen.getByRole('navigation', { name: '就医频道分页' });
    const links = Array.from(nav.querySelectorAll('a'));
    expect(links.map((a) => a.textContent)).toEqual([
      '预约挂号',
      '医院医生',
      '到院导航',
      '预约评价',
      '院内服务',
    ]);
    expect(screen.getByRole('link', { name: '医院医生' }).getAttribute('aria-current')).toBe('page');
  });

  it('在档案频道渲染 4 项并准确高亮当前子页', () => {
    renderAt('/care');
    const nav = screen.getByRole('navigation', { name: '档案频道分页' });
    const links = Array.from(nav.querySelectorAll('a'));
    expect(links.map((a) => a.textContent)).toEqual([
      '跨院病历',
      '健康管家',
      '就诊摘要',
      '随访消息',
    ]);
    expect(screen.getByRole('link', { name: '随访消息' }).getAttribute('aria-current')).toBe('page');
  });

  it('在「我的」下属子页渲染「返回我的」链接', () => {
    for (const p of ['/family', '/notices', '/privacy', '/settings']) {
      renderAt(p);
      const back = screen.getByRole('link', { name: '返回我的' });
      expect(back.getAttribute('href')).toBe('/mine');
      cleanup();
    }
  });

  it('在首页与「我的」主页面不渲染二级栏', () => {
    renderAt('/');
    expect(screen.queryByRole('navigation')).toBeNull();
    expect(screen.queryByRole('link', { name: '返回我的' })).toBeNull();
    cleanup();

    renderAt('/mine');
    expect(screen.queryByRole('navigation')).toBeNull();
    expect(screen.queryByRole('link', { name: '返回我的' })).toBeNull();
  });
});
