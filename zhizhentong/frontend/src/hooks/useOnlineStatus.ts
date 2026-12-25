import { useEffect, useState } from 'react';

function readOnlineStatus(): boolean {
  return typeof navigator !== 'undefined' ? navigator.onLine : true;
}

/**
 * 追踪浏览器在线/离线状态。
 *
 * 监听 window 的 `online` 与 `offline` 事件并在卸载时清理；
 * 在无 `navigator` 或 `window` 的环境下默认返回 `true`。
 */
export function useOnlineStatus(): boolean {
  const [online, setOnline] = useState<boolean>(() => readOnlineStatus());

  useEffect(() => {
    if (typeof window === 'undefined') return;

    const handleOnline = () => setOnline(true);
    const handleOffline = () => setOnline(false);

    setOnline(readOnlineStatus());
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);

    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, []);

  return online;
}
