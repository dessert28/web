import { StrictMode } from 'react';
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { HomeIntroOverlay, resetHomeIntroForTest } from './HomeIntroOverlay';

beforeEach(() => {
  resetHomeIntroForTest();
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('HomeIntroOverlay', () => {
  it('通过 Portal 挂载到 document.body，渲染真实图标生长蒙版并按时退场卸载', () => {
    vi.useFakeTimers();
    const { container } = render(<HomeIntroOverlay />);

    // Portal 直挂 body，不受父容器 transform 影响
    expect(container.querySelector('.home-intro-overlay')).toBeNull();
    const overlay = document.body.querySelector('.home-intro-overlay');
    expect(overlay).not.toBeNull();
    expect(overlay?.getAttribute('data-phase')).toBe('enter');
    expect(screen.getByAltText('智诊通').getAttribute('src')).toBe('/logo-mark.svg');
    expect(screen.getByText('智诊通')).toBeTruthy();

    // 验证十字/新芽/露珠涟漪矢量生长节点存在
    expect(overlay?.querySelector('.logo-mask-cross')).not.toBeNull();
    expect(overlay?.querySelector('.logo-mask-leaf')).not.toBeNull();
    expect(overlay?.querySelector('.logo-dew-ripple')).not.toBeNull();
    expect(overlay?.querySelector('image')?.getAttribute('href')).toBe('/logo-mark.svg');

    act(() => {
      vi.advanceTimersByTime(1760);
    });
    expect(overlay?.getAttribute('data-phase')).toBe('exiting');
    expect(overlay?.className).toContain('pointer-events-none');

    act(() => {
      vi.advanceTimersByTime(500);
    });
    expect(document.body.querySelector('.home-intro-overlay')).toBeNull();
  });

  it('兼容 React StrictMode 双挂载，不会在渲染阶段提前标为已播', () => {
    vi.useFakeTimers();
    render(
      <StrictMode>
        <HomeIntroOverlay />
      </StrictMode>,
    );

    const overlay = document.body.querySelector('.home-intro-overlay');
    expect(overlay).not.toBeNull();
    expect(overlay?.getAttribute('data-phase')).toBe('enter');

    act(() => {
      vi.advanceTimersByTime(1760);
    });
    expect(overlay?.getAttribute('data-phase')).toBe('exiting');

    act(() => {
      vi.advanceTimersByTime(500);
    });
    expect(document.body.querySelector('.home-intro-overlay')).toBeNull();
  });

  it('播完或跳过后，同会话内二次挂载不再重复播放；replaySignal 递增可重播', () => {
    vi.useFakeTimers();
    const first = render(<HomeIntroOverlay replaySignal={0} />);
    fireEvent.click(document.body.querySelector('.home-intro-overlay')!);
    act(() => {
      vi.advanceTimersByTime(500);
    });
    expect(document.body.querySelector('.home-intro-overlay')).toBeNull();
    first.unmount();

    const second = render(<HomeIntroOverlay replaySignal={0} />);
    expect(document.body.querySelector('.home-intro-overlay')).toBeNull();

    // 点击左上角 Logo 时递增 replaySignal 触发重播
    second.rerender(<HomeIntroOverlay replaySignal={1} />);
    const replayed = document.body.querySelector('.home-intro-overlay');
    expect(replayed).not.toBeNull();
    expect(replayed?.getAttribute('data-phase')).toBe('enter');
  });

  it('prefers-reduced-motion: reduce 时跳过渲染', () => {
    const origMatchMedia = window.matchMedia;
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: query.includes('prefers-reduced-motion'),
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));

    try {
      render(<HomeIntroOverlay />);
      expect(document.body.querySelector('.home-intro-overlay')).toBeNull();
    } finally {
      window.matchMedia = origMatchMedia;
    }
  });
});
