import { describe, expect, it } from 'vitest';
import { BACKUP_APP, BACKUP_VERSION, parseBackup } from './backup';

const RECORD = {
  id: 'r1',
  rawText: '血常规',
  uploadedAt: 1,
  fileName: '病历.txt',
  fileSize: 9,
  mimeType: 'text/plain',
  visitDate: '2026-12-25',
  hospitalCode: 'Z2-JFL',
  department: '内分泌科',
};

describe('本地备份解析', () => {
  it('合法备份返回记录列表', () => {
    const r = parseBackup(
      JSON.stringify({
        app: BACKUP_APP,
        version: BACKUP_VERSION,
        exportedAt: '2026-12-25T00:00:00.000Z',
        records: [RECORD],
      }),
    );
    expect(r.ok).toBe(true);
    if (r.ok) expect(r.records).toEqual([RECORD]);
  });

  it('非法版本与缺字段记录被拒绝，不静默吞掉', () => {
    expect(parseBackup('not-json').ok).toBe(false);
    expect(parseBackup(JSON.stringify({ app: BACKUP_APP, version: 2, records: [] })).ok).toBe(false);
    expect(
      parseBackup(
        JSON.stringify({
          app: BACKUP_APP,
          version: BACKUP_VERSION,
          records: [{ id: 'r1' }],
        }),
      ).ok,
    ).toBe(false);
  });

  it('检查单结构不合法时拒绝整个文件', () => {
    const result = parseBackup(JSON.stringify({
      app: BACKUP_APP,
      version: BACKUP_VERSION,
      records: [RECORD, { ...RECORD, id: 'r2', examItems: [{ fasting: '是' }] }],
    }));
    expect(result.ok).toBe(false);
  });
});
