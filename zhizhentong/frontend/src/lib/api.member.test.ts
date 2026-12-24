import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  deleteFamilyMember,
  getFamilyMembers,
  getProfile,
  getSelectedMemberId,
  request,
  setSelectedMemberId,
} from './api';

let fetchSpy: ReturnType<typeof vi.fn>;

function sentHeaders(): Record<string, string> {
  const init = fetchSpy.mock.calls[0]?.[1] as RequestInit | undefined;
  return (init?.headers ?? {}) as Record<string, string>;
}

beforeEach(() => {
  fetchSpy = vi.fn(
    async () =>
      new Response(JSON.stringify({ code: 0, message: 'ok', data: [] }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
  );
  vi.stubGlobal('fetch', fetchSpy);
  setSelectedMemberId('0');
});

afterEach(() => {
  vi.unstubAllGlobals();
  setSelectedMemberId('0');
});

describe('成员上下文请求头', () => {
  it('选择家庭成员时所有 API 请求携带 X-Member-Id', async () => {
    setSelectedMemberId('7');
    expect(getSelectedMemberId()).toBe('7');

    await getFamilyMembers();

    expect(fetchSpy.mock.calls[0]?.[0]).toBe('/api/patient/members');
    expect(sentHeaders()['X-Member-Id']).toBe('7');
  });

  it('本人（0）不发送 X-Member-Id，避免污染无成员语义的接口', async () => {
    setSelectedMemberId('0');

    await getProfile();

    expect(sentHeaders()['X-Member-Id']).toBeUndefined();
  });

  it('删除成员走 DELETE 路径，空成员 id 归一化为本人', async () => {
    setSelectedMemberId('');
    expect(getSelectedMemberId()).toBe('0');

    await deleteFamilyMember(3);
    const init = fetchSpy.mock.calls[0]?.[1] as RequestInit | undefined;
    expect(fetchSpy.mock.calls[0]?.[0]).toBe('/api/patient/members/3');
    expect(init?.method).toBe('DELETE');
  });

  it('越权错误码（40401）作为结构化失败返回，不抛异常', async () => {
    fetchSpy.mockResolvedValueOnce(
      new Response(JSON.stringify({ code: 40401, message: '家庭成员不存在', data: null }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    const r = await request('/api/patient/profile');
    expect(r.ok).toBe(false);
    if (!r.ok && r.failure.kind === 'error') {
      expect(r.failure.message).toBe('家庭成员不存在');
    }
  });
});
