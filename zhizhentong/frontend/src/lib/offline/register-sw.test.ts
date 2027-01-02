import { afterEach, describe, expect, it, vi } from 'vitest';
import { registerServiceWorker, subscribeServiceWorkerUpdates } from './register-sw';

type Listener = () => void;
type FakeContainer = Pick<
  ServiceWorkerContainer,
  'controller' | 'addEventListener' | 'removeEventListener'
>;

function createFakeContainer(hasController: boolean) {
  const listeners = new Set<Listener>();
  const addEventListener = vi.fn((_type: string, listener: Listener) => {
    listeners.add(listener);
  });
  const removeEventListener = vi.fn((_type: string, listener: Listener) => {
    listeners.delete(listener);
  });
  const container = {
    controller: hasController ? ({} as ServiceWorker) : null,
    addEventListener,
    removeEventListener,
  } as unknown as FakeContainer;
  return {
    container,
    addEventListener,
    removeEventListener,
    emitControllerChange() {
      for (const listener of listeners) listener();
    },
  };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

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

  it('生产模式下注册 /sw.js 并关闭 HTTP 缓存，返回 true', async () => {
    const register = vi.fn().mockResolvedValue({} as ServiceWorkerRegistration);

    const ok = await registerServiceWorker({
      isProd: true,
      sw: { register },
    });

    expect(ok).toBe(true);
    expect(register).toHaveBeenCalledTimes(1);
    expect(register).toHaveBeenCalledWith('/sw.js', { updateViaCache: 'none' });
  });

  it('注册抛错时静默吞掉并返回 false', async () => {
    const register = vi.fn().mockRejectedValue(new Error('SW registration failed'));

    const ok = await registerServiceWorker({
      isProd: true,
      sw: { register },
    });

    expect(ok).toBe(false);
    expect(register).toHaveBeenCalledWith('/sw.js', { updateViaCache: 'none' });
  });
});

describe('subscribeServiceWorkerUpdates', () => {
  it('没有 controller 时不监听，返回的 cleanup 可安全调用', () => {
    const onUpdate = vi.fn();
    const fake = createFakeContainer(false);

    const cleanup = subscribeServiceWorkerUpdates(onUpdate, fake.container);

    expect(fake.addEventListener).not.toHaveBeenCalled();
    expect(() => cleanup()).not.toThrow();
    expect(onUpdate).not.toHaveBeenCalled();
  });

  it('有 controller 时监听 controllerchange，触发回调，cleanup 后不再触发', () => {
    const onUpdate = vi.fn();
    const fake = createFakeContainer(true);

    const cleanup = subscribeServiceWorkerUpdates(onUpdate, fake.container);

    expect(fake.addEventListener).toHaveBeenCalledWith(
      'controllerchange',
      expect.any(Function),
    );

    fake.emitControllerChange();
    expect(onUpdate).toHaveBeenCalledTimes(1);

    cleanup();
    expect(fake.removeEventListener).toHaveBeenCalledWith(
      'controllerchange',
      expect.any(Function),
    );

    fake.emitControllerChange();
    expect(onUpdate).toHaveBeenCalledTimes(1);
  });

  it('无 sw 时 no-op，不抛错也不调用回调', () => {
    const onUpdate = vi.fn();

    const cleanupNull = subscribeServiceWorkerUpdates(onUpdate, null);
    expect(() => cleanupNull()).not.toThrow();

    // 默认取 navigator.serviceWorker；jsdom 下该属性不存在
    const cleanupDefault = subscribeServiceWorkerUpdates(onUpdate);
    expect(() => cleanupDefault()).not.toThrow();

    expect(onUpdate).not.toHaveBeenCalled();
  });
});
