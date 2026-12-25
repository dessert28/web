/* global self, caches, Response */
const CACHE_NAME = 'zhidao-shell-v1';
const MODEL_CACHE = 'zhidao-models-v1';
const ACTIVE_CACHES = [CACHE_NAME, MODEL_CACHE];

self.addEventListener('install', (event) => {
  event.waitUntil(self.skipWaiting());
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) =>
        Promise.all(
          keys
            .filter((key) => !ACTIVE_CACHES.includes(key))
            .map((key) => caches.delete(key)),
        ),
      )
      .then(() => self.clients.claim()),
  );
});

async function safeCachePut(cache, request, response) {
  try {
    await cache.put(request, response);
  } catch {
    // 缓存写入失败（如配额不足）不应阻断正常响应
  }
}

async function cacheFirst(request, cacheName) {
  const cache = await caches.open(cacheName);
  const cached = await cache.match(request);
  if (cached) return cached;

  const res = await fetch(request);
  if (res && res.ok) {
    await safeCachePut(cache, request, res.clone());
  }
  return res;
}

async function networkFirst(request, cacheName) {
  const cache = await caches.open(cacheName);
  try {
    const res = await fetch(request);
    if (res && res.ok) {
      await safeCachePut(cache, request, res.clone());
    }
    return res;
  } catch {
    const cached = await cache.match(request);
    if (cached) return cached;

    if (request.mode === 'navigate') {
      const fallback = await caches.match('/index.html');
      if (fallback) return fallback;
    }

    return Response.error();
  }
}

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;

  let url;
  try {
    url = new URL(request.url);
  } catch {
    return;
  }

  if (url.protocol !== 'http:' && url.protocol !== 'https:') return;

  // API 响应不缓存，直接走网络
  if (url.pathname.startsWith('/api/')) return;

  // 端侧 ONNX 模型权重：Cache-First
  if (url.pathname.includes('/resolve/main/')) {
    event.respondWith(cacheFirst(request, MODEL_CACHE));
    return;
  }

  // 页面导航与同源静态资源：Network-First，离线时回退缓存
  if (request.mode === 'navigate' || url.origin === self.location.origin) {
    event.respondWith(networkFirst(request, CACHE_NAME));
  }
});
