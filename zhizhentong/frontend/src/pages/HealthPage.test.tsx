import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import HealthPage from './HealthPage';
import * as api from '../lib/api';

beforeEach(() => {
  vi.spyOn(api, 'ensureLogin').mockResolvedValue({ ok: true, data: true });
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
      gender: 'MALE',
      allergies: [],
      chronics: [],
      medications: [],
    },
  });
  vi.spyOn(api, 'listSelfMetrics').mockResolvedValue({ ok: true, data: [] });
  vi.spyOn(api, 'createSelfMetric').mockResolvedValue({
    ok: true,
    data: {
      id: 1,
      metricType: 'BP',
      value1: 120,
      value2: 80,
      unit: 'mmHg',
      measuredAt: '2026-12-24',
      note: null,
    },
  });
  vi.spyOn(api, 'deleteSelfMetric').mockResolvedValue({ ok: true, data: null });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('HealthPage 自测记录', () => {
  it('血压 80/120 在前端直接拦截，不调用后端', async () => {
    render(
      <MemoryRouter>
        <HealthPage />
      </MemoryRouter>,
    );

    const systolic = (await screen.findByLabelText(/收缩压/)) as HTMLInputElement;
    const diastolic = screen.getByLabelText(/舒张压/) as HTMLInputElement;
    fireEvent.change(systolic, { target: { value: '80' } });
    fireEvent.change(diastolic, { target: { value: '120' } });
    fireEvent.click(screen.getByRole('button', { name: '记录一次' }));

    expect(await screen.findByText(/收缩压应大于舒张压/)).toBeTruthy();
    expect(api.createSelfMetric).not.toHaveBeenCalled();
  });

  it('合法血压提交时把 value1/value2/日期传给后端并刷新列表', async () => {
    render(
      <MemoryRouter>
        <HealthPage />
      </MemoryRouter>,
    );

    const systolic = (await screen.findByLabelText(/收缩压/)) as HTMLInputElement;
    const diastolic = screen.getByLabelText(/舒张压/) as HTMLInputElement;
    fireEvent.change(systolic, { target: { value: '120' } });
    fireEvent.change(diastolic, { target: { value: '80' } });
    fireEvent.click(screen.getByRole('button', { name: '记录一次' }));

    await waitFor(() => {
      expect(api.createSelfMetric).toHaveBeenCalledTimes(1);
    });
    const payload = vi.mocked(api.createSelfMetric).mock.calls[0]?.[0];
    expect(payload?.metricType).toBe('BP');
    expect(payload?.value1).toBe(120);
    expect(payload?.value2).toBe(80);
    expect(typeof payload?.measuredAt).toBe('string');
    await waitFor(() => {
      expect(api.listSelfMetrics).toHaveBeenCalledTimes(2);
    });
  });

  it('已有自测记录展示并按类型格式化数值，可删除', async () => {
    vi.spyOn(api, 'listSelfMetrics').mockResolvedValue({
      ok: true,
      data: [
        {
          id: 9,
          metricType: 'BP',
          value1: 128,
          value2: 82,
          unit: 'mmHg',
          measuredAt: '2026-12-20',
          note: '晨起',
        },
      ],
    });
    render(
      <MemoryRouter>
        <HealthPage />
      </MemoryRouter>,
    );

    expect(await screen.findByText('128/82 mmHg')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: '删除' }));
    await waitFor(() => {
      expect(api.deleteSelfMetric).toHaveBeenCalledWith(9);
    });
  });
});
