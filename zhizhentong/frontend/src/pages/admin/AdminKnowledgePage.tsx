/* ------------------------------------------------------------------
 * 导诊知识库管理
 *
 * 管理院方上传的就诊须知、科室介绍、检查须知、用药指导文档，
 * 支持多条件筛选、编辑（按需拉取全文）、删除，以及显式重建检索索引。
 * ------------------------------------------------------------------ */

import { useEffect, useRef, useState } from 'react';
import {
  AdminField,
  AdminShell,
  adminFieldClass,
  adminTextareaClass,
} from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import { SectionTitle } from '../../components/ui/SectionTitle';
import {
  createKnowledgeDoc,
  deleteKnowledgeDoc,
  failureMessage,
  getKnowledgeDoc,
  listAdminHospitals,
  listKnowledgeDocs,
  reindexKnowledge,
  updateKnowledgeDoc,
  type AdminHospital,
  type KnowledgeDoc,
  type KnowledgeReindexResult,
  type PageData,
} from '../../lib/api';

const PAGE_SIZE = 20;

const DOC_TYPES = [
  { value: 'NOTICE', label: '就诊须知', badgeClass: 'border-appt-line bg-appt-soft text-appt' },
  {
    value: 'DEPARTMENT_INTRO',
    label: '科室介绍',
    badgeClass: 'border-brand-200 bg-brand-50 text-brand-700',
  },
  {
    value: 'EXAM_GUIDE',
    label: '检查须知',
    badgeClass: 'border-clinical-line bg-clinical-soft text-clinical',
  },
  {
    value: 'MEDICATION_GUIDE',
    label: '用药指导',
    badgeClass: 'border-alert-line bg-alert-soft text-alert',
  },
  {
    value: 'DISEASE',
    label: '疾病知识',
    badgeClass: 'border-done-line bg-done-soft text-done',
  },
] as const;

const DOC_STATUSES = [
  { value: 'ACTIVE', label: '已启用', badgeClass: 'border-done-line bg-done-soft text-done' },
  { value: 'DRAFT', label: '草稿', badgeClass: 'border-gray-200 bg-gray-100 text-gray-600' },
  { value: 'EXPIRED', label: '已过期', badgeClass: 'border-alert-line bg-alert-soft text-alert' },
] as const;

function docTypeMeta(docType: string) {
  return (
    DOC_TYPES.find((t) => t.value === docType) ?? {
      value: docType,
      label: docType,
      badgeClass: 'border-gray-200 bg-gray-100 text-gray-600',
    }
  );
}

function docStatusMeta(status: string) {
  return (
    DOC_STATUSES.find((s) => s.value === status) ?? {
      value: status,
      label: status,
      badgeClass: 'border-gray-200 bg-gray-100 text-gray-600',
    }
  );
}

function formatTime(iso: string | null | undefined): string {
  if (!iso) return '—';
  return iso.slice(0, 16).replace('T', ' ');
}

interface DocForm {
  title: string;
  docType: string;
  hospitalCode: string;
  department: string;
  content: string;
  effectiveFrom: string;
  expireAt: string;
  status: string;
}

const EMPTY_FORM: DocForm = {
  title: '',
  docType: 'NOTICE',
  hospitalCode: '',
  department: '',
  content: '',
  effectiveFrom: '',
  expireAt: '',
  status: 'ACTIVE',
};

