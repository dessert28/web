import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it } from 'vitest';
import PatientTabBar from './PatientTabBar';

afterEach(() => {
  cleanup();
});

function LocationProbe() {
  const { pathname } = useLocation();
  return <span data-testid="pathname">{pathname}</span>;
}

function renderAt(pathname: string) {
  render(
    <MemoryRouter initialEntries={[pathname]}>
      <PatientTabBar />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function currentLabels(): string[] {
  const nav = screen.getByRole('navigation', { name: '主导航' });
  return Array.from(nav.querySelectorAll('a[aria-current="page"]')).map((a) => a.textContent ?? '');
}

describe('PatientTabBar', () => {
  it('渲染五项导航与标签', () => {
    renderAt('/');
    const links = screen.getAllByRole('link');
    expect(links.map((a) => a.textContent)).toEqual(['首页', '导诊', '就医', '档案', '我的']);
    expect(links.map((a) => a.getAttribute('href'))).toEqual([
      '/',
      '/chat',
      '/booking',
      '/records',
      '/mine',
    ]);
  });

  it('根路径时只有「首页」激活', () => {
    renderAt('/');
    expect(currentLabels()).toEqual(['首页']);
  });

  it('/records 时只有「档案」激活', () => {
    renderAt('/records');
    expect(currentLabels()).toEqual(['档案']);
    const nav = screen.getByRole('navigation', { name: '主导航' });
    const active = nav.querySelectorAll('[aria-current="page"]');
    expect(active).toHaveLength(1);
  });

  it('/directory 时「就医」激活，/consult 时「导诊」激活，/privacy 时「我的」激活', () => {
    renderAt('/directory');
    expect(currentLabels()).toEqual(['就医']);
    cleanup();

    renderAt('/consult');
    expect(currentLabels()).toEqual(['导诊']);
    cleanup();

    renderAt('/privacy');
    expect(currentLabels()).toEqual(['我的']);
  });

  it('点击「就医」后跳转 /booking 并激活「就医」', () => {
    renderAt('/');
    fireEvent.click(screen.getByRole('link', { name: '就医' }));
    expect(screen.getByTestId('pathname').textContent).toBe('/booking');
    expect(currentLabels()).toEqual(['就医']);
  });
});
