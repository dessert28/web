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
    await sw.register('/sw.js');
    return true;
  } catch {
    return false;
  }
}
