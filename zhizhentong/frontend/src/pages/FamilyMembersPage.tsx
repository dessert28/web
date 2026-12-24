import { useCallback, useEffect, useState } from 'react';
import { PageHeader } from '../components/ui/PageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Callout } from '../components/ui/Callout';
import {
  createFamilyMember,
  deleteFamilyMember,
  getFamilyMembers,
  getSelectedMemberId,
  setSelectedMemberId,
  updateFamilyMember,
  type FamilyMember,
} from '../lib/api';

interface FormState {
  id: number | null;
  name: string;
  relation: string;
  birthYear: string;
  gender: string;
  allergies: string;
  chronics: string;
  medications: string;
}

const EMPTY: FormState = {
  id: null,
  name: '',
  relation: '',
  birthYear: '',
  gender: '',
  allergies: '',
  chronics: '',
  medications: '',
};

export default function FamilyMembersPage() {
  const [members, setMembers] = useState<FamilyMember[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState<FormState>(EMPTY);
  const [saving, setSaving] = useState(false);
  const [selected, setSelected] = useState(getSelectedMemberId());

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    const r = await getFamilyMembers();
    if (r.ok) setMembers(r.data);
    else setError(r.failure.kind === 'unreachable' ? '服务未启动' : '读取失败');
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  function switchTo(id: number) {
    setSelectedMemberId(String(id));
    setSelected(String(id));
    window.location.reload();
  }

  function openCreate() {
    setForm(EMPTY);
    setOpen(true);
  }

  function openEdit(m: FamilyMember) {
    setForm({
      id: m.id,
      name: m.name,
      relation: m.relation ?? '',
      birthYear: m.birthYear != null ? String(m.birthYear) : '',
      gender: m.gender ?? '',
      allergies: m.allergies.join(','),
      chronics: m.chronics.join(','),
      medications: m.medications.join(','),
    });
    setOpen(true);
  }

  async function save() {
    if (!form.name.trim()) {
      setError('姓名不能为空');
      return;
    }
    setSaving(true);
    setError(null);
    const payload = {
      name: form.name.trim(),
      relation: form.relation.trim() || undefined,
      birthYear: form.birthYear ? Number(form.birthYear) : null,
      gender: form.gender || null,
      allergies: form.allergies.trim(),
      chronics: form.chronics.trim(),
      medications: form.medications.trim(),
    };
    const r = form.id == null
      ? await createFamilyMember(payload)
      : await updateFamilyMember(form.id, payload);
    setSaving(false);
    if (!r.ok) {
      setError('message' in r.failure ? r.failure.message : '保存失败');
      return;
    }
    setOpen(false);
    await load();
  }

  async function remove(m: FamilyMember) {
    if (!window.confirm(`确定删除家庭成员「${m.name}」吗？其名下历史记录不会自动删除。`)) return;
    const r = await deleteFamilyMember(m.id);
    if (!r.ok) {
      setError('message' in r.failure ? r.failure.message : '删除失败');
      return;
    }
    if (selected === String(m.id)) switchTo(0);
    await load();
  }

  return (
    <div className="mx-auto w-full max-w-2xl space-y-5 px-4 py-6">
      <PageHeader
        title="家庭成员"
        subtitle="添加老人/儿童后，可在顶栏切换成员；预约、病历、摘要和提醒都按当前成员归属。"
      />

      {error ? <Callout tone="neutral" dense>{error}</Callout> : null}

      <SectionTitle count={`${members.length} 位`}>
        成员列表
        <button
          type="button"
          onClick={() => (open ? setOpen(false) : openCreate())}
          className="ml-2 rounded-lg border border-gray-200 bg-surface px-2.5 py-1 text-xs text-gray-700 hover:border-gray-300"
        >
          {open ? '收起' : '添加成员'}
        </button>
      </SectionTitle>

      {open ? (
        <div className="grid gap-2 rounded-xl border border-gray-200 bg-surface p-3 md:grid-cols-2">
          <label className="text-2xs text-gray-500">
            姓名 *
            <input
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <label className="text-2xs text-gray-500">
            关系（如 父亲/女儿）
            <input
              value={form.relation}
              onChange={(e) => setForm({ ...form, relation: e.target.value })}
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <label className="text-2xs text-gray-500">
            出生年份
            <input
              value={form.birthYear}
              onChange={(e) => setForm({ ...form, birthYear: e.target.value })}
              inputMode="numeric"
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <label className="text-2xs text-gray-500">
            性别
            <select
              value={form.gender}
              onChange={(e) => setForm({ ...form, gender: e.target.value })}
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2 text-xs outline-none focus:border-brand-400"
            >
              <option value="">未填写</option>
              <option value="MALE">男</option>
              <option value="FEMALE">女</option>
              <option value="OTHER">其他</option>
            </select>
          </label>
          <label className="text-2xs text-gray-500 md:col-span-2">
            过敏史（逗号分隔）
            <input
              value={form.allergies}
              onChange={(e) => setForm({ ...form, allergies: e.target.value })}
              placeholder="例如 青霉素"
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <label className="text-2xs text-gray-500 md:col-span-2">
            慢病（逗号分隔）
            <input
              value={form.chronics}
              onChange={(e) => setForm({ ...form, chronics: e.target.value })}
              placeholder="例如 高血压,2型糖尿病"
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <label className="text-2xs text-gray-500 md:col-span-2">
            在用药（逗号分隔）
            <input
              value={form.medications}
              onChange={(e) => setForm({ ...form, medications: e.target.value })}
              placeholder="例如 氨氯地平"
              className="mt-1 h-9 w-full rounded-lg border border-gray-200 bg-surface px-2.5 text-xs outline-none focus:border-brand-400"
            />
          </label>
          <div className="flex gap-2 md:col-span-2">
            <button
              type="button"
              disabled={saving}
              onClick={() => void save()}
              className="rounded-lg bg-action px-3 py-1.5 text-xs font-medium text-white disabled:opacity-50"
            >
              {saving ? '保存中…' : form.id == null ? '添加' : '保存修改'}
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => setOpen(false)}
              className="rounded-lg border border-gray-300 bg-surface px-3 py-1.5 text-xs text-gray-600"
            >
              取消
            </button>
          </div>
        </div>
      ) : null}

      {loading ? (
        <p className="text-xs text-gray-400">读取中…</p>
      ) : (
        <ul className="space-y-2">
          {members.map((m) => {
            const current = selected === String(m.id) || (m.self && selected === '0');
            return (
              <li
                key={m.id}
                className={
                  'rounded-xl border p-3 ' +
                  (current ? 'border-brand-300 bg-brand-50' : 'border-gray-200 bg-surface')
                }
              >
                <div className="flex flex-wrap items-baseline gap-2">
                  <span className="text-sm font-medium text-gray-900">
                    {m.self ? '本人' : m.name}
                  </span>
                  <span className="text-xs text-gray-500">
                    {m.relation || ''}
                    {m.birthYear ? ` · ${m.birthYear} 年生` : ''}
                    {m.gender ? ` · ${m.gender}` : ''}
                  </span>
                  {current ? (
                    <span className="rounded bg-brand-100 px-1.5 py-0.5 text-2xs text-brand-700">
                      当前
                    </span>
                  ) : (
                    <button
                      type="button"
                      onClick={() => switchTo(m.id)}
                      className="ml-auto rounded-lg border border-brand-300 bg-surface px-2.5 py-1 text-xs text-brand-700"
                    >
                      切换到此成员
                    </button>
                  )}
                  {!m.self ? (
                    <span className="ml-auto flex gap-1.5">
                      <button
                        type="button"
                        onClick={() => openEdit(m)}
                        className="text-xs text-gray-500 underline underline-offset-2"
                      >
                        编辑
                      </button>
                      <button
                        type="button"
                        onClick={() => void remove(m)}
                        className="text-xs text-red-500 underline underline-offset-2"
                      >
                        删除
                      </button>
                    </span>
                  ) : null}
                </div>
                <p className="mt-1 text-xs leading-relaxed text-gray-600">
                  过敏：{m.allergies.join('、') || '未记录'} · 慢病：{m.chronics.join('、') || '未记录'}
                  · 在用药：{m.medications.join('、') || '未记录'}
                </p>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
