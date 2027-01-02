/* ------------------------------------------------------------------
 * 运行期 BFF 地址配置
 *
 * 安卓版从 WebView 的 https://localhost 加载本地打包资源，同源请求
 * 打不到远端 BFF，所以请求基址必须在运行期可配置：
 *   1. 用户在「我的 → 服务器地址」保存的值（localStorage）优先
 *   2. 构建期 VITE_API_BASE_URL 作为默认值
 *   3. 两者都没有时保持根相对路径（Web 同源部署的默认行为）
 * ------------------------------------------------------------------ */

export const SERVER_URL_KEY = 'zhidao:server-url';

/**
 * 归一化用户填写的 BFF 地址。
 *
 * - 空字符串（含纯空白）返回 `''`，表示使用同源 / 构建期默认值
 * - 只接受 http / https；含用户名、密码、查询串或 hash 的地址拒绝
 * - 去掉末尾 `/`，根路径归一化为 origin
 * - 无法解析返回 `null`
 */
export function normalizeServerUrl(raw: string): string | null {
  const trimmed = raw.trim();
  if (!trimmed) return '';

  let url: URL;
  try {
    url = new URL(trimmed);
  } catch {
    return null;
  }

  if (url.protocol !== 'http:' && url.protocol !== 'https:') return null;
  if (url.username || url.password || url.search || url.hash) return null;

  const pathname = url.pathname.replace(/\/+$/, '');
  return pathname ? `${url.origin}${pathname}` : url.origin;
}

/** 构建期默认值（VITE_API_BASE_URL）；未配置或非法时返回 `''` */
export function getDefaultServerUrl(): string {
  // 服务端（Node）没有 vite/client 的 ImportMeta 声明，用可选 env 兼容两边
  const meta = import.meta as ImportMeta & { env?: { VITE_API_BASE_URL?: string } };
  return normalizeServerUrl(meta.env?.VITE_API_BASE_URL ?? '') ?? '';
}

/** 用户在运行期保存的地址；读取不到或损坏时返回 `''` */
export function getStoredServerUrl(): string {
  try {
    const raw = localStorage.getItem(SERVER_URL_KEY);
    if (!raw) return '';
    return normalizeServerUrl(raw) ?? '';
  } catch {
    return '';
  }
}

/** 当前生效的 BFF 地址：运行期配置优先于构建期默认值 */
export function getServerUrl(): string {
  return getStoredServerUrl() || getDefaultServerUrl();
}

/**
 * 保存运行期地址。
 *
 * <p>空字符串表示清除配置并退回默认值。地址非法或存储不可用时返回 false。
 */
export function setServerUrl(raw: string): boolean {
  const normalized = normalizeServerUrl(raw);
  if (normalized === null) return false;

  try {
    if (normalized === '') {
      localStorage.removeItem(SERVER_URL_KEY);
    } else {
      localStorage.setItem(SERVER_URL_KEY, normalized);
    }
    return true;
  } catch {
    return false;
  }
}

/** 把 BFF 根相对路径拼成实际请求地址；未配置基址时保持相对路径 */
export function apiUrl(path: string): string {
  let normalizedPath = path.startsWith('/') ? path : `/${path}`;
  /*
   * 大作业版本已下线 Node BFF：zhidao 前端历史代码里的 `/api/backend/**`
   * 前缀直接映射到 Spring Boot 的同路径 `/api/**`。
   */
  if (normalizedPath === '/api/backend') {
    normalizedPath = '/';
  } else if (normalizedPath.startsWith('/api/backend/')) {
    normalizedPath = normalizedPath.slice('/api/backend'.length);
  }
  const base = getServerUrl();
  return base ? `${base}${normalizedPath}` : normalizedPath;
}

/** 对外分享链接的站点根地址：配置了 BFF 就用它，否则回退当前站点 */
export function publicBaseUrl(): string {
  const configured = getServerUrl();
  if (configured) return configured;
  // 服务端 tsconfig 没有 DOM lib，不直接写 location；globalThis 两边都存在
  const holder = globalThis as { location?: { origin?: string } };
  return holder.location?.origin ?? '';
}
