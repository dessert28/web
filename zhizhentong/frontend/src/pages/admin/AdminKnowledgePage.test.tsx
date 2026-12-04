import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import AdminKnowledgePage from './AdminKnowledgePage';
import * as api from '../../lib/api';

type Doc = api.KnowledgeDoc;

function makeDoc(overrides: Partial<Doc> = {}): Doc {
  return {
    id: 1,
    title: '空腹抽血检查须知',
    docType: 'EXAM_GUIDE',
    hospitalCode: 'Z2-JFL',
    department: '检验科',
    summary: '抽血前需空腹 8 至 12 小时，可少量饮水。',
    status: 'ACTIVE',
    effectiveFrom: '2026-01-01',
    expireAt: '2026-12-31',
    chunkCount: 3,
    indexedAt: '2026-11-01T10:00:00',
    updatedAt: '2026-11-01T10:00:00',
    ...overrides,
  };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <AdminKnowledgePage />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.spyOn(api, 'currentRole').mockReturnValue('ADMIN' as never);
  vi.spyOn(api, 'listAdminHospitals').mockResolvedValue({
    ok: true,
    data: {
      records: [{ hospitalCode: 'Z2-JFL', name: '解放路院区', enabled: true }],
      total: 1,
      page: 1,
      size: 50,
    },
  });
  vi.spyOn(api, 'listKnowledgeDocs').mockResolvedValue({
    ok: true,
    data: { records: [makeDoc()], total: 1, page: 1, size: 20 },
  });
  vi.spyOn(api, 'getKnowledgeDoc').mockResolvedValue({
    ok: true,
    data: makeDoc({ content: '完整的空腹抽血注意事项正文' }),
  });
  vi.spyOn(api, 'createKnowledgeDoc').mockResolvedValue({
    ok: true,
    data: makeDoc({ id: 2, title: '新增须知' }),
  });
  vi.spyOn(api, 'updateKnowledgeDoc').mockResolvedValue({
    ok: true,
    data: makeDoc({ id: 1, title: '已更新须知' }),
  });
  vi.spyOn(api, 'deleteKnowledgeDoc').mockResolvedValue({ ok: true, data: null });
  vi.spyOn(api, 'reindexKnowledge').mockResolvedValue({
    ok: true,
    data: {
      documents: 8,
      chunks: 42,
      skippedExpired: 2,
      startedAt: '2026-12-03T10:00:00',
      finishedAt: '2026-12-03T10:00:02',
    },
  });
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('AdminKnowledgePage', () => {
  it('展示文档列表并支持多条件筛选', async () => {
    renderPage();

    expect(await screen.findByText('空腹抽血检查须知')).toBeTruthy();
    expect(screen.getByText('3 个切片 · 更新于 2026-11-01 10:00')).toBeTruthy();

    fireEvent.change(screen.getByLabelText('按文档类型筛选'), {
      target: { value: 'MEDICATION_GUIDE' },
    });
    fireEvent.change(screen.getByLabelText('按状态筛选'), {
      target: { value: 'DRAFT' },
    });
    fireEvent.change(screen.getByLabelText('搜索关键词'), {
      target: { value: '二甲双胍' },
    });
    fireEvent.change(screen.getByLabelText('按院区筛选'), {
      target: { value: 'Z2-JFL' },
    });
    fireEvent.click(screen.getByRole('button', { name: '搜索' }));

    await waitFor(() => {
      const last = vi.mocked(api.listKnowledgeDocs).mock.calls.at(-1)?.[0];
      expect(last).toEqual({
        keyword: '二甲双胍',
        hospitalCode: 'Z2-JFL',
        docType: 'MEDICATION_GUIDE',
        status: 'DRAFT',
        page: 1,
        size: 20,
      });
    });
  });

  it('新增文档时做必填校验，编辑时拉取完整正文', async () => {
    renderPage();
    expect(await screen.findByText('空腹抽血检查须知')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: '新增文档' }));
    fireEvent.click(screen.getByRole('button', { name: '保存' }));
    expect(screen.getByText('文档标题不能为空')).toBeTruthy();
    expect(api.createKnowledgeDoc).not.toHaveBeenCalled();

    fireEvent.change(screen.getByPlaceholderText('例如 空腹抽血检查注意事项'), {
      target: { value: '  新停诊公告  ' },
    });
    fireEvent.click(screen.getByRole('button', { name: '保存' }));
    expect(screen.getByText('文档正文不能为空')).toBeTruthy();

    fireEvent.change(screen.getByPlaceholderText('输入完整的须知或指南正文…'), {
      target: { value: '本周六门诊正常开放。' },
    });
    fireEvent.click(screen.getByRole('button', { name: '保存' }));

    await waitFor(() => {
      expect(api.createKnowledgeDoc).toHaveBeenCalledWith({
        title: '新停诊公告',
        docType: 'NOTICE',
        hospitalCode: null,
        department: null,
        content: '本周六门诊正常开放。',
        effectiveFrom: null,
        expireAt: null,
        status: 'ACTIVE',
      });
    });

    fireEvent.click(screen.getByRole('button', { name: '编辑' }));
    await waitFor(() => {
      expect(api.getKnowledgeDoc).toHaveBeenCalledWith(1);
    });
    expect(await screen.findByDisplayValue('完整的空腹抽血注意事项正文')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: '保存' }));
    await waitFor(() => {
      expect(api.updateKnowledgeDoc).toHaveBeenCalledWith(
        1,
        expect.objectContaining({
          title: '空腹抽血检查须知',
          content: '完整的空腹抽血注意事项正文',
        }),
      );
    });
  });

  it('点击重建检索索引后展示索引统计信息', async () => {
    renderPage();
    expect(await screen.findByText('空腹抽血检查须知')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: '重建检索索引' }));

    expect(await screen.findByText('检索索引已重建')).toBeTruthy();
    expect(screen.getByText('8')).toBeTruthy();
    expect(screen.getByText('42')).toBeTruthy();
    expect(screen.getByText('2')).toBeTruthy();
  });
});
