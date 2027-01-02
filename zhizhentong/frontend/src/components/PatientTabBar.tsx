/* ------------------------------------------------------------------
 * 患者端底部 Tab 栏（仅 <640px 显示）
 *
 * 手机顶栏不再塞第二行导航：五项在拇指热区固定显示，
 * 安全区左右/底部内边距由 CSS env() 承担，刘海屏与手势条不遮挡。
 * ------------------------------------------------------------------ */

import { Link, useLocation } from 'react-router-dom';
import { PATIENT_NAV, isPatientNavActive } from './patient-nav';

export default function PatientTabBar() {
  const { pathname } = useLocation();

  return (
    <nav
      aria-label="主导航"
      className="patient-tabbar fixed inset-x-0 bottom-0 z-30 border-t border-gray-200/70 bg-surface/95 pb-[env(safe-area-inset-bottom,0px)] backdrop-blur-md sm:hidden print:hidden"
    >
      <div className="mx-auto flex h-16 max-w-2xl items-stretch pl-[max(0.5rem,env(safe-area-inset-left,0px))] pr-[max(0.5rem,env(safe-area-inset-right,0px))]">
        {PATIENT_NAV.map(({ to, label, Icon }) => {
          const active = isPatientNavActive(pathname, to);
          return (
            <Link
              key={to}
              to={to}
              aria-current={active ? 'page' : undefined}
              className={
                'flex min-w-0 flex-1 flex-col items-center justify-center gap-0.5 rounded-xl text-[11px] font-medium transition-colors active:scale-95 ' +
                (active ? 'text-brand-700' : 'text-gray-500 hover:text-gray-900')
              }
            >
              <Icon size={22} />
              <span className="truncate">{label}</span>
            </Link>
          );
        })}
      </div>
    </nav>
  );
}
