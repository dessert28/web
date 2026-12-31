/* ------------------------------------------------------------------
 * 今日健康简报 —— 把跨院档案里"今天最该知道的三件事"放到首页
 *
 * 内容全部由本地记录确定性汇总，不调用大模型；每条都能点回依据页。
 * ------------------------------------------------------------------ */

import { Link } from 'react-router-dom';
import { ArrowRightIcon } from '../ui/icons';
import { usePointerGlow } from '../../hooks/usePointerGlow';

export interface AiDailyBriefProps {
  recordsCount: number;
  hospitalCount: number;
  medCount: number;
  duplicateCount: number;
  dueReminderCount: number;
  medsToAskCount: number;
}

export function AiDailyBrief({
  recordsCount,
  hospitalCount,
  medCount,
  duplicateCount,
  dueReminderCount,
  medsToAskCount,
}: AiDailyBriefProps) {
  const glow = usePointerGlow<HTMLElement>();

  const findings = [
    duplicateCount > 0 ? `发现 ${duplicateCount} 项重复检查` : '',
    dueReminderCount > 0 ? `${dueReminderCount} 项复查已到期` : '',
    medsToAskCount > 0 ? `${medsToAskCount} 项用药需问医生` : '',
  ].filter(Boolean);

  return (
    <section
      ref={glow.ref}
      {...glow.handlers}
      aria-label="今日健康简报"
      className="apple-spotlight overflow-hidden rounded-2xl border border-accent/25 border-l-4 border-l-accent bg-surface/95 p-4 shadow-apple transition-all duration-200 ease-apple hover:border-accent/45"
    >
      <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1">
        <span className="text-2xs font-bold tracking-wide text-accent">今日健康简报</span>
        <span className="text-xs text-gray-500">由你的本地记录自动汇总</span>
      </div>

      {recordsCount === 0 ? (
        <p className="mt-2 text-xs leading-relaxed text-gray-600">
          还没有上传记录。上传第一份病历后，这里会自动汇总跨院重复检查、复查到期与用药提示。
        </p>
      ) : (
        <p className="mt-2 text-sm font-medium leading-relaxed text-gray-900">
          已读 {recordsCount} 份记录 · {hospitalCount} 家医院 · {medCount} 种在用药
        </p>
      )}

      {recordsCount > 0 && findings.length > 0 ? (
        <ul className="mt-2 space-y-1">
          {findings.map((f) => (
            <li key={f} className="flex items-start gap-1.5 text-xs leading-relaxed text-gray-700">
              <span aria-hidden="true" className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-accent" />
              {f}
            </li>
          ))}
        </ul>
      ) : recordsCount > 0 ? (
        <p className="mt-2 text-xs leading-relaxed text-gray-600">
          暂未发现重复检查或到期复查；有新的记录后会在这里更新。
        </p>
      ) : null}

      <div className="mt-3 flex flex-wrap gap-2 text-xs font-medium">
        <Link
          to="/records"
          className="group inline-flex items-center gap-1 rounded-lg border border-accent/30 bg-accent-soft px-2.5 py-1.5 text-accent-strong transition-colors hover:border-accent"
        >
          查看依据
          <ArrowRightIcon
            size={12}
            className="transition-transform duration-150 group-hover:translate-x-0.5"
          />
        </Link>
        <Link
          to="/summary"
          className="group inline-flex items-center gap-1 rounded-lg border border-gray-200 bg-surface px-2.5 py-1.5 text-gray-700 transition-colors hover:border-brand-300 hover:text-brand-700"
        >
          加入就诊摘要
          <ArrowRightIcon
            size={12}
            className="transition-transform duration-150 group-hover:translate-x-0.5"
          />
        </Link>
      </div>
    </section>
  );
}

export default AiDailyBrief;
