/* ------------------------------------------------------------------
 * 「我的」—— 个人身份、偏好设置、通知与隐私
 *
 * 改版后，高频的问诊、挂号/院内、病历/健康管家已归入
 * 「导诊」「就医」「档案」三大频道，这里回归干净的个人中心：
 *   1. 个人档案卡（真实身份摘要 + 家庭成员代管入口 + 3 格档案速览）
 *   2. 角色工作台（仅医生 / 管理员显示）
 *   3. 医院通知（公告与周报）
 *   4. 显示与辅助（字号 / 外观）
 *   5. 数据与隐私（模型接口与本地备份 / 隐私与脱敏）
 *   6. 账号（两段式退出确认）
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import Logo from '../components/ui/Logo';
import { Callout } from '../components/ui/Callout';
import {
  ChevronRightIcon,
  GearIcon,
  LockIcon,
  LogoutIcon,
  MoonIcon,
  ReportIcon,
  SlidersIcon,
  TypeIcon,
  UserIcon,
  type IconProps,
} from '../components/ui/icons';
import { TEXT_SCALE_OPTIONS } from '../hooks/useTextScale';
import { THEME_OPTIONS } from '../hooks/useTheme';
import { genderLabel } from '../lib/health/summary-text';
import { useUiPrefs } from '../hooks/ui-prefs';
import { useJudgeMode } from '../hooks/useJudgeMode';
import {
  currentRole,
  ensureLogin,
  getProfile,
  getRecords,
  logout,
  type BackendFailure,
  type MedicalRecord,
  type PatientProfile,
} from '../lib/api';
import { buildTrends } from '../lib/health/markers';
import { buildCheckupSuggestions } from '../lib/health/checkups';
import { dedupeByLatest, extractMedications } from '../lib/health/medications';
import type { ComponentType, ReactNode } from 'react';

interface State {
  loading: boolean;
  failure: BackendFailure | null;
  profile: PatientProfile | null;
  records: MedicalRecord[];
}

const EMPTY: State = { loading: true, failure: null, profile: null, records: [] };

export default function MinePage() {
  const [state, setState] = useState<State>(EMPTY);
  const [confirmLogout, setConfirmLogout] = useState(false);
  const navigate = useNavigate();
  const { scale, setScale, themeMode, setThemeMode } = useUiPrefs();
  const judge = useJudgeMode();
  /*
   * 角色只用来决定「显示哪个入口」，不构成权限边界：
   * sessionStorage 里的值谁都能改，真门禁在后端 hasAnyRole("ADMIN") /
   * hasAnyRole("DOCTOR","ADMIN")。这一层存在的唯一理由是
   * 别让患者点进后台撞一脸 403。
   */
  const role = currentRole();

  const load = useCallback(async () => {
    setState((s) => ({ ...s, loading: true, failure: null }));

    let [prof, rec] = await Promise.all([getProfile(), getRecords()]);

    const unauthorized =
      (!prof.ok && prof.failure.kind === 'unauthorized') ||
      (!rec.ok && rec.failure.kind === 'unauthorized');
    if (unauthorized) {
      const re = await ensureLogin();
      if (re.ok) [prof, rec] = await Promise.all([getProfile(), getRecords()]);
    }

    const failure = (!prof.ok && prof.failure) || (!rec.ok && rec.failure) || null;
    if (failure) {
      setState({ ...EMPTY, loading: false, failure });
      return;
    }

    setState({
      loading: false,
      failure: null,
      profile: prof.ok ? prof.data : null,
      records: rec.ok ? rec.data.records : [],
    });
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const profile = state.profile;
  const records = state.records;

  /* 一句话说清"这是谁的档案"，全部来自真实字段 */
  const identity = profile
    ? [
        profile.age != null ? `${profile.age} 岁` : '',
        genderLabel(profile.gender) ?? '',
        profile.chronics.length > 0 ? `${profile.chronics.length} 项慢病` : '',
        profile.allergies.length > 0 ? `${profile.allergies.length} 项过敏` : '',
      ]
        .filter(Boolean)
        .join(' · ') || '档案还没填完'
    : '还没有建档 · 上传第一份病历就会生成';

  const summary = useMemo(() => {
    const trends = buildTrends(records);
    const checkups = buildCheckupSuggestions(profile?.chronics ?? [], records);
    const dueCount = checkups.filter((c) => c.status === 'DUE').length;
    const medsCount = dedupeByLatest(
      records.flatMap((r) =>
        extractMedications(r.ocrText ?? '', r.hospitalCode, r.visitDate),
      ),
    ).length;
    const abnormalCount = trends.filter(
      (t) => t.points[t.points.length - 1]!.level !== 'normal',
    ).length;
    return { dueCount, medsCount, abnormalCount };
  }, [records, profile]);

  const reminderValue =
    summary.dueCount > 0
      ? `${summary.dueCount} 项到期`
      : summary.abnormalCount > 0
        ? `${summary.abnormalCount} 项异常`
        : '正常';

  const reminderTone: 'alert' | 'clinical' | 'normal' =
    summary.dueCount > 0 ? 'alert' : summary.abnormalCount > 0 ? 'clinical' : 'normal';

  return (
    <div className="space-y-4 pb-4">
      {/* 个人与家庭档案卡：身份摘要 + 家庭成员代管入口 + 三格健康速览 */}
      <section className="rounded-2xl border border-gray-200/80 bg-surface p-4 shadow-card">
        <header className="flex items-center gap-3">
          <Logo size={48} />
          <div className="min-w-0 flex-1">
            <div className="text-[17px] font-semibold text-gray-900">我的健康档案</div>
            <div className="mt-0.5 text-xs leading-relaxed text-gray-500">{identity}</div>
          </div>
          <Link
            to="/family"
            title="老人 / 儿童代管档案"
            className="inline-flex shrink-0 items-center gap-1 rounded-full border border-brand-200 bg-brand-50 px-3 py-1.5 text-xs font-medium text-brand-700 transition-colors hover:bg-brand-100"
          >
            <UserIcon size={13} />
            <span>家庭成员</span>
            <ChevronRightIcon size={13} />
          </Link>
        </header>

        {!state.loading && !state.failure ? (
          <div className="mt-3.5 grid grid-cols-3 gap-2 border-t border-gray-100 pt-3">
            <QuickStat to="/records" label="病历" value={`${records.length} 份`} />
            <QuickStat
              to="/health"
              label="健康提醒"
              value={reminderValue}
              tone={reminderTone}
            />
            <QuickStat to="/summary" label="在用药" value={`${summary.medsCount} 种`} />
          </div>
        ) : null}
      </section>

      {state.loading ? (
        <div className="space-y-2">
          {[0, 1, 2].map((i) => (
            <div key={i} className="h-[62px] animate-pulse rounded-2xl bg-gray-100" />
          ))}
        </div>
      ) : state.failure ? (
        <Callout
          tone="neutral"
          title="暂时读不到你的档案"
          action={
            <button
              type="button"
              onClick={load}
              className="rounded-lg border border-gray-300 bg-surface px-3 py-1 text-xs text-gray-700 hover:border-gray-400"
            >
              重试
            </button>
          }
        >
          <span className="text-xs">
            {state.failure.kind === 'unreachable'
              ? '后端未启动。启动后再试。'
              : state.failure.kind === 'unauthorized'
                ? '登录已失效，请重试。'
                : state.failure.message}
          </span>
        </Callout>
      ) : null}

      {/*
        角色入口。插在资料卡之后、显示设置之前：
        医生/管理员进来第一件事就是找自己的工具，往下翻三屏才看到
        等于没有。普通患者这两条都不渲染 —— 一个点进去只会 403 的
        入口比没有更糟。
      */}
      {role === 'ADMIN' || role === 'DOCTOR' ? (
        <Group title="工作台">
          {role === 'ADMIN' ? (
            <RowLink
              to="/admin"
              Icon={GearIcon}
              title="管理后台"
              sub="用户、院区、公告与数据看板"
            />
          ) : (
            <RowLink
              to="/doctor"
              Icon={UserIcon}
              title="医生工作台"
              sub="查看患者授权的就诊资料"
            />
          )}
        </Group>
      ) : null}

      <Group title="医院通知">
        <RowLink
          to="/notices"
          Icon={ReportIcon}
          title="公告与周报"
          sub="院方公告、停诊提醒与院区工作周报"
        />
      </Group>

      <Group title="显示与辅助">
        <RowControl Icon={TypeIcon} title="字体大小" sub="影响所有页面，下次打开仍然生效">
          <Seg
            options={TEXT_SCALE_OPTIONS}
            value={scale}
            onChange={(v) => setScale(v)}
            label="字体大小"
          />
        </RowControl>
        <RowControl Icon={MoonIcon} title="外观" sub="默认跟随系统，系统变暗时自动跟着变">
          <Seg
            options={THEME_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
            value={themeMode}
            onChange={(v) => setThemeMode(v)}
            label="外观"
          />
        </RowControl>
      </Group>

      <Group title={judge ? '评审与数据' : '数据与隐私'}>
        <RowLink
          to="/settings"
          Icon={SlidersIcon}
          title={judge ? '模型接口与备份（评审模式）' : '模型与本地备份'}
          sub={
            judge
              ? '填写你自己的 API Key，或导出 / 恢复本机病历备份'
              : '配置模型接口，或导出 / 恢复本机病历备份'
          }
        />
        <RowLink
          to="/privacy"
          Icon={LockIcon}
          title="隐私与脱敏"
          sub="文本原文留本机；拍照 / 语音识别前单独提示"
        />
      </Group>

      {/*
        退出做成两段式：先展开确认，再真正执行。
        原因是这一行和「隐私与脱敏」挨着，单段式点一下就退，
        老人在找设置时很容易误触 —— 而误触退出的代价是整屏被登录页替换。
      */}
      <Group title="账号">
        {confirmLogout ? (
          <div className="px-3.5 py-3">
            <p className="text-sm font-medium text-gray-900">确定要退出登录吗？</p>
            <p className="mt-0.5 text-2xs leading-relaxed text-gray-500">
              本机保存的病历与设置不会被删除，下次登录仍可查看。
            </p>
            <div className="mt-3 flex gap-2">
              <button
                type="button"
                onClick={() => setConfirmLogout(false)}
                className="flex-1 rounded-lg border border-gray-300 bg-surface px-3 py-2 text-xs text-gray-700 transition-colors hover:border-gray-400"
              >
                取消
              </button>
              <button
                type="button"
                onClick={() => {
                  logout();
                  navigate('/login', { replace: true });
                }}
                className="flex-1 rounded-lg bg-red-600 px-3 py-2 text-xs font-medium text-white transition-colors hover:bg-red-700"
              >
                确认退出
              </button>
            </div>
          </div>
        ) : (
          <button
            type="button"
            onClick={() => setConfirmLogout(true)}
            className="flex w-full items-center gap-3 px-3.5 py-3 text-left transition-colors hover:bg-gray-50/70"
          >
            <span className="flex h-[34px] w-[34px] shrink-0 items-center justify-center rounded-xl bg-gray-100 text-gray-500">
              <LogoutIcon size={17} />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block text-sm font-medium text-gray-900">退出登录</span>
              <span className="mt-0.5 block text-2xs leading-relaxed text-gray-500">
                退出后需重新登录才能查看健康档案
              </span>
            </span>
            <span className="shrink-0 text-2xs font-medium text-red-600">退出</span>
          </button>
        )}
      </Group>

      <p className="px-1 pt-1 text-2xs leading-relaxed text-gray-400">
        文本病历与服药记录只存在这台设备上，换设备不会同步；拍照与语音识别是例外，操作前会单独提示。
        模型接口的 Key 只保存在这个浏览器里，不会出现在任何接口返回或日志中。
      </p>
    </div>
  );
}

/* ============================ 结构件 ============================ */

function QuickStat({
  to,
  label,
  value,
  tone = 'normal',
}: {
  to: string;
  label: string;
  value: string;
  tone?: 'normal' | 'alert' | 'clinical';
}) {
  const valueClass =
    tone === 'alert'
      ? 'text-alert'
      : tone === 'clinical'
        ? 'text-clinical'
        : 'text-gray-900';

  return (
    <Link
      to={to}
      className="rounded-xl bg-gray-50/80 px-2.5 py-2 text-center transition-colors hover:bg-brand-50/70"
    >
      <div className={`text-sm font-semibold tabular-nums ${valueClass}`}>{value}</div>
      <div className="mt-0.5 text-2xs text-gray-500">{label}</div>
    </Link>
  );
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 className="px-1.5 pb-2 text-2xs font-medium tracking-wide text-gray-400">{title}</h2>
      {/* 组内用一条卡片承载多行，行间用 1px 分隔线 —— 比每行一张卡安静得多 */}
      <div className="overflow-hidden rounded-2xl border border-gray-200/80 bg-surface shadow-card">
        {children}
      </div>
    </section>
  );
}

function RowShell({
  Icon,
  title,
  sub,
  trailing,
  as,
}: {
  Icon: ComponentType<IconProps>;
  title: string;
  sub: string;
  trailing?: ReactNode;
  as?: 'div';
}) {
  const Tag = as ?? 'div';
  return (
    <Tag className="flex items-center gap-3 px-3.5 py-3">
      <span className="flex h-[34px] w-[34px] shrink-0 items-center justify-center rounded-xl bg-brand-50 text-brand-700">
        <Icon size={17} />
      </span>
      <span className="min-w-0 flex-1">
        <span className="block text-sm font-medium text-gray-900">{title}</span>
        <span className="mt-0.5 block text-2xs leading-relaxed text-gray-500">{sub}</span>
      </span>
      {trailing}
    </Tag>
  );
}

function RowLink({
  to,
  Icon,
  title,
  sub,
}: {
  to: string;
  Icon: ComponentType<IconProps>;
  title: string;
  sub: string;
}) {
  return (
    <Link
      to={to}
      className="block border-b border-gray-100 last:border-b-0 transition-colors hover:bg-gray-50/70"
    >
      <RowShell
        Icon={Icon}
        title={title}
        sub={sub}
        trailing={
          <span className="shrink-0 text-gray-300">
            <ChevronRightIcon size={16} />
          </span>
        }
      />
    </Link>
  );
}

function RowControl({
  Icon,
  title,
  sub,
  children,
}: {
  Icon: ComponentType<IconProps>;
  title: string;
  sub: string;
  children: ReactNode;
}) {
  return (
    <div className="border-b border-gray-100 px-3.5 py-3 last:border-b-0">
      <RowShell Icon={Icon} title={title} sub={sub} />
      <div className="pl-[46px] pt-2.5">{children}</div>
    </div>
  );
}

/**
 * 三档分段控件。
 *
 * <p>不用 <select>：原生下拉在手机上会弹一整屏，老人容易点错；
 * 三个并排的按钮一眼能选完，选中的那个还有明确的底色。
 */
function Seg<T extends string>({
  options,
  value,
  onChange,
  label,
}: {
  options: { value: T; label: string }[];
  value: T;
  onChange: (v: T) => void;
  label: string;
}) {
  return (
    <div className="flex gap-1.5 rounded-xl bg-gray-100 p-1" role="group" aria-label={label}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <button
            key={o.value}
            type="button"
            onClick={() => onChange(o.value)}
            aria-pressed={on}
            className={
              'flex-1 rounded-lg px-2 py-1.5 text-xs transition-colors ' +
              (on
                ? 'bg-surface font-semibold text-brand-700 shadow-card'
                : 'text-gray-500 hover:text-gray-800')
            }
          >
            {o.label}
          </button>
        );
      })}
    </div>
  );
}
