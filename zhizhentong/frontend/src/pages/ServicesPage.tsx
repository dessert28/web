/* ------------------------------------------------------------------
 * 院内公共服务
 *
 * 患者 / 登录用户在这里查看所选院区的就医指南、健康教育资料，
 * 并在院内聊天室与院方沟通。资源列表是公开接口，未登录也能看；
 * 聊天室需要登录，未登录时明确给出登录入口而不是静默失败。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { PageHeader } from '../components/ui/PageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Card } from '../components/ui/Card';
import { Callout } from '../components/ui/Callout';
import { Button } from '../components/ui/Button';
import {
  currentToken,
  failureMessage,
  hospitalName,
  loadHospitalCatalog,
  type HospitalCatalogEntry,
} from '../lib/api';
import {
  listChatMessages,
  listResources,
  postChatMessage,
  type ChatMessage,
  type SharedResource,
} from '../lib/api-patient';

const RESOURCE_TYPE_LABEL: Record<string, string> = {
  GUIDE: '就医指南',
  EDUCATION: '健康教育',
  NOTICE: '通知公告',
  SERVICE: '便民服务',
  OTHER: '其他',
};

const ROLE_LABEL: Record<string, string> = {
  PATIENT: '患者',
  DOCTOR: '医生',
  ADMIN: '管理员',
};

function ResourceLink({ url }: { url: string | null }) {
  if (!url) return null;
  const cls =
    'inline-flex items-center rounded-lg border border-gray-200 bg-surface px-2.5 py-1 text-xs font-medium text-brand-700 transition-colors hover:border-brand-300';
  if (url.startsWith('/')) {
    return (
      <Link to={url} className={cls}>
        查看详情
      </Link>
    );
  }
  return (
    <a href={url} target="_blank" rel="noreferrer" className={cls}>
      打开链接
    </a>
  );
}

export default function ServicesPage() {
  const loggedIn = Boolean(currentToken());

  const [catalog, setCatalog] = useState<HospitalCatalogEntry[]>([]);
  const [catalogLoading, setCatalogLoading] = useState(true);
  const [catalogError, setCatalogError] = useState<string | null>(null);
  const [hospitalCode, setHospitalCode] = useState('');

  const [resources, setResources] = useState<SharedResource[]>([]);
  const [resourcesLoading, setResourcesLoading] = useState(true);
  const [resourcesError, setResourcesError] = useState<string | null>(null);
  const [resourceReload, setResourceReload] = useState(0);

  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [messagesLoading, setMessagesLoading] = useState(false);
  const [messagesError, setMessagesError] = useState<string | null>(null);
  const [chatReload, setChatReload] = useState(0);

  const [draft, setDraft] = useState('');
  const [posting, setPosting] = useState(false);
  const [postError, setPostError] = useState<string | null>(null);

  /* ---------- 院区目录 ---------- */
  useEffect(() => {
    let alive = true;
    setCatalogLoading(true);
    setCatalogError(null);
    void (async () => {
      const r = await loadHospitalCatalog();
      if (!alive) return;
      if (r.ok) {
        setCatalog(r.data);
        if (r.data.length > 0) {
          setHospitalCode((prev) => prev || r.data![0]!.code);
        }
      } else {
        setCatalogError(failureMessage(r.failure));
      }
      setCatalogLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, []);

  /* ---------- 公共资源（公开接口） ---------- */
  useEffect(() => {
    let alive = true;
    setResourcesLoading(true);
    setResourcesError(null);
    void (async () => {
      const r = await listResources(hospitalCode ? { hospitalCode } : {});
      if (!alive) return;
      if (r.ok) {
        setResources(r.data);
      } else {
        setResources([]);
        setResourcesError(failureMessage(r.failure));
      }
      setResourcesLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [hospitalCode, resourceReload]);

  /* ---------- 聊天室消息（需登录） ---------- */
  useEffect(() => {
    if (!hospitalCode || !loggedIn) {
      setMessages([]);
      setMessagesLoading(false);
      setMessagesError(null);
      return;
    }
    let alive = true;
    setMessagesLoading(true);
    setMessagesError(null);
    void (async () => {
      const r = await listChatMessages(hospitalCode, 50);
      if (!alive) return;
      if (r.ok) {
        setMessages(r.data);
      } else {
        setMessages([]);
        setMessagesError(failureMessage(r.failure));
      }
      setMessagesLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [hospitalCode, loggedIn, chatReload]);

  async function sendMessage() {
    setPostError(null);
    const text = draft.trim();
    if (!hospitalCode) {
      setPostError('请先选择院区');
      return;
    }
    if (!text) {
      setPostError('请输入消息内容');
      return;
    }
    setPosting(true);
    const r = await postChatMessage(hospitalCode, text);
    setPosting(false);
    if (!r.ok) {
      setPostError(failureMessage(r.failure));
      return;
    }
    setDraft('');
    setChatReload((k) => k + 1);
  }

  return (
    <div className="pb-4">
      <PageHeader
        eyebrow="院内公共服务"
        title="公共资源与院内聊天室"
        subtitle="查看所选院区的就医指南和健康教育资料，也可以在聊天室向院方提问。"
      />

      {catalogError ? (
        <Callout tone="neutral" dense className="mt-4" title="院区目录没取到">
          {catalogError}
        </Callout>
      ) : null}

      {/* ---------------- 院区选择 ---------------- */}
      <section className="mt-5">
        <SectionTitle>选择院区</SectionTitle>
        {catalogLoading ? (
          <div className="text-xs text-gray-400">院区加载中…</div>
        ) : catalog.length === 0 ? (
          <Callout tone="neutral" dense>
            暂无可选院区。
          </Callout>
        ) : (
          <div className="flex flex-wrap gap-1.5" role="group" aria-label="选择院区">
            {catalog.map((h) => {
              const on = h.code === hospitalCode;
              return (
                <button
                  key={h.code}
                  type="button"
                  aria-pressed={on}
                  onClick={() => setHospitalCode(h.code)}
                  className={
                    'rounded-xl border px-3 py-2 text-left text-xs leading-snug transition-colors ' +
                    (on
                      ? 'border-brand-300 bg-brand-50 font-semibold text-brand-800'
                      : 'border-gray-200 bg-surface text-gray-600 hover:border-brand-200')
                  }
                >
                  {h.name}
                </button>
              );
            })}
          </div>
        )}
      </section>

      {/* ---------------- 公共资源 ---------------- */}
      <section className="mt-6">
        <SectionTitle count={resourcesLoading ? undefined : `${resources.length} 项`}>
          院内公共资源
        </SectionTitle>

        {resourcesError ? (
          <Callout
            tone="neutral"
            dense
            title="资源列表没取到"
            className="mb-2"
            action={
              <button
                type="button"
                onClick={() => setResourceReload((k) => k + 1)}
                className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-700"
              >
                重试
              </button>
            }
          >
            {resourcesError}
          </Callout>
        ) : null}

        {resourcesLoading ? (
          <div className="space-y-2">
            {[0, 1, 2].map((i) => (
              <div key={i} className="h-20 animate-pulse rounded-2xl bg-gray-100" />
            ))}
          </div>
        ) : resources.length === 0 ? (
          <Card>
            <div className="py-8 text-center text-sm text-gray-500">
              该院区暂未发布公共资源
            </div>
          </Card>
        ) : (
          <ul className="space-y-2.5">
            {resources.map((r) => (
              <li key={r.id}>
                <Card pad="sm">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="rounded border border-appt-line bg-appt-soft px-1.5 py-0.5 text-2xs text-appt">
                      {RESOURCE_TYPE_LABEL[r.resourceType.toUpperCase()] ?? r.resourceType}
                    </span>
                    <span className="text-2xs text-gray-400">
                      {r.hospitalCode ? hospitalName(r.hospitalCode) : '全院共享'}
                    </span>
                  </div>
                  <div className="mt-2 text-sm font-semibold text-gray-900">{r.title}</div>
                  {r.description ? (
                    <p className="mt-1 text-xs leading-relaxed text-gray-600">{r.description}</p>
                  ) : null}
                  {r.url ? (
                    <div className="mt-2.5">
                      <ResourceLink url={r.url} />
                    </div>
                  ) : null}
                </Card>
              </li>
            ))}
          </ul>
        )}
      </section>

      {/* ---------------- 院内聊天室 ---------------- */}
      <section className="mt-6">
        <SectionTitle count={messages.length > 0 ? `${messages.length} 条` : undefined}>
          院内聊天室
        </SectionTitle>

        {!loggedIn ? (
          <Callout tone="neutral" title="登录后参与院内聊天室">
            <span className="text-xs">
              聊天室消息和发送需要登录。公共资源无需登录即可浏览。
            </span>
            <div className="mt-2">
              <Link
                to="/login"
                className="inline-flex rounded-lg bg-action px-3 py-1.5 text-xs font-medium text-white hover:bg-action-hover"
              >
                去登录
              </Link>
            </div>
          </Callout>
        ) : (
          <Card pad="sm">
            {messagesError ? (
              <Callout
                tone="neutral"
                dense
                className="mb-2"
                title="聊天消息没取到"
                action={
                  <button
                    type="button"
                    onClick={() => setChatReload((k) => k + 1)}
                    className="rounded-lg border border-gray-300 bg-surface px-2.5 py-1 text-xs text-gray-700"
                  >
                    重试
                  </button>
                }
              >
                {messagesError}
              </Callout>
            ) : null}

            {messagesLoading ? (
              <div className="py-6 text-center text-xs text-gray-400">消息加载中…</div>
            ) : messages.length === 0 ? (
              <div className="py-6 text-center text-xs text-gray-400">
                还没有消息，来问第一句吧
              </div>
            ) : (
              <ul className="max-h-80 space-y-2.5 overflow-y-auto pr-0.5">
                {messages.map((m) => {
                  const roleText = m.senderRole
                    ? ROLE_LABEL[m.senderRole.toUpperCase()] ?? m.senderRole
                    : '';
                  const isStaff = m.senderRole === 'ADMIN' || m.senderRole === 'DOCTOR';
                  return (
                    <li
                      key={m.id}
                      className={
                        'rounded-xl border px-3 py-2 ' +
                        (isStaff
                          ? 'border-brand-200 bg-brand-50/60'
                          : 'border-gray-200 bg-gray-50/70')
                      }
                    >
                      <div className="flex flex-wrap items-center gap-1.5 text-2xs">
                        <span className="font-medium text-gray-800">
                          {m.senderName || '未知用户'}
                        </span>
                        {roleText ? (
                          <span
                            className={
                              'rounded px-1 py-0.5 ' +
                              (isStaff
                                ? 'bg-brand-100 text-brand-800'
                                : 'bg-gray-200 text-gray-600')
                            }
                          >
                            {roleText}
                          </span>
                        ) : null}
                        <span className="ml-auto tabular-nums text-gray-400">
                          {(m.createdAt ?? '').slice(0, 16).replace('T', ' ')}
                        </span>
                      </div>
                      <p className="mt-1 whitespace-pre-wrap break-words text-sm leading-relaxed text-gray-800">
                        {m.content}
                      </p>
                    </li>
                  );
                })}
              </ul>
            )}

            <div className="mt-3 border-t border-gray-100 pt-3">
              <label htmlFor="chatroom-input" className="sr-only">
                输入聊天消息
              </label>
              <textarea
                id="chatroom-input"
                rows={2}
                maxLength={1000}
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="向院区提问，例如：周六上午可以空腹抽血吗？"
                className="w-full rounded-xl border border-gray-200 bg-surface px-3 py-2 text-sm leading-relaxed text-gray-800 outline-none transition-colors placeholder:text-gray-400 focus:border-brand-300"
              />
              {postError ? (
                <Callout tone="critical" dense className="mt-2">
                  {postError}
                </Callout>
              ) : null}
              <div className="mt-2 flex items-center gap-2">
                <span className="text-2xs tabular-nums text-gray-400">{draft.length}/1000</span>
                <Button
                  className="ml-auto"
                  size="sm"
                  onClick={() => void sendMessage()}
                  disabled={posting}
                >
                  {posting ? '发送中…' : '发送'}
                </Button>
              </div>
            </div>
          </Card>
        )}
      </section>
    </div>
  );
}
