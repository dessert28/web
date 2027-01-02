/* ------------------------------------------------------------------
 * SubPageHeader —— 档案频道页面的统一页头（标题 + 副标题 + 操作区）
 *
 * 频道内的多页切换与「我的」返回导航已上移至 AppShell 的 ChannelTabBar，
 * 这里不再重复渲染分页条，避免同一屏出现两层 Tab。
 * ------------------------------------------------------------------ */

import type { ReactNode } from 'react';

export interface SubPageHeaderProps {
  title: ReactNode;
  subtitle?: ReactNode;
  /** 右侧操作（打印、复制这类） */
  action?: ReactNode;
}

export function SubPageHeader({ title, subtitle, action }: SubPageHeaderProps) {
  return (
    <header className="mb-4">
      <h1 className="text-xl font-semibold tracking-tight text-gray-900">{title}</h1>
      {subtitle ? (
        <p className="mt-1.5 text-sm leading-relaxed text-gray-500">{subtitle}</p>
      ) : null}
      {action ? <div className="mt-2.5 flex flex-wrap gap-2">{action}</div> : null}
    </header>
  );
}

export default SubPageHeader;
