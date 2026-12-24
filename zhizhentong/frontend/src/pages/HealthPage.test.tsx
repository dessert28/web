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
      allergies: ['青霉素'],
      chronics: [],
      medications: ['氨氯地平'],
    },
  });
  vi.spyOn(api, 'listSelfMetrics').mockResolvedValue({ ok: true, data: [] });
  vi.spyOn(api, 'listMedicationPlans').mockResolvedValue({ ok: true, data: [] });
  vi.spyOn(api, 'createMedicationPlan').mockResolvedValue({
    ok: true,
    data: {
      id: 2,
      drugName: '二甲双胍',
      dose: '0.5g',
      times: '08:00',
      startDate: null,
      endDate: null,
      enabled: true,
    },
  });
  vi.spyOn(api, 'updateMedicationPlan').mockResolvedValue({
    ok: true,
    data: {
      id: 2,
      drugName: '二甲双胍',
      dose: null,
      times: '08:00',
      startDate: null,
      endDate: null,
      enabled: true,
    },
  });
  vi.spyOn(api, 'deleteMedicationPlan').mockResolvedValue({ ok: true, data: null });
  vi.spyOn(api, 'checkMedication').mockResolvedValue({
    ok: true,
    data: {
      warnings: [
        {
          code: 'allergy_cross',
          title: '候选药「头孢克肟」可能与过敏记录「青霉素」同族/相关',
          detail: '存在交叉过敏风险的可能是「头孢」。请先向医生或药师说明。',
        },
      ],
      normalizedCandidate: '头孢克肟',
      disclaimer: '以上仅做文字比对，不判断药物相互作用。',
      sources: [{ docId: 'kb-001', title: '用药安全', snippet: '请遵医嘱' }],
    },
  });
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

  it('用药/过敏核对把档案过敏史与在用药传给后端并展示提示与来源', async () => {
    render(
      <MemoryRouter>
        <HealthPage />
      </MemoryRouter>,
    );

    fireEvent.change(await screen.findByLabelText('待核对的药名'), {
      target: { value: '头孢克肟' },
    });
    fireEvent.click(screen.getByRole('button', { name: '核对一下' }));

    await waitFor(() => {
      expect(api.checkMedication).toHaveBeenCalledTimes(1);
    });
    const payload = vi.mocked(api.checkMedication).mock.calls[0]?.[0];
    expect(payload?.candidate).toBe('头孢克肟');
    expect(payload?.allergies).toEqual(['青霉素']);
    expect(payload?.currentMedications).toEqual(['氨氯地平']);
    expect(await screen.findByText(/可能与过敏记录/)).toBeTruthy();
    expect(screen.getByText(/用药安全/)).toBeTruthy();
  });

  it('添加用药计划提交药名/剂量/时间', async () => {
    render(
      <MemoryRouter>
        <HealthPage />
      </MemoryRouter>,
    );

    fireEvent.click(await screen.findByRole('button', { name: '添加计划' }));
    fireEvent.change(screen.getByLabelText(/^药名/), { target: { value: '二甲双胍' } });
    fireEvent.change(screen.getByLabelText(/剂量/), { target: { value: '0.5g' } });
    fireEvent.click(screen.getByRole('button', { name: '添加' }));

    await waitFor(() => {
      expect(api.createMedicationPlan).toHaveBeenCalledTimes(1);
    });
    const payload = vi.mocked(api.createMedicationPlan).mock.calls[0]?.[0];
    expect(payload?.drugName).toBe('二甲双胍');
    expect(payload?.dose).toBe('0.5g');
    expect(payload?.times).toBe('08:00');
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
