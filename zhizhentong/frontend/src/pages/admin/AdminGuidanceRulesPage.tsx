/* ------------------------------------------------------------------
 * 导诊规则配置
 *
 * 管理端维护三类运行时规则：
 *   RED_FLAG   急症红线：命中即短路，直接输出急救指引（不经大模型）
 *   DEPARTMENT 分诊科室：按症状关键词推荐科室与理由
 *   SAFETY     安全审查：拦截/改写诊断、处方、剂量、停药等越界回答
 *
 * 保存后后端立即重建内存规则快照，无需重启；「重新加载规则」用于手动刷新。
 * 规则编码创建后不可修改，避免运行时规则 code 与历史引用失配。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import {
  AdminField,
  AdminShell,
  adminFieldClass,
  adminTextareaClass,
} from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import {
  createGuidanceRule,
  deleteGuidanceRule,
  failureMessage,
  listGuidanceRules,
  refreshGuidanceRules,
  updateGuidanceRule,
  type GuidanceRule,
  type GuidanceRuleCounts,
  type GuidanceRuleType,
  type PageData,
} from '../../lib/api-guidance';

const PAGE_SIZE = 20;

const TYPE_LABELS: Record<string, string> = {
  RED_FLAG: '急症红线',
  DEPARTMENT: '分诊科室',
  SAFETY: '安全审查',
};

interface RuleForm {
  ruleType: GuidanceRuleType;
  code: string;
  name: string;
  pattern: string;
  departments: string;
  action: string;
  replacement: string;
  content: string;
  enabled: boolean;
  sortOrder: string;
}

const EMPTY_FORM: RuleForm = {
  ruleType: 'RED_FLAG',
  code: '',
  name: '',
  pattern: '',
  departments: '',
  action: 'rewritten',
  replacement: '',
  content: '',
  enabled: true,
  sortOrder: '0',
};

export default function AdminGuidanceRulesPage() {
  const [ruleType, setRuleType] = useState('');
  const [keyword, setKeyword] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(1);

  const [data, setData] = useState<PageData<GuidanceRule> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<RuleForm>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [refreshing, setRefreshing] = useState(false);

  useEffect(() => {
    let alive = true;
    setLoading(true);
    setError(null);
    void (async () => {
      const r = await listGuidanceRules({
        ruleType: ruleType || undefined,
        keyword: query || undefined,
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
  }, [ruleType, query, page, reloadKey]);

  const records = data?.records ?? [];
  const total = data?.total ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  function openNew() {
    setEditingId(null);
    setForm(EMPTY_FORM);
    setFormError(null);
    setNotice(null);
    setEditorOpen(true);
  }

  function openEdit(r: GuidanceRule) {
    setEditingId(r.id);
    setForm({
      ruleType: (r.ruleType as GuidanceRuleType) ?? 'RED_FLAG',
      code: r.code,
      name: r.name,
      pattern: r.pattern,
      departments: r.departments ?? '',
      action: r.action ?? 'rewritten',
      replacement: r.replacement ?? '',
      content: r.content ?? '',
      enabled: r.enabled,
      sortOrder: String(r.sortOrder ?? 0),
    });
    setFormError(null);
    setNotice(null);
    setEditorOpen(true);
  }

  async function submit() {
    setFormError(null);
    const code = form.code.trim().toUpperCase();
    if (!/^[A-Z0-9_]{2,40}$/.test(code)) {
      setFormError('规则编码只能是 2-40 位字母、数字或下划线');
      return;
    }
    if (!form.name.trim()) {
      setFormError('规则名称必填');
      return;
    }
    if (!form.pattern.trim()) {
      setFormError('匹配正则必填（每行一条 Java 正则）');
      return;
    }
    if (form.ruleType === 'RED_FLAG' && !form.content.trim()) {
      setFormError('急症红线必须填写急救指引');
      return;
    }
    if (form.ruleType === 'DEPARTMENT' && !form.departments.trim()) {
      setFormError('分诊科室规则必须填写推荐科室（逗号分隔）');
      return;
    }
    if (form.ruleType === 'DEPARTMENT' && !form.content.trim()) {
      setFormError('分诊科室规则必须填写推荐理由');
      return;
    }
    if (form.ruleType === 'SAFETY' && !form.content.trim()) {
      setFormError('安全审查规则必须填写问题说明');
      return;
    }
    if (form.ruleType === 'SAFETY' && form.action === 'rewritten' && !form.replacement.trim()) {
      setFormError('rewritten 动作必须填写改写文案');
      return;
    }
    const sortOrder = Number(form.sortOrder || '0');
    if (!Number.isInteger(sortOrder)) {
      setFormError('排序值必须是整数');
      return;
    }

    setSaving(true);
    const input = {
      ruleType: form.ruleType,
      code,
      name: form.name.trim(),
      pattern: form.pattern.trim(),
      departments:
        form.ruleType === 'DEPARTMENT' ? form.departments.trim() || null : null,
      action: form.ruleType === 'SAFETY' ? form.action : null,
      replacement:
        form.ruleType === 'SAFETY' ? form.replacement.trim() || null : null,
      content: form.content.trim() || null,
      enabled: form.enabled,
      sortOrder,
    };
    const r =
      editingId == null
        ? await createGuidanceRule(input)
        : await updateGuidanceRule(editingId, input);
    setSaving(false);
    if (!r.ok) {
      setFormError(failureMessage(r.failure));
      return;
    }
    setEditorOpen(false);
    setEditingId(null);
    setForm(EMPTY_FORM);
    setNotice(editingId == null ? '规则已新增并立即生效' : '规则已保存并立即生效');
    setReloadKey((k) => k + 1);
  }

  async function remove(r: GuidanceRule) {
    const yes = window.confirm(
      `确定删除规则「${r.name}（${r.code}）」吗？删除后会立即从运行时规则中移除。`,
    );
    if (!yes) return;
    setError(null);
    const res = await deleteGuidanceRule(r.id);
    if (!res.ok) {
      setError(failureMessage(res.failure));
      return;
    }
    setNotice('规则已删除并立即生效');
    setReloadKey((k) => k + 1);
  }

  async function refreshRuntime() {
    setRefreshing(true);
    setError(null);
    setNotice(null);
    const r = await refreshGuidanceRules();
    setRefreshing(false);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    const c: GuidanceRuleCounts = r.data;
    setNotice(
      `已重新加载运行时规则：急症红线 ${c.redFlags} 条，分诊科室 ${c.departmentRules} 条，安全审查 ${c.safetyRules} 条`,
    );
    setReloadKey((k) => k + 1);
  }

  return (
    <AdminShell
      title="导诊规则配置"
      subtitle="维护急症红线、分诊科室与安全审查规则；保存后立即热更新，无需重启后端"
      action={
        <Button variant="secondary" onClick={() => void refreshRuntime()} disabled={refreshing}>
          {refreshing ? '刷新中…' : '重新加载规则'}
        </Button>
      }
    >
      {editorOpen ? (
        <Card className="mb-3">
          <h2 className="text-sm font-semibold text-gray-900">
            {editingId == null ? '新建规则' : `编辑规则 #${editingId}`}
          </h2>
          <div className="mt-3 grid gap-2.5 md:grid-cols-3">
            <AdminField label="规则类型">
              <select
                className={adminFieldClass}
                value={form.ruleType}
                onChange={(e) =>
                  setForm((f) => ({ ...f, ruleType: e.target.value as GuidanceRuleType }))
                }
                aria-label="规则类型"
              >
                <option value="RED_FLAG">急症红线</option>
                <option value="DEPARTMENT">分诊科室</option>
                <option value="SAFETY">安全审查</option>
              </select>
            </AdminField>
            <AdminField label="规则编码">
              <input
                className={adminFieldClass}
                value={form.code}
                disabled={editingId != null}
                onChange={(e) => setForm((f) => ({ ...f, code: e.target.value }))}
                placeholder="如 CHEST_PAIN"
                aria-label="规则编码"
              />
            </AdminField>
            <AdminField label="规则名称">
              <input
                className={adminFieldClass}
                value={form.name}
                onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                placeholder="展示名称"
                aria-label="规则名称"
              />
            </AdminField>
          </div>

          <div className="mt-2.5">
            <AdminField label="匹配正则（每行一条 Java 正则，任一命中即生效）">
              <textarea
                className={adminTextareaClass}
                rows={4}
                value={form.pattern}
                onChange={(e) => setForm((f) => ({ ...f, pattern: e.target.value }))}
                placeholder="例：胸(口|部|前区)?(疼|痛|闷)"
                aria-label="匹配正则"
              />
            </AdminField>
          </div>

          <div className="mt-2.5 grid gap-2.5 md:grid-cols-3">
            {form.ruleType === 'DEPARTMENT' ? (
              <AdminField label="推荐科室（逗号分隔）">
                <input
                  className={adminFieldClass}
                  value={form.departments}
                  onChange={(e) => setForm((f) => ({ ...f, departments: e.target.value }))}
                  placeholder="如 心血管内科"
                  aria-label="推荐科室"
                />
              </AdminField>
            ) : null}
            {form.ruleType === 'SAFETY' ? (
              <>
                <AdminField label="处理动作">
                  <select
                    className={adminFieldClass}
                    value={form.action}
                    onChange={(e) => setForm((f) => ({ ...f, action: e.target.value }))}
                    aria-label="处理动作"
                  >
                    <option value="rewritten">rewritten（改写）</option>
                    <option value="blocked">blocked（整段拦截）</option>
                    <option value="removed">removed（删除片段）</option>
                    <option value="flagged">flagged（仅标记）</option>
                  </select>
                </AdminField>
                <AdminField label="改写文案（rewritten 必填）">
                  <input
                    className={adminFieldClass}
                    value={form.replacement}
                    onChange={(e) => setForm((f) => ({ ...f, replacement: e.target.value }))}
                    placeholder="命中后替换成的文字"
                    aria-label="改写文案"
                  />
                </AdminField>
              </>
            ) : null}
            <AdminField label="排序（小的先匹配）">
              <input
                type="number"
                className={adminFieldClass}
                value={form.sortOrder}
                onChange={(e) => setForm((f) => ({ ...f, sortOrder: e.target.value }))}
                aria-label="排序"
              />
            </AdminField>
          </div>

          <div className="mt-2.5">
            <AdminField
              label={
                form.ruleType === 'RED_FLAG'
                  ? '急救指引（命中后直接输出给患者）'
                  : form.ruleType === 'DEPARTMENT'
                    ? '推荐理由'
                    : '问题说明（命中后展示给审核者）'
              }
            >
              <textarea
                className={adminTextareaClass}
                rows={3}
                value={form.content}
                onChange={(e) => setForm((f) => ({ ...f, content: e.target.value }))}
                aria-label="规则说明"
              />
            </AdminField>
          </div>

          <label className="mt-2.5 inline-flex items-center gap-1.5 text-xs text-gray-600">
            <input
              type="checkbox"
              checked={form.enabled}
              onChange={(e) => setForm((f) => ({ ...f, enabled: e.target.checked }))}
            />
            启用该规则
          </label>

          {formError ? (
            <Callout tone="critical" dense className="mt-2.5">
              {formError}
            </Callout>
          ) : null}

          <div className="mt-3 flex gap-2">
            <Button onClick={() => void submit()} disabled={saving}>
              {saving ? '保存中…' : '保存'}
            </Button>
            <Button
              variant="ghost"
              onClick={() => {
                setEditorOpen(false);
                setEditingId(null);
              }}
              disabled={saving}
            >
              取消
            </Button>
          </div>
        </Card>
      ) : null}

      {notice ? (
        <Callout tone="neutral" dense className="mb-2">
          {notice}
        </Callout>
      ) : null}

      <Card pad="sm">
        <div className="flex flex-wrap gap-2">
          <select
            className={adminFieldClass}
            value={ruleType}
            onChange={(e) => {
              setPage(1);
              setRuleType(e.target.value);
            }}
            aria-label="筛选规则类型"
          >
            <option value="">全部类型</option>
            <option value="RED_FLAG">急症红线</option>
            <option value="DEPARTMENT">分诊科室</option>
            <option value="SAFETY">安全审查</option>
          </select>
          <form
            className="flex flex-1 gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              setPage(1);
              setQuery(keyword.trim());
            }}
          >
            <input
              className={adminFieldClass}
              value={keyword}
              onChange={(e) => setKeyword(e.target.value)}
              placeholder="搜编码、名称或说明"
              aria-label="搜索规则"
            />
            <Button type="submit" variant="secondary" className="shrink-0">
              搜索
            </Button>
          </form>
          <Button type="button" onClick={openNew} className="shrink-0">
            新建规则
          </Button>
        </div>
      </Card>

      {error ? (
        <Callout tone="critical" dense title="操作未完成" className="mt-2">
          {error}
        </Callout>
      ) : null}

      <Card pad="none" className="mt-2 overflow-hidden">
        {loading ? (
          <div className="py-16 text-center text-xs text-gray-400">载入中…</div>
        ) : records.length === 0 ? (
          <div className="py-16 text-center">
            <div className="text-sm text-gray-600">没有符合条件的规则</div>
            <div className="mt-1 text-xs text-gray-400">
              {query || ruleType ? '换个筛选条件试试' : '点右上角「新建规则」添加第一条'}
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[900px] border-collapse text-left text-sm">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-xs text-gray-500">
                  <th className="px-3 py-2 font-medium">类型 / 标识</th>
                  <th className="px-3 py-2 font-medium">名称</th>
                  <th className="px-3 py-2 font-medium">匹配正则</th>
                  <th className="px-3 py-2 font-medium">配置</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {records.map((r) => (
                  <tr key={r.id} className="border-b border-gray-100 last:border-0 align-top">
                    <td className="px-3 py-2">
                      <span className="inline-flex rounded-full bg-brand-50 px-2 py-0.5 text-2xs font-medium text-brand-700">
                        {TYPE_LABELS[r.ruleType] ?? r.ruleType}
                      </span>
                      <div className="mt-1 font-mono text-2xs text-gray-500">{r.code}</div>
                      <div className="text-2xs text-gray-400">排序 {r.sortOrder}</div>
                    </td>
                    <td className="px-3 py-2 text-gray-800">{r.name}</td>
                    <td className="max-w-[260px] px-3 py-2">
                      <pre
                        className="max-h-24 overflow-auto whitespace-pre-wrap break-all rounded bg-gray-50 p-1.5 font-mono text-2xs text-gray-600"
                        title={r.pattern}
                      >
                        {r.pattern}
                      </pre>
                    </td>
                    <td className="max-w-[260px] px-3 py-2 text-xs leading-relaxed text-gray-600">
                      {r.ruleType === 'DEPARTMENT' ? (
                        <div>科室：{r.departments || '—'}</div>
                      ) : null}
                      {r.ruleType === 'SAFETY' ? (
                        <div>
                          动作：{r.action || '—'}
                          {r.replacement ? ` → ${r.replacement}` : ''}
                        </div>
                      ) : null}
                      <div className="text-gray-500">{r.content || '—'}</div>
                    </td>
                    <td className="px-3 py-2">
                      <span
                        className={
                          'inline-flex rounded-full px-2 py-0.5 text-2xs font-medium ' +
                          (r.enabled ? 'bg-done-soft text-done' : 'bg-gray-100 text-gray-500')
                        }
                      >
                        {r.enabled ? '已启用' : '已停用'}
                      </span>
                    </td>
                    <td className="px-3 py-2 text-right">
                      <div className="flex items-center justify-end gap-1.5">
                        <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
                          编辑
                        </Button>
                        <Button size="sm" variant="ghost" onClick={() => void remove(r)}>
                          删除
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {total > 0 ? (
        <div className="mt-3 flex items-center justify-end gap-2 text-xs text-gray-500">
          <span>
            共 {total} 条 · 第 {page} / {totalPages} 页
          </span>
          <Button
            size="sm"
            variant="secondary"
            disabled={page <= 1 || loading}
            onClick={() => setPage((p) => Math.max(1, p - 1))}
          >
            上一页
          </Button>
          <Button
            size="sm"
            variant="secondary"
            disabled={page >= totalPages || loading}
            onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
          >
            下一页
          </Button>
        </div>
      ) : null}
    </AdminShell>
  );
}
