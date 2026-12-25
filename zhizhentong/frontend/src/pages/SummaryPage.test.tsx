import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import SummaryPage from './SummaryPage';
import * as api from '../lib/api';

beforeEach(() => {
  vi.spyOn(api, 'getRecords').mockResolvedValue({
    ok: true,
    data: { total: 0, records: [] },
  });
  vi.spyOn(api, 'getProfile').mockResolvedValue({
    ok: true,
    data: {
      userId: 1,
      birthYear: 1990,
      age: 36,
      gender: 'F',
      allergies: ['青霉素'],
      chronics: ['高血压'],
      medications: ['氨氯地平'],
    },
  });
  vi.spyOn(api, 'loadHospitalCatalog').mockResolvedValue({ ok: true, data: [] });
  vi.spyOn(api, 'getPatientBriefTokens').mockResolvedValue({ ok: true, data: [] });
  vi.spyOn(api, 'revokePatientBriefToken').mockResolvedValue({ ok: true, data: null });
  vi.spyOn(api, 'issuePatientBriefToken').mockResolvedValue({
    ok: true,
    data: {
      token: 'tok-abc-123',
      expiresAt: '2026-12-04T12:00:00',
      sharePath: '/doctor/brief?token=tok-abc-123',
    },
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('SummaryPage', () => {
  it('顶部栏有打印隐藏的一次性分享码按钮，点击后展示分享码、完整链接与过期提示', async () => {
    render(
      <MemoryRouter>
        <SummaryPage />
      </MemoryRouter>,
    );

    const shareBtn = await screen.findByRole('button', { name: '生成医生一次性分享码' });
    expect(shareBtn.className).toContain('print:hidden');

    fireEvent.click(shareBtn);

    await waitFor(() => {
      expect(api.issuePatientBriefToken).toHaveBeenCalledTimes(1);
    });

    expect(await screen.findByText('tok-abc-123')).toBeTruthy();
    expect(screen.getByText('24 小时内有效，医生查看一次即作废')).toBeTruthy();

    const linkInput = screen.getByLabelText('医生分享链接') as HTMLInputElement;
    expect(linkInput.value).toBe(`${window.location.origin}/doctor/brief?token=tok-abc-123`);
  });

  it('列出有效的一次性分享码，点击作废后调用删除接口并刷新列表', async () => {
    vi.spyOn(api, 'getPatientBriefTokens')
      .mockResolvedValueOnce({
        ok: true,
        data: [
          {
            id: 9,
            bookingId: null,
            expiresAt: '2026-12-26T12:00:00',
            createdAt: '2026-12-25T12:00:00',
          },
        ],
      })
      .mockResolvedValueOnce({ ok: true, data: [] });

    render(
      <MemoryRouter>
        <SummaryPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('有效的一次性分享码')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: '作废' }));

    await waitFor(() => {
      expect(api.revokePatientBriefToken).toHaveBeenCalledWith(9);
    });
    await waitFor(() => {
      expect(screen.queryByText('有效的一次性分享码')).toBeNull();
    });
  });
});
