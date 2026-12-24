import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import PatientCarePage from './PatientCarePage';
import * as api from '../lib/api';

beforeEach(() => {
  vi.spyOn(api, 'getProfile').mockResolvedValue({
    ok: true,
    data: {
      userId: 1,
      birthYear: 1965,
      age: 61,
      gender: 'MALE',
      allergies: ['青霉素'],
      chronics: ['高血压'],
      medications: ['氨氯地平'],
    },
  });
  vi.spyOn(api, 'listPatientFollowUps').mockResolvedValue({
    ok: true,
    data: [
      {
        id: 11,
        doctorUserId: 2,
        patientUserId: 1,
        title: '血压随访',
        content: '每天早晚测一次血压',
        dueDate: '2026-12-31',
        status: 'ACTIVE',
      },
    ],
  });
  vi.spyOn(api, 'listPatientCareMessages').mockResolvedValue({
    ok: true,
    data: [
      {
        id: 5,
        senderUserId: 2,
        receiverUserId: 1,
        content: '请按时复测血压',
        createdAt: '2026-12-24T10:00:00',
      },
    ],
  });
  vi.spyOn(api, 'completePatientFollowUp').mockResolvedValue({
    ok: true,
    data: {
      id: 11,
      doctorUserId: 2,
      patientUserId: 1,
      title: '血压随访',
      status: 'DONE',
    },
  });
  vi.spyOn(api, 'submitFollowUpFeedback').mockResolvedValue({
    ok: true,
    data: {
      id: 21,
      planId: 11,
      patientUserId: 1,
      doctorUserId: 2,
      symptomChange: 'WORSE',
      rechecked: false,
    },
  });
  vi.spyOn(api, 'replyCareMessage').mockResolvedValue({
    ok: true,
    data: {
      id: 6,
      senderUserId: 1,
      receiverUserId: 2,
      content: '好的，谢谢医生',
      createdAt: '2026-12-24T10:05:00',
    },
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('PatientCarePage', () => {
  it('展示随访计划与医生消息，可标记完成', async () => {
    render(<PatientCarePage />);

    expect(await screen.findByText('血压随访')).toBeTruthy();
    expect(screen.getByText(/请按时复测血压/)).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: '标记已完成' }));
    await waitFor(() => {
      expect(api.completePatientFollowUp).toHaveBeenCalledWith(11);
    });
  });

  it('回填随访结果提交结构化反馈', async () => {
    render(<PatientCarePage />);

    fireEvent.click(await screen.findByRole('button', { name: '回填随访结果' }));
    fireEvent.change(screen.getByLabelText('症状变化'), { target: { value: 'WORSE' } });
    fireEvent.change(screen.getByLabelText('用药情况'), {
      target: { value: 'OCCASIONAL_MISSED' },
    });
    fireEvent.click(screen.getByRole('button', { name: '提交随访结果' }));

    await waitFor(() => {
      expect(api.submitFollowUpFeedback).toHaveBeenCalledTimes(1);
    });
    const [planId, payload] = vi.mocked(api.submitFollowUpFeedback).mock.calls[0] ?? [];
    expect(planId).toBe(11);
    expect(payload?.symptomChange).toBe('WORSE');
    expect(payload?.medicationAdherence).toBe('OCCASIONAL_MISSED');
    expect(payload?.rechecked).toBe(false);
  });

  it('回复医生消息带上消息里出现的医生 id', async () => {
    render(<PatientCarePage />);

    const input = await screen.findByPlaceholderText('回复医生…');
    fireEvent.change(input, { target: { value: '好的，谢谢医生' } });
    fireEvent.click(screen.getByRole('button', { name: '发送' }));

    await waitFor(() => {
      expect(api.replyCareMessage).toHaveBeenCalledWith(2, '好的，谢谢医生');
    });
  });
});
