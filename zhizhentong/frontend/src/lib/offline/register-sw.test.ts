import { describe, expect, it, vi } from 'vitest';
import { registerServiceWorker } from './register-sw';

describe('registerServiceWorker', () => {
  it('开发模式下不注册 Service Worker 并返回 false', async () => {
    const register = vi.fn().mockResolvedValue({} as ServiceWorkerRegistration);

    const ok = await registerServiceWorker({
      isProd: false,
      sw: { register },
    });

    expect(ok).toBe(false);
    expect(register).not.toHaveBeenCalled();
  });

  it('不支持 serviceWorker 时直接返回 false', async () => {
    const ok = await registerServiceWorker({
      isProd: true,
      sw: undefined,
    });

    expect(ok).toBe(false);
  });

  it('生产模式下注册 /sw.js 并返回 true', async () => {
    const register = vi.fn().mockResolvedValue({} as ServiceWorkerRegistration);

    const ok = await registerServiceWorker({
      isProd: true,
      sw: { register },
    });

    expect(ok).toBe(true);
    expect(register).toHaveBeenCalledTimes(1);
    expect(register).toHaveBeenCalledWith('/sw.js');
  });

  it('注册抛错时静默吞掉并返回 false', async () => {
    const register = vi.fn().mockRejectedValue(new Error('SW registration failed'));

    const ok = await registerServiceWorker({
      isProd: true,
      sw: { register },
    });

    expect(ok).toBe(false);
    expect(register).toHaveBeenCalledWith('/sw.js');
  });
});
