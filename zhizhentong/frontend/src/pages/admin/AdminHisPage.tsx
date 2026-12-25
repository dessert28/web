/* ------------------------------------------------------------------
 * HIS 接入运维：凭据、推送批次、调阅审计
 *
 * 凭据密钥只在创建/轮换成功后展示一次，列表永远不回显。
 * 院区管理员只能看到自己绑定院区的数据（后端 AdminScopeService 兜底）。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import {
  AdminField,
  AdminShell,
  adminFieldClass,
} from '../../components/admin/AdminShell';
import { Button } from '../../components/ui/Button';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import { SectionTitle } from '../../components/ui/SectionTitle';
import {
  createAdminHisCredential,
  deleteAdminHisCredential,
  failureMessage,
  listAdminAccessAudits,
  listAdminHisCredentials,
  listAdminHisPushes,
  listAdminHospitals,
  rotateAdminHisCredential,
  updateAdminHisCredential,
  type AdminAccessAudit,
  type AdminHisCredential,
  type AdminHospital,
  type HisPushBatch,
} from '../../lib/api';

function formatTime(iso?: string | null): string {
  return iso ? iso.slice(0, 16).replace('T', ' ') : '—';
}

export default function AdminHisPage() {
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);
  const [credentials, setCredentials] = useState<AdminHisCredential[]>([]);
  const [pushes, setPushes] = useState<HisPushBatch[]>([]);
  const [audits, setAudits] = useState<AdminAccessAudit[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [hospitalCode, setHospitalCode] = useState('');
  const [label, setLabel] = useState('PROD');
  const [contact, setContact] = useState('');
  const [saving, setSaving] = useState(false);

  async function reload() {
    setLoading(true);
    setError(null);
    const [c, p, a] = await Promise.all([
      listAdminHisCredentials(),
      listAdminHisPushes(),
      listAdminAccessAudits(),
    ]);
    if (c.ok) setCredentials(c.data);
    else setError(failureMessage(c.failure));
    if (p.ok) setPushes(p.data);
    if (a.ok) setAudits(a.data);
    setLoading(false);
  }

  useEffect(() => {
    let alive = true;
    void (async () => {
      const h = await listAdminHospitals({ size: 50 });
      if (!alive) return;
      if (h.ok) {
        setHospitals(h.data.records);
        setHospitalCode((prev) => prev || h.data.records[0]?.hospitalCode || '');
      }
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    void reload();
  }, []);

  async function create() {
    if (!hospitalCode) {
      setError('请先选择院区');
      return;
    }
    setSaving(true);
    setError(null);
    const r = await createAdminHisCredential({
      hospitalCode,
      label: label.trim() || undefined,
      contact: contact.trim() || undefined,
    });
    setSaving(false);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    setNotice(
      `凭据已创建：appKey=${r.data.credential.appKey}，appSecret=${r.data.appSecret}（只显示这一次，请立即保存）`,
    );
    setFormOpen(false);
    await reload();
  }

  async function toggle(c: AdminHisCredential) {
    const r = await updateAdminHisCredential(c.id, { enabled: !c.enabled });
    if (!r.ok) setError(failureMessage(r.failure));
    await reload();
  }

  async function rotate(c: AdminHisCredential) {
    if (!window.confirm(`确定轮换 ${c.appKey} 的密钥吗？旧密钥会立即失效。`)) return;
    const r = await rotateAdminHisCredential(c.id);
    if (!r.ok) {
      setError(failureMessage(r.failure));
      return;
    }
    setNotice(`新 appSecret=${r.data.appSecret}（只显示这一次，请立即保存）`);
    await reload();
  }

  async function remove(c: AdminHisCredential) {
    if (!window.confirm(`确定删除凭据 ${c.appKey} 吗？`)) return;
    const r = await deleteAdminHisCredential(c.id);
    if (!r.ok) setError(failureMessage(r.failure));
    await reload();
  }

  return (
    <AdminShell
      title="HIS 接入"
      subtitle="院方凭据、推送批次与调阅审计；密钥只在创建/轮换时显示一次"
      action={<Button onClick={() => setFormOpen((v) => !v)}>{formOpen ? '收起' : '新建凭据'}</Button>}
    >
      {error ? (
        <Callout tone="critical" dense title="操作未完成" className="mb-2">
          {error}
        </Callout>
      ) : null}
      {notice ? (
        <Callout tone="neutral" dense className="mb-2">
          <span className="break-all font-mono text-2xs">{notice}</span>
        </Callout>
      ) : null}

      {formOpen ? (
        <Card className="mb-3">
          <SectionTitle>新建 HIS 凭据</SectionTitle>
          <div className="grid gap-2.5 md:grid-cols-3">
            <AdminField label="院区">
              <select
                className={adminFieldClass}
                value={hospitalCode}
                onChange={(e) => setHospitalCode(e.target.value)}
              >
                {hospitals.map((h) => (
                  <option key={h.hospitalCode} value={h.hospitalCode}>
                    {h.name}
                  </option>
                ))}
              </select>
            </AdminField>
            <AdminField label="用途标签" hint="PROD / TEST / ROTATING">
              <input className={adminFieldClass} value={label} onChange={(e) => setLabel(e.target.value)} />
            </AdminField>
            <AdminField label="院方联系人" hint="选填">
              <input className={adminFieldClass} value={contact} onChange={(e) => setContact(e.target.value)} />
            </AdminField>
          </div>
          <div className="mt-3 flex gap-2">
            <Button onClick={() => void create()} disabled={saving}>
              {saving ? '创建中…' : '创建并生成密钥'}
            </Button>
            <Button variant="ghost" onClick={() => setFormOpen(false)}>
              取消
            </Button>
          </div>
        </Card>
      ) : null}

      <Card pad="none" className="mb-3 overflow-hidden">
        <div className="border-b border-gray-100 px-3 py-2">
          <SectionTitle count={`${credentials.length} 套`}>接入凭据</SectionTitle>
        </div>
        {loading ? (
          <div className="py-8 text-center text-xs text-gray-400">载入中…</div>
        ) : credentials.length === 0 ? (
          <div className="py-8 text-center text-xs text-gray-400">还没有凭据</div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[720px] border-collapse text-left text-xs">
              <thead>
                <tr className="border-b border-gray-200 bg-gray-50 text-gray-500">
                  <th className="px-3 py-2 font-medium">院区</th>
                  <th className="px-3 py-2 font-medium">appKey</th>
                  <th className="px-3 py-2 font-medium">标签</th>
                  <th className="px-3 py-2 font-medium">状态</th>
                  <th className="px-3 py-2 font-medium">最后使用</th>
                  <th className="px-3 py-2 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                {credentials.map((c) => (
                  <tr key={c.id} className="border-b border-gray-100 last:border-0">
                    <td className="px-3 py-2 text-gray-700">{c.hospitalCode}</td>
                    <td className="px-3 py-2 font-mono text-gray-700">{c.appKey}</td>
                    <td className="px-3 py-2 text-gray-600">{c.label || '—'}</td>
                    <td className="px-3 py-2">
                      <button
                        type="button"
                        onClick={() => void toggle(c)}
                        className={
                          'rounded-full px-2 py-0.5 ' +
                          (c.enabled ? 'bg-done-soft text-done' : 'bg-gray-100 text-gray-500')
                        }
                      >
                        {c.enabled ? '已启用' : '已停用'}
                      </button>
                    </td>
                    <td className="px-3 py-2 text-gray-500">{formatTime(c.lastUsedAt)}</td>
                    <td className="px-3 py-2 text-right">
                      <div className="flex justify-end gap-1.5">
                        <Button size="sm" variant="secondary" onClick={() => void rotate(c)}>
                          轮换密钥
                        </Button>
                        <Button size="sm" variant="danger" onClick={() => void remove(c)}>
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

      <div className="grid gap-3 lg:grid-cols-2">
        <Card pad="none" className="overflow-hidden">
          <div className="border-b border-gray-100 px-3 py-2">
            <SectionTitle count={`${pushes.length} 批`}>HIS 推送批次</SectionTitle>
          </div>
          {pushes.length === 0 ? (
            <div className="py-8 text-center text-xs text-gray-400">暂无推送记录</div>
          ) : (
            <ul className="max-h-72 divide-y divide-gray-100 overflow-y-auto">
              {pushes.map((p) => (
                <li key={p.id} className="px-3 py-2 text-xs">
                  <div className="flex flex-wrap gap-2">
                    <span className="font-medium text-gray-800">{p.batchId}</span>
                    <span className="text-gray-400">{p.hospitalCode}</span>
                    <span className="ml-auto text-gray-400">{formatTime(p.createdAt)}</span>
                  </div>
                  <div className="mt-0.5 text-gray-500">
                    {p.pushType} · {p.result} · {p.appliedCount}/{p.itemCount}
                    {p.message ? ` · ${p.message}` : ''}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card pad="none" className="overflow-hidden">
          <div className="border-b border-gray-100 px-3 py-2">
            <SectionTitle count={`${audits.length} 条`}>调阅审计</SectionTitle>
          </div>
          {audits.length === 0 ? (
            <div className="py-8 text-center text-xs text-gray-400">暂无调阅记录</div>
          ) : (
            <ul className="max-h-72 divide-y divide-gray-100 overflow-y-auto">
              {audits.map((a) => (
                <li key={a.id} className="px-3 py-2 text-xs">
                  <div className="flex flex-wrap gap-2">
                    <span className="font-medium text-gray-800">{a.action}</span>
                    <span className="text-gray-400">{a.hospitalCode || '—'}</span>
                    <span className="ml-auto text-gray-400">{formatTime(a.createdAt)}</span>
                  </div>
                  <div className="mt-0.5 text-gray-500">
                    患者 #{a.userId ?? '—'} · 记录 {a.itemCount ?? 0} 条
                    {a.doctorId ? ` · 医生 #${a.doctorId}` : ''}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    </AdminShell>
  );
}
