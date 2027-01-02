import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import ChannelTabBar from '../ChannelTabBar';
import { SubPageHeader } from './SubPageHeader';
import { Stat } from './Stat';
import { Clamp, Fold } from './Fold';
import BookingPage from '../../pages/BookingPage';
import * as api from '../../lib/api';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('ChannelTabBar 分段滑块与 SubPageHeader', () => {
  it('档案频道四分页正确标记 aria-current 与滑块索引，SubPageHeader 正常渲染标题与副标题', async () => {
    render(
      <MemoryRouter initialEntries={['/records']}>
        <ChannelTabBar />
        <SubPageHeader title="跨院病历" subtitle="按时间轴整理" />
      </MemoryRouter>,
    );
    expect(screen.getByRole('heading', { name: '跨院病历' })).toBeTruthy();
    expect(screen.getByText('按时间轴整理')).toBeTruthy();
    expect(screen.getByRole('link', { name: '跨院病历' }).getAttribute('aria-current')).toBe('page');
    let pill = document.querySelector('[data-channel-pill="true"]');
    expect(pill?.getAttribute('data-active-idx')).toBe('0');

    fireEvent.click(screen.getByRole('link', { name: '就诊摘要' }));
    await waitFor(() => {
      expect(screen.getByRole('link', { name: '就诊摘要' }).getAttribute('aria-current')).toBe(
        'page',
      );
      pill = document.querySelector('[data-channel-pill="true"]');
      expect(pill?.getAttribute('data-active-idx')).toBe('2');
    });
  });
});

describe('Stat', () => {
  it('jsdom 下直接渲染准确数字与文案', () => {
    render(<Stat label="累计病历" value={42} hint="跨 2 家院区" tone="brand" />);
    expect(screen.getByText('累计病历')).toBeTruthy();
    expect(screen.getByText('42')).toBeTruthy();
    expect(screen.getByText('跨 2 家院区')).toBeTruthy();
  });
});

describe('Fold 与 Clamp', () => {
  it('Fold 支持默认收起与强制展开', () => {
    const { container } = render(
      <Fold label="判断依据" hint="2 条">
        <p>详细依据内容</p>
      </Fold>,
    );
    const details = container.querySelector('details');
    expect(details?.open).toBe(false);

    const { container: c2 } = render(
      <Fold label="判断依据" forceOpen>
        <p>强制展开内容</p>
      </Fold>,
    );
    expect(c2.querySelector('details')?.open).toBe(true);
  });

  it('Clamp 可展开其余项并支持再次收起', () => {
    render(
      <Clamp
        items={['a', 'b', 'c', 'd']}
        initial={2}
        itemKey={(x) => x}
        render={(x) => <span>item-{x}</span>}
        unit="条"
      />,
    );
    expect(screen.getByText('item-a')).toBeTruthy();
    expect(screen.queryByText('item-c')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: /还有 2 条，展开/ }));
    expect(screen.getByText('item-c')).toBeTruthy();
    expect(screen.getByText('item-d')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: '收起' }));
    expect(screen.queryByText('item-c')).toBeNull();
  });
});

describe('BookingPage Apple Wallet 预约凭证卡', () => {
  it('下单成功后渲染带院方单号的票据凭证卡并保留原有确认文案', async () => {
    vi.spyOn(api, 'loadHospitalCatalog').mockResolvedValue({
      ok: true,
      data: [
        { code: 'Z2-JFL', name: '解放路院区', departments: ['心血管内科'] },
      ],
    } as never);
    vi.spyOn(api, 'getSlots').mockResolvedValue({
      ok: true,
      data: [
        {
          visitTime: '2026-11-18T08:30:00',
          doctorName: '演示医生A',
          remaining: 2,
        },
      ],
    } as never);
    vi.spyOn(api, 'ensureLogin').mockResolvedValue({ ok: true, data: true } as never);
    vi.spyOn(api, 'createBooking').mockResolvedValue({
      ok: true,
      data: {
        id: 88,
        hospitalCode: 'Z2-JFL',
        department: '心血管内科',
        visitTime: '2026-11-18T08:30:00',
        status: 'CREATED',
        externalOrderNo: 'Z2-JFL-1001',
        remark: null,
        checkinAt: null,
      },
    } as never);

    render(
      <MemoryRouter
        initialEntries={[
          '/booking?department=' +
            encodeURIComponent('心血管内科') +
            '&hospital=Z2-JFL&date=2026-11-18&slot=' +
            encodeURIComponent('2026-11-18T08:30:00'),
        ]}
      >
        <BookingPage />
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: '确认挂号' })).toBeTruthy();
    });

    fireEvent.click(screen.getByRole('button', { name: '确认挂号' }));

    await waitFor(() => {
      expect(screen.getByText('预约凭证 · 已锁定号源')).toBeTruthy();
    });
    expect(screen.getByText('单号 Z2-JFL-1001')).toBeTruthy();
    expect(screen.getByText(/已挂上 11-18 08:30 的号/)).toBeTruthy();
    expect(screen.getByRole('link', { name: '到院后看怎么走 →' })).toBeTruthy();
  });
});
