/* ------------------------------------------------------------------
 * 公告与周报（普通 App 内页）
 *
 * 系统公告需要登录（/api/notices），医院周报公开可读
 * （/api/weekly-reports，只返回 PUBLISHED）。
 * 两个请求各自独立处理失败：公告未登录不影响周报展示。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Button, buttonClass } from '../components/ui/Button';
import { Callout } from '../components/ui/Callout';
import { Card } from '../components/ui/Card';
import { PageHeader } from '../components/ui/PageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { failureMessage, getNotices, type Notice } from '../lib/api';
import {
  listPublicWeeklyReports,
  type PublicWeeklyReport,
} from '../lib/api-admin';

const LEVEL_META: Record<string, { label: string; className: string }> = {
  INFO: { label: '通知', className: 'bg-appt-soft text-appt' },
  WARN: { label: '提醒', className: 'bg-alert-soft text-alert' },
  URGENT: { label: '紧急', className: 'bg-critical-solid text-white' },
};

function formatTime(iso: string | null | undefined): string {
  if (!iso) return '';
  return iso.slice(0, 16).replace('T', ' ');
}

export default function NoticesPage() {
  const [notices, setNotices] = useState<Notice[]>([]);
  const [noticesLoading, setNoticesLoading] = useState(true);
  const [noticesError, setNoticesError] = useState<string | null>(null);
  const [needLogin, setNeedLogin] = useState(false);
  const [noticesReloadKey, setNoticesReloadKey] = useState(0);

  const [reports, setReports] = useState<PublicWeeklyReport[]>([]);
  const [reportsLoading, setReportsLoading] = useState(true);
  const [reportsError, setReportsError] = useState<string | null>(null);
  const [reportsReloadKey, setReportsReloadKey] = useState(0);

  useEffect(() => {
    let alive = true;
    setNoticesLoading(true);
    setNoticesError(null);
    setNeedLogin(false);

    void (async () => {
      const r = await getNotices(20);
      if (!alive) return;
      if (r.ok) {
        setNotices(r.data);
      } else {
        setNotices([]);
        if (r.failure.kind === 'unauthorized') {
          setNeedLogin(true);
        } else {
          setNoticesError(failureMessage(r.failure));
        }
      }
      setNoticesLoading(false);
    })();

    return () => {
      alive = false;
    };
  }, [noticesReloadKey]);

  useEffect(() => {
    let alive = true;
    setReportsLoading(true);
    setReportsError(null);

    void (async () => {
      const r = await listPublicWeeklyReports({ limit: 20 });
      if (!alive) return;
      if (r.ok) {
        setReports(r.data);
      } else {
        setReports([]);
        setReportsError(failureMessage(r.failure));
      }
      setReportsLoading(false);
    })();

    return () => {
      alive = false;
    };
  }, [reportsReloadKey]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="公告与周报"
        subtitle="系统公告与各院区已发布的工作周报"
        eyebrow="院方发布"
      />

      <section aria-label="系统公告">
        <SectionTitle count={notices.length ? `${notices.length} 条` : undefined}>系统公告</SectionTitle>
        {noticesLoading ? (
          <Card>
            <div className="py-10 text-center text-xs text-gray-400">载入中…</div>
          </Card>
        ) : needLogin ? (
          <Callout
            tone="neutral"
            title="登录后查看系统公告"
            action={
              <Link to="/login" className={buttonClass({ variant: 'secondary', size: 'sm' })}>
                去登录
              </Link>
            }
          >
            系统公告需要登录账号查看；下方医院周报无需登录即可阅读。
          </Callout>
        ) : noticesError ? (
          <Callout
            tone="neutral"
            title="公告没取到"
            action={
              <Button size="sm" variant="secondary" onClick={() => setNoticesReloadKey((k) => k + 1)}>
                重试
              </Button>
            }
          >
            {noticesError}
          </Callout>
        ) : notices.length === 0 ? (
          <Card>
            <div className="py-10 text-center">
              <div className="text-sm text-gray-600">暂时没有已发布的公告</div>
              <div className="mt-1 text-xs text-gray-400">院方发布公告后会出现在这里</div>
            </div>
          </Card>
        ) : (
          <ul className="space-y-2">
            {notices.map((n) => {
              const meta = LEVEL_META[n.level] ?? { label: '通知', className: 'bg-appt-soft text-appt' };
              return (
                <li key={n.id}>
                  <Card pad="sm">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className={`rounded px-1.5 py-0.5 text-2xs font-medium ${meta.className}`}>
                        {meta.label}
                      </span>
                      {n.pinned ? (
                        <span className="rounded bg-gray-900 px-1.5 py-0.5 text-2xs text-white">
                          置顶
                        </span>
                      ) : null}
                      <span className="ml-auto text-2xs tabular-nums text-gray-400">
                        {formatTime(n.publishedAt ?? n.createdAt)}
                      </span>
                    </div>
                    <div className="mt-1.5 text-sm font-medium text-gray-900">{n.title}</div>
                    <div className="mt-1 whitespace-pre-line text-xs leading-relaxed text-gray-600">
                      {n.content}
                    </div>
                  </Card>
                </li>
              );
            })}
          </ul>
        )}
      </section>

      <section aria-label="医院周报">
        <SectionTitle count={reports.length ? `${reports.length} 篇` : undefined}>医院周报</SectionTitle>
        {reportsLoading ? (
          <Card>
            <div className="py-10 text-center text-xs text-gray-400">载入中…</div>
          </Card>
        ) : reportsError ? (
          <Callout
            tone="neutral"
            title="周报没取到"
            action={
              <Button size="sm" variant="secondary" onClick={() => setReportsReloadKey((k) => k + 1)}>
                重试
              </Button>
            }
          >
            {reportsError}
          </Callout>
        ) : reports.length === 0 ? (
          <Card>
            <div className="py-10 text-center">
              <div className="text-sm text-gray-600">暂时没有已发布的周报</div>
              <div className="mt-1 text-xs text-gray-400">院区发布周报后会出现在这里</div>
            </div>
          </Card>
        ) : (
          <ul className="space-y-2.5">
            {reports.map((r) => (
              <li key={r.id}>
                <Card pad="sm">
                  <div className="flex flex-wrap items-center gap-1.5 text-2xs text-gray-400">
                    <span className="rounded bg-brand-50 px-1.5 py-0.5 font-medium text-brand-700">
                      已发布
                    </span>
                    {r.hospitalCode ? (
                      <span className="rounded bg-gray-100 px-1.5 py-0.5 text-gray-500">
                        {r.hospitalCode}
                      </span>
                    ) : null}
                    <span className="tabular-nums">
                      {r.weekStart} ~ {r.weekEnd}
                    </span>
                    {r.submitter ? <span>· {r.submitter}</span> : null}
                  </div>
                  <div className="mt-1.5 text-sm font-medium text-gray-900">{r.title}</div>
                  <div className="mt-1 whitespace-pre-line text-xs leading-relaxed text-gray-600">
                    {r.content}
                  </div>
                </Card>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
