import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  SERVER_URL_KEY,
  apiUrl,
  getDefaultServerUrl,
  getServerUrl,
  getStoredServerUrl,
  normalizeServerUrl,
  publicBaseUrl,
  setServerUrl,
} from './server-url';

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  localStorage.clear();
  vi.unstubAllEnvs();
});

describe('normalizeServerUrl', () => {
  it('空字符串与纯空白表示同源默认', () => {
    expect(normalizeServerUrl('')).toBe('');
    expect(normalizeServerUrl('   ')).toBe('');
  });

  it('去掉末尾斜杠并保留路径前缀', () => {
    expect(normalizeServerUrl('https://example.com/')).toBe('https://example.com');
    expect(normalizeServerUrl('https://example.com/bff/')).toBe('https://example.com/bff');
    expect(normalizeServerUrl('http://10.0.2.2:5173/')).toBe('http://10.0.2.2:5173');
    expect(normalizeServerUrl('http://10.0.2.2:5173')).toBe('http://10.0.2.2:5173');
  });

  it('拒绝非法协议、凭据、查询串、hash 与无法解析的输入', () => {
    expect(normalizeServerUrl('ftp://example.com')).toBeNull();
    expect(normalizeServerUrl('javascript:alert(1)')).toBeNull();
    expect(normalizeServerUrl('https://user:pass@example.com')).toBeNull();
    expect(normalizeServerUrl('https://example.com?x=1')).toBeNull();
    expect(normalizeServerUrl('https://example.com/#s')).toBeNull();
    expect(normalizeServerUrl('not a url')).toBeNull();
  });
});

describe('getDefaultServerUrl', () => {
  it('读取并归一化 VITE_API_BASE_URL', () => {
    vi.stubEnv('VITE_API_BASE_URL', 'https://zhidao.example.com/bff/');
    expect(getDefaultServerUrl()).toBe('https://zhidao.example.com/bff');
  });

  it('构建期值为非法地址时回退为空字符串', () => {
    vi.stubEnv('VITE_API_BASE_URL', 'ftp://example.com');
    expect(getDefaultServerUrl()).toBe('');
  });
});

describe('setServerUrl / getServerUrl', () => {
  it('保存归一化后的地址并优先于构建默认值', () => {
    vi.stubEnv('VITE_API_BASE_URL', 'https://default.example.com');
    expect(getServerUrl()).toBe('https://default.example.com');

    expect(setServerUrl('http://10.0.2.2:5173/')).toBe(true);
    expect(localStorage.getItem(SERVER_URL_KEY)).toBe('http://10.0.2.2:5173');
    expect(getStoredServerUrl()).toBe('http://10.0.2.2:5173');
    expect(getServerUrl()).toBe('http://10.0.2.2:5173');
  });

  it('清除配置删除存储并回退到构建默认值', () => {
    vi.stubEnv('VITE_API_BASE_URL', 'https://default.example.com');
    expect(setServerUrl('https://zhidao.example.com')).toBe(true);
    expect(setServerUrl('')).toBe(true);
    expect(localStorage.getItem(SERVER_URL_KEY)).toBeNull();
    expect(getServerUrl()).toBe('https://default.example.com');
  });

  it('非法地址返回 false 且不写入存储', () => {
    expect(setServerUrl('ftp://example.com')).toBe(false);
    expect(localStorage.getItem(SERVER_URL_KEY)).toBeNull();
    expect(getStoredServerUrl()).toBe('');
  });

  it('损坏的存储值被忽略', () => {
    localStorage.setItem(SERVER_URL_KEY, 'not-a-url');
    expect(getStoredServerUrl()).toBe('');
  });
});

describe('apiUrl', () => {
  it('未配置基址时返回根相对路径', () => {
    expect(apiUrl('/api/health')).toBe('/api/health');
    expect(apiUrl('api/health')).toBe('/api/health');
  });

  it('配置基址后拼出绝对地址', () => {
    setServerUrl('http://10.0.2.2:5173/');
    expect(apiUrl('/api/health')).toBe('http://10.0.2.2:5173/api/health');
    expect(apiUrl('api/health')).toBe('http://10.0.2.2:5173/api/health');
  });

  it('带路径前缀的基址保留前缀', () => {
    setServerUrl('https://zhidao.example.com/bff/');
    expect(apiUrl('/api/health')).toBe('https://zhidao.example.com/bff/api/health');
  });
});

describe('publicBaseUrl', () => {
  it('未配置时回退当前站点 origin', () => {
    expect(publicBaseUrl()).toBe(window.location.origin);
  });

  it('配置后返回 BFF 根地址', () => {
    setServerUrl('https://zhidao.example.com/');
    expect(publicBaseUrl()).toBe('https://zhidao.example.com');
  });
});
