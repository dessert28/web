/**
 * Service Worker 注册封装。
 *
 * 仅在生产构建且浏览器支持 `navigator.serviceWorker` 时注册 `/sw.js`，
 * 注册失败静默降级，避免影响首屏启动。
 */
export interface RegisterServiceWorkerOptions {
  isProd?: boolean;
  sw?: Pick<ServiceWorkerContainer, 'register'>;
}

export async function registerServiceWorker(
  opts?: RegisterServiceWorkerOptions,
): Promise<boolean> {
  const isProd =
    opts?.isProd ??
    Boolean((import.meta as ImportMeta & { env?: { PROD?: boolean } }).env?.PROD);
  const sw =
    opts && 'sw' in opts
      ? opts.sw
      : typeof navigator !== 'undefined'
        ? navigator.serviceWorker
        : undefined;

  if (!isProd || !sw) {
    return false;
  }

  try {
    await sw.register('/sw.js', { updateViaCache: 'none' });
    return true;
  } catch {
    return false;
  }
}

/**
 * 监听 Service Worker 控制权切换（`controllerchange`），用于提示用户刷新以使用新版本。
 *
 * 首次安装时 `controller` 为空，此时不注册监听、返回空清理函数，
 * 避免新装用户一进来就收到"有新版本"的误提示。
 */
export function subscribeServiceWorkerUpdates(
  onUpdate: () => void,
  sw?: Pick<
    ServiceWorkerContainer,
    'controller' | 'addEventListener' | 'removeEventListener'
  > | null,
): () => void {
  const container =
    sw !== undefined
      ? sw
      : typeof navigator !== 'undefined'
        ? navigator.serviceWorker
        : null;
  if (!container || !container.controller) {
    return () => {};
  }

  const handler = () => onUpdate();
  container.addEventListener('controllerchange', handler);
  return () => container.removeEventListener('controllerchange', handler);
}
