/* ------------------------------------------------------------------
 * 本地病历备份文件 —— 原文不出设备的换机/防丢兜底
 *
 * 浏览器在本地生成 JSON 文件。导入时先校验记录，再按 IndexedDB 的 id 去重。
 * ------------------------------------------------------------------ */

import { z } from 'zod';
import { isAvailable, listRecords, type LocalRecord } from './records';

export const BACKUP_APP = 'zhidao-local-backup';
export const BACKUP_VERSION = 1;

export interface LocalBackup {
  app: typeof BACKUP_APP;
  version: typeof BACKUP_VERSION;
  exportedAt: string;
  records: LocalRecord[];
}

export async function buildBackup(): Promise<LocalBackup> {
  if (!(await isAvailable())) {
    throw new Error('浏览器本地存储不可用');
  }
  return {
    app: BACKUP_APP,
    version: BACKUP_VERSION,
    exportedAt: new Date().toISOString(),
    records: await listRecords(),
  };
}

export type ParsedBackup =
  | { ok: true; records: LocalRecord[] }
  | { ok: false; message: string };

const localRecordSchema = z.object({
  id: z.string().min(1),
  fileName: z.string(),
  fileSize: z.number().int().nonnegative(),
  mimeType: z.string(),
  uploadedAt: z.number().int().nonnegative(),
  rawText: z.string(),
  visitDate: z.string(),
  hospitalCode: z.string(),
  department: z.string(),
  kind: z.enum(['record', 'examOrder']).optional(),
  examItems: z.array(z.object({
    name: z.string(),
    placeType: z.string(),
    fasting: z.boolean().nullable(),
    evidence: z.string(),
  })).optional(),
});

/** 解析并校验备份文件；任何不合法字段都给出可操作的错误，不静默吞掉。 */
export function parseBackup(text: string): ParsedBackup {
  let raw: unknown;
  try {
    raw = JSON.parse(text);
  } catch {
    return { ok: false, message: '文件不是合法的 JSON。' };
  }
  if (!raw || typeof raw !== 'object') {
    return { ok: false, message: '备份文件格式不对。' };
  }
  const o = raw as Record<string, unknown>;
  if (o.app !== BACKUP_APP) {
    return { ok: false, message: '这不是智诊通本地备份文件。' };
  }
  if (o.version !== BACKUP_VERSION) {
    return { ok: false, message: `备份版本不支持（需要 v${BACKUP_VERSION}）。` };
  }
  if (!Array.isArray(o.records)) {
    return { ok: false, message: '备份里缺少 records 列表。' };
  }
  const records = z.array(localRecordSchema).safeParse(o.records);
  if (!records.success) {
    return { ok: false, message: '备份中有记录字段缺失或格式错误，已中止导入。' };
  }
  return { ok: true, records: records.data };
}
