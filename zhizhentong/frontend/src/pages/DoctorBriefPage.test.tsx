import { StrictMode } from 'react';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import DoctorBriefPage from './DoctorBriefPage';
import * as api from '../lib/api';

const SAMPLE_BRIEF: api.DoctorBrief = {
  chiefComplaint: '反复头晕 1 周',
  presentIllness: '近 1 周晨起测量血压偏高，伴轻微乏力。',
  allergies: ['青霉素'],
  medications: ['氨氯地平 5mg qd'],
  chronicDiseases: ['原发性高血压'],
  completedExams: ['动态血压监测（2026-11-28）'],
  suggestions: ['建议携带近期血压记录供门诊医生参考（非诊断结论）'],
  generatedAt: '2026-12-03T09:15:00',
};

function renderBrief(initialEntry = '/doctor/brief', strict = false) {
  const tree = (
    <MemoryRouter initialEntries={[initialEntry]}>
      <DoctorBriefPage />
    </MemoryRouter>
  );
  return render(strict ? <StrictMode>{tree}</StrictMode> : tree);
}

beforeEach(() => {
  vi.spyOn(api, 'currentRole').mockReturnValue('PATIENT');
  vi.spyOn(api, 'consumeDoctorBrief').mockResolvedValue({
    ok: true,
    data: SAMPLE_BRIEF,
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('DoctorBriefPage', () => {
  it('匿名打开带 token 的链接时自动拉取并完整渲染脱敏摘要（StrictMode 下只消费一次）', async () => {
    renderBrief('/doctor/brief?token=one-time-xyz', true);

    await waitFor(() => {
      expect(api.consumeDoctorBrief).toHaveBeenCalledTimes(1);
      expect(api.consumeDoctorBrief).toHaveBeenCalledWith('one-time-xyz');
    });

    expect(await screen.findByText('反复头晕 1 周')).toBeTruthy();
    expect(screen.getByText('近 1 周晨起测量血压偏高，伴轻微乏力。')).toBeTruthy();
    expect(screen.getByText('青霉素')).toBeTruthy();
    expect(screen.getByText('氨氯地平 5mg qd')).toBeTruthy();
    expect(screen.getByText('原发性高血压')).toBeTruthy();
    expect(screen.getByText('动态血压监测（2026-11-28）')).toBeTruthy();
    expect(screen.getByText('建议携带近期血压记录供门诊医生参考（非诊断结论）')).toBeTruthy();
    expect(screen.getByText('就医提示（非诊断声明）')).toBeTruthy();
    expect(screen.getByText(/非诊断声明：以上就医提示/)).toBeTruthy();
    expect(screen.getAllByText(/2026-12-03 09:15/).length).toBeGreaterThan(0);
  });

  it('支持手动输入分享码查询', async () => {
    vi.spyOn(api, 'currentRole').mockReturnValue('DOCTOR');
    renderBrief('/doctor/brief');

    expect(api.consumeDoctorBrief).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText('分享码'), {
      target: { value: '  manual-token-888  ' },
    });
    fireEvent.click(screen.getByRole('button', { name: '查看摘要' }));

    await waitFor(() => {
      expect(api.consumeDoctorBrief).toHaveBeenCalledWith('manual-token-888');
    });
    expect(await screen.findByText('反复头晕 1 周')).toBeTruthy();
  });

  it('对 404 和 410 返回清晰错误提示', async () => {
    vi.mocked(api.consumeDoctorBrief)
      .mockResolvedValueOnce({ ok: false, status: 404, message: '分享码不存在' })
      .mockResolvedValueOnce({ ok: false, status: 410, message: '该分享码已被使用' });

    renderBrief('/doctor/brief?token=bad-token');
    expect(await screen.findByText('无效分享码')).toBeTruthy();

    fireEvent.change(screen.getByLabelText('分享码'), {
      target: { value: 'used-token' },
    });
    fireEvent.click(screen.getByRole('button', { name: '查看摘要' }));
    expect(await screen.findByText('分享链接已失效或已被查阅')).toBeTruthy();
  });
});
