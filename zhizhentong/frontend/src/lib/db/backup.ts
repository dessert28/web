/* ------------------------------------------------------------------
 * 本地病历备份文件 —— 原文不出设备的换机/防丢兜底
 *
 * 备份只在浏览器内生成 JSON 文件，不上传任何服务器。导入时逐条校验
 * 必要字段并复用 IndexedDB 的 id 去重；不做“自动同步”，避免把无 E2EE
 * 的跨设备同步伪装成加密方案。
 * ------------------------------------------------------------------ */

import { listRecords, type LocalRecord } from './records';

export const BACKUP_APP = 'zhidao-local-backup';
export const BACKUP_VERSION = 1;

export interface LocalBackup {
  app: typeof BACKUP_APP;
  version: typeof BACKUP_VERSION;
  exportedAt: string;
  records: LocalRecord[];
}

export async function buildBackup(): Promise<LocalBackup> {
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

function isRecordLike(v: unknown): v is LocalRecord {
  if (!v || typeof v !== 'object') return false;
  const r = v as Record<string, unknown>;
  return (
    typeof r.id === 'string' &&
    r.id.length > 0 &&
    typeof r.rawText === 'string' &&
    typeof r.uploadedAt === 'number'
  );
}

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
  const records = o.records.filter(isRecordLike);
  if (records.length !== o.records.length) {
    return { ok: false, message: '备份中有记录缺少必要字段，已中止导入。' };
  }
  return { ok: true, records };
}
