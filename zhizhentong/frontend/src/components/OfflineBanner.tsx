import { useOnlineStatus } from '../hooks/useOnlineStatus';

/**
 * 离线状态提示条。
 *
 * 在线时返回 `null`；离线时渲染柔和的琥珀色无障碍状态条（`role="status"`），
 * 提示用户端侧脱敏与已缓存病历仍可使用。
 */
export function OfflineBanner() {
  const online = useOnlineStatus();
  if (online) return null;

  return (
    <div
      role="status"
      aria-live="polite"
      className="no-print border-b border-amber-200 bg-amber-50 px-4 py-2 text-center text-xs leading-relaxed text-amber-800"
    >
      当前处于离线模式：本机隐私脱敏与已缓存病历仍可使用，恢复联网后可继续 AI 导诊。
    </div>
  );
}

export default OfflineBanner;