export default function AdminKnowledgePage() {
  // 筛选输入与已提交条件分开，避免每敲一个字就发一次列表请求
  const [keywordInput, setKeywordInput] = useState('');
  const [hospitalInput, setHospitalInput] = useState('');
  const [keyword, setKeyword] = useState('');
  const [hospitalCode, setHospitalCode] = useState('');
  const [docType, setDocType] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(1);

  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);
  const [data, setData] = useState<PageData<KnowledgeDoc> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [reindexing, setReindexing] = useState(false);
  const [reindexResult, setReindexResult] = useState<KnowledgeReindexResult | null>(null);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [form, setForm] = useState<DocForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const editSeqRef = useRef(0);

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await listAdminHospitals({ size: 50 });
      if (!alive || !r.ok) return;
      setHospitals(r.data.records);
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);

    void (async () => {
      const r = await listKnowledgeDocs({
        keyword: keyword || undefined,
        hospitalCode: hospitalCode || undefined,
        docType: docType || undefined,
        status: status || undefined,
        page,
        size: PAGE_SIZE,
      });
      if (!alive) return;
      if (r.ok) {
        setData(r.data);
      } else {
        setData(null);
        setError(failureMessage(r.failure));
      }
      setLoading(false);
    })();

    return () => {
      alive = false;
    };
  }, [keyword, hospitalCode, docType, status, page, reloadKey]);

  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const records = data?.records ?? [];

  function hospitalDisplay(code: string | null): string {
    if (!code) return '全院通用';
    const match = hospitals.find((h) => h.hospitalCode === code);
    return match ? `${match.name} (${code})` : code;
  }

  function applySearch(e: React.FormEvent) {
    e.preventDefault();
    setPage(1);
    setKeyword(keywordInput.trim());
    setHospitalCode(hospitalInput.trim());
  }

  function resetFilters() {
    setKeywordInput('');
    setHospitalInput('');
    setKeyword('');
    setHospitalCode('');
    setDocType('');
    setStatus('');
    setPage(1);
  }

  function openNew() {
    editSeqRef.current += 1;
    setEditingId(null);
    setDetailLoading(false);
    setForm(EMPTY_FORM);
    setFormError(null);
    setEditorOpen(true);
  }

  async function openEdit(doc: KnowledgeDoc) {
    const seq = ++editSeqRef.current;
    setEditingId(doc.id);
    setForm({
      title: doc.title,
      docType: doc.docType,
      hospitalCode: doc.hospitalCode ?? '',
      department: doc.department ?? '',
      content: '',
      effectiveFrom: doc.effectiveFrom ?? '',
      expireAt: doc.expireAt ?? '',
      status: doc.status,
    });
    setFormError(null);
    setDetailLoading(true);
    setEditorOpen(true);

    const r = await getKnowledgeDoc(doc.id);
    if (editSeqRef.current !== seq) return;
    setDetailLoading(false);
    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    const full = r.data;
    setForm({
      title: full.title,
      docType: full.docType,
      hospitalCode: full.hospitalCode ?? '',
      department: full.department ?? '',
      content: full.content ?? '',
      effectiveFrom: full.effectiveFrom ?? '',
      expireAt: full.expireAt ?? '',
      status: full.status,
    });
  }

  function closeEditor() {
    editSeqRef.current += 1;
    setEditorOpen(false);
    setEditingId(null);
    setDetailLoading(false);
    setFormError(null);
  }

  async function submitForm() {
    setFormError(null);
    const title = form.title.trim();
    const content = form.content.trim();

    if (!title) {
      setFormError('文档标题不能为空');
      return;
    }
    if (title.length > 200) {
      setFormError('文档标题不能超过 200 个字符');
      return;
    }
    if (!content) {
      setFormError('文档正文不能为空');
      return;
    }
    if (form.effectiveFrom && form.expireAt && form.expireAt < form.effectiveFrom) {
      setFormError('失效日期不能早于生效日期');
      return;
    }

    const payload = {
      title,
      docType: form.docType,
      hospitalCode: form.hospitalCode.trim() || null,
      department: form.department.trim() || null,
      content,
      effectiveFrom: form.effectiveFrom || null,
      expireAt: form.expireAt || null,
      status: form.status,
    };

    setSaving(true);
    const r =
      editingId == null
        ? await createKnowledgeDoc(payload)
        : await updateKnowledgeDoc(editingId, payload);
    setSaving(false);

    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }

    closeEditor();
    if (editingId == null) setPage(1);
    setReloadKey((k) => k + 1);
  }

  async function removeDoc(doc: KnowledgeDoc) {
    const yes = window.confirm(`确定删除文档「${doc.title}」吗？删除后将不再参与导诊检索。`);
    if (!yes) return;
    const r = await deleteKnowledgeDoc(doc.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    if (editingId === doc.id) closeEditor();
    setReloadKey((k) => k + 1);
  }

  async function handleReindex() {
    setError(null);
    setReindexing(true);
    const r = await reindexKnowledge({ scope: 'ALL' });
    setReindexing(false);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    setReindexResult(r.data);
    setReloadKey((k) => k + 1);
  }

  const hasFilters = Boolean(keyword || hospitalCode || docType || status);

  return (
    <AdminShell
      title="导诊知识库"
      subtitle="维护院方就诊须知、科室介绍、检查与用药指南，支持切块入库与重建检索索引"
      action={
        <div className="flex flex-wrap gap-2">
          <Button
            variant="secondary"
            onClick={() => void handleReindex()}
            disabled={reindexing}
          >
            {reindexing ? '重建中…' : '重建检索索引'}
          </Button>
          <Button onClick={openNew}>新增文档</Button>
        </div>
      }
    >
      <datalist id="knowledge-hospital-options">
        {hospitals.map((h) => (
          <option key={h.hospitalCode} value={h.hospitalCode}>
            {h.name}
          </option>
        ))}
      </datalist>

      {reindexResult ? (
        <Callout
          tone="neutral"
          dense
          title="检索索引已重建"
          className="mb-3 border-done-line bg-done-soft text-done"
          action={
            <button
              type="button"
              onClick={() => setReindexResult(null)}
              className="text-xs text-done underline-offset-2 hover:underline"
            >
              收起
            </button>
          }
        >
          已索引 <span className="font-semibold tabular-nums">{reindexResult.documents}</span> 篇有效文档，
          共 <span className="font-semibold tabular-nums">{reindexResult.chunks}</span> 个切片，
          跳过过期文档 <span className="font-semibold tabular-nums">{reindexResult.skippedExpired}</span> 篇
          （完成于 {formatTime(reindexResult.finishedAt)}）。
        </Callout>
      ) : null}

      {editorOpen ? (
        <Card className="mb-3">
          <SectionTitle>{editingId == null ? '新增知识文档' : `编辑文档 #${editingId}`}</SectionTitle>

          {detailLoading ? (
            <div className="py-8 text-center text-xs text-gray-400">正在载入文档全文…</div>
          ) : (
            <div className="space-y-2.5">
              <div className="grid gap-2.5 sm:grid-cols-3">
                <AdminField label="标题" className="sm:col-span-2">
                  <input
                    className={adminFieldClass}
                    value={form.title}
                    onChange={(e) => setForm({ ...form, title: e.target.value })}
                    placeholder="例如 空腹抽血检查注意事项"
                    maxLength={200}
                  />
                </AdminField>

                <AdminField label="文档类型">
                  <select
                    className={adminFieldClass}
                    value={form.docType}
                    onChange={(e) => setForm({ ...form, docType: e.target.value })}
                  >
                    {DOC_TYPES.map((t) => (
                      <option key={t.value} value={t.value}>
                        {t.label}
                      </option>
                    ))}
                  </select>
                </AdminField>
              </div>

              <div className="grid gap-2.5 sm:grid-cols-3">
                <AdminField label="适用院区" hint="留空表示全院通用">
                  <input
                    className={adminFieldClass}
                    list="knowledge-hospital-options"
                    value={form.hospitalCode}
                    onChange={(e) => setForm({ ...form, hospitalCode: e.target.value })}
                    placeholder="例如 Z2-JFL"
                  />
                </AdminField>

                <AdminField label="适用科室" hint="留空表示不限科室">
                  <input
                    className={adminFieldClass}
                    value={form.department}
                    onChange={(e) => setForm({ ...form, department: e.target.value })}
                    placeholder="例如 心血管内科"
                  />
                </AdminField>

                <AdminField label="状态">
                  <select
                    className={adminFieldClass}
                    value={form.status}
                    onChange={(e) => setForm({ ...form, status: e.target.value })}
                  >
                    {DOC_STATUSES.map((s) => (
                      <option key={s.value} value={s.value}>
                        {s.label}
                      </option>
                    ))}
                  </select>
                </AdminField>
              </div>

              <div className="grid gap-2.5 sm:grid-cols-2">
                <AdminField label="生效日期" hint="留空表示立即生效">
                  <input
                    type="date"
                    className={adminFieldClass}
                    value={form.effectiveFrom}
                    onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })}
                  />
                </AdminField>

                <AdminField label="失效日期" hint="留空表示长期有效">
                  <input
                    type="date"
                    className={adminFieldClass}
                    value={form.expireAt}
                    onChange={(e) => setForm({ ...form, expireAt: e.target.value })}
                  />
                </AdminField>
              </div>

              <AdminField label="正文" hint="建议按空行或小标题分段，系统会自动切块建立索引">
                <textarea
                  className={adminTextareaClass}
                  rows={8}
                  value={form.content}
                  onChange={(e) => setForm({ ...form, content: e.target.value })}
                  placeholder="输入完整的须知或指南正文…"
                />
              </AdminField>
            </div>
          )}

          {formError ? (
            <Callout tone="critical" dense className="mt-2.5">
              {formError}
            </Callout>
          ) : null}

          <div className="mt-3 flex gap-2">
            <Button onClick={() => void submitForm()} disabled={saving || detailLoading}>
              {saving ? '保存中…' : '保存'}
            </Button>
            <Button variant="ghost" onClick={closeEditor} disabled={saving}>
              取消
            </Button>
          </div>
        </Card>
      ) : null}

      <Card pad="sm" className="mb-3">
        <form onSubmit={applySearch} className="grid gap-2 md:grid-cols-[1fr_160px_140px_140px_auto]">
          <input
            className={adminFieldClass}
            value={keywordInput}
            onChange={(e) => setKeywordInput(e.target.value)}
            placeholder="搜标题或正文关键词"
            aria-label="搜索关键词"
          />
          <input
            className={adminFieldClass}
            list="knowledge-hospital-options"
            value={hospitalInput}
            onChange={(e) => setHospitalInput(e.target.value)}
            placeholder="院区编码（如 Z2-JFL）"
            aria-label="按院区筛选"
          />
          <select
            className={adminFieldClass}
            value={docType}
            aria-label="按文档类型筛选"
            onChange={(e) => {
              setPage(1);
              setDocType(e.target.value);
            }}
          >
            <option value="">全部类型</option>
            {DOC_TYPES.map((t) => (
              <option key={t.value} value={t.value}>
                {t.label}
              </option>
            ))}
          </select>
          <select
            className={adminFieldClass}
            value={status}
            aria-label="按状态筛选"
            onChange={(e) => {
              setPage(1);
              setStatus(e.target.value);
            }}
          >
            <option value="">全部状态</option>
            {DOC_STATUSES.map((s) => (
              <option key={s.value} value={s.value}>
                {s.label}
              </option>
            ))}
          </select>
          <div className="flex gap-1.5">
            <Button type="submit" variant="secondary">
              搜索
            </Button>
            {hasFilters ? (
              <Button type="button" variant="ghost" onClick={resetFilters}>
                重置
              </Button>
            ) : null}
          </div>
        </form>
      </Card>

      {error ? (
        <Callout tone="critical" dense title="操作未完成" className="mb-3">
          {error}
        </Callout>
      ) : null}

      {loading ? (
        <div className="py-16 text-center text-xs text-gray-400">载入中…</div>
      ) : records.length === 0 ? (
        <Card>
          <div className="py-10 text-center">
            <div className="text-sm text-gray-600">
              {hasFilters ? '没有符合筛选条件的文档' : '还没有知识库文档'}
            </div>
            <div className="mt-1 text-xs text-gray-400">
              {hasFilters ? '换个关键词或清空筛选条件再试' : '点击右上角「新增文档」录入第一篇就诊指南'}
            </div>
          </div>
        </Card>
      ) : (
        <ul className="space-y-2">
          {records.map((doc) => {
            const typeMeta = docTypeMeta(doc.docType);
            const statusMeta = docStatusMeta(doc.status);
            return (
              <li key={doc.id}>
                <Card pad="sm">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className={`rounded border px-1.5 py-0.5 text-2xs ${typeMeta.badgeClass}`}>
                      {typeMeta.label}
                    </span>
                    <span className={`rounded border px-1.5 py-0.5 text-2xs ${statusMeta.badgeClass}`}>
                      {statusMeta.label}
                    </span>
                    <span className="rounded bg-gray-100 px-1.5 py-0.5 text-2xs text-gray-600">
                      {hospitalDisplay(doc.hospitalCode)}
                    </span>
                    {doc.department ? (
                      <span className="rounded bg-gray-100 px-1.5 py-0.5 text-2xs text-gray-600">
                        {doc.department}
                      </span>
                    ) : null}
                    <span className="ml-auto text-2xs tabular-nums text-gray-400">
                      {doc.chunkCount} 个切片 · 更新于 {formatTime(doc.updatedAt)}
                    </span>
                  </div>

                  <div className="mt-1.5 text-sm font-medium text-gray-900">{doc.title}</div>
                  {doc.summary ? (
                    <div className="mt-1 line-clamp-2 text-xs leading-relaxed text-gray-500">
                      {doc.summary}
                    </div>
                  ) : null}

                  <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-2xs tabular-nums text-gray-400">
                    <span>生效：{doc.effectiveFrom || '立即生效'}</span>
                    <span>失效：{doc.expireAt || '长期有效'}</span>
                    <span>上次索引：{formatTime(doc.indexedAt)}</span>
                  </div>

                  <div className="mt-2 flex gap-1.5">
                    <Button size="sm" variant="secondary" onClick={() => void openEdit(doc)}>
                      编辑
                    </Button>
                    <Button size="sm" variant="danger" onClick={() => void removeDoc(doc)}>
                      删除
                    </Button>
                  </div>
                </Card>
              </li>
            );
          })}
        </ul>
      )}

      {!loading && total > 0 ? (
        <div className="mt-3 flex items-center justify-between text-xs text-gray-500">
          <span className="tabular-nums">共 {total} 篇文档</span>
          {total > PAGE_SIZE ? (
            <div className="flex items-center gap-2">
              <Button
                size="sm"
                variant="secondary"
                disabled={page <= 1}
                onClick={() => setPage((p) => p - 1)}
              >
                上一页
              </Button>
              <span className="tabular-nums">
                {page} / {totalPages}
              </span>
              <Button
                size="sm"
                variant="secondary"
                disabled={page >= totalPages}
                onClick={() => setPage((p) => p + 1)}
              >
                下一页
              </Button>
            </div>
          ) : null}
        </div>
      ) : null}
    </AdminShell>
  );
}
