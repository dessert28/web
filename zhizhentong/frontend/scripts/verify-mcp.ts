/* 手工 MCP stdio 握手验证脚本：启动 Java McpStdioMain 或由 MCP_CMD/MCP_ARGS 指定命令。 */
import { spawn } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { createInterface } from 'node:readline';

interface Rpc {
  jsonrpc: string;
  id: number | null;
  result?: unknown;
  error?: { code: number; message: string };
}

function assert(cond: unknown, msg: string): asserts cond {
  if (!cond) throw new Error(msg);
}

async function main() {
  const backend = resolve(import.meta.dirname, '../../backend');
  const java = process.env.JAVA_BIN || 'java';
  const cpFile = resolve(backend, 'target/cp.txt');
  const cpParts = [resolve(backend, 'target/classes')];
  if (existsSync(cpFile)) {
    const deps = readFileSync(cpFile, 'utf8').trim().replace(/^target\/classes;/, '');
    if (deps) cpParts.push(deps);
  } else {
    const deps = resolve(backend, 'target/dependency');
    if (existsSync(deps)) cpParts.push(resolve(deps, '*'));
  }
  const cmd = process.env.MCP_CMD || java;
  const args = process.env.MCP_ARGS
    ? process.env.MCP_ARGS.split(/\s+/)
    : ['-cp', cpParts.join(process.platform === 'win32' ? ';' : ':'),
       'com.zhidao.mcp.McpStdioMain'];

  const child = spawn(cmd, args, { cwd: backend, stdio: ['pipe', 'pipe', 'pipe'] });
  const pending = new Map<number, (r: Rpc) => void>();
  const rl = createInterface({ input: child.stdout });
  rl.on('line', (line) => {
    try {
      const msg = JSON.parse(line) as Rpc;
      if (typeof msg.id === 'number') pending.get(msg.id)?.(msg);
    } catch { /* ignore logs if any */ }
  });

  const req = (id: number, method: string, params?: Record<string, unknown>) =>
    new Promise<Rpc>((resolveReq, reject) => {
      const timer = setTimeout(() => reject(new Error(`${method} timeout`)), 15000);
      pending.set(id, (r) => { clearTimeout(timer); resolveReq(r); });
      child.stdin.write(`${JSON.stringify({ jsonrpc: '2.0', id, method, ...(params ? { params } : {}) })}\n`);
    });

  try {
    const init = await req(1, 'initialize', { protocolVersion: '2024-11-05', capabilities: {}, clientInfo: { name: 'verify-mcp', version: '0.1.0' } });
    assert(!init.error, JSON.stringify(init.error));
    const ir = init.result as { protocolVersion?: string };
    assert(ir.protocolVersion === '2024-11-05', `协议版本不符: ${ir.protocolVersion}`);
    child.stdin.write(`${JSON.stringify({ jsonrpc: '2.0', method: 'notifications/initialized' })}\n`);
    const list = await req(2, 'tools/list');
    const tools = (list.result as { tools?: Array<{ name: string }> })?.tools ?? [];
    assert(tools.length === 4, `期望 4 个工具，实际 ${tools.length}`);
    const call = await req(3, 'tools/call', { name: 'list_slots', arguments: { hospitalCode: 'Z2-JFL', department: '心血管内科', date: new Date().toISOString().slice(0, 10) } });
    assert(!call.error, JSON.stringify(call.error));
    console.log('MCP OK', tools.map((t) => t.name).join(','), JSON.stringify(call.result).slice(0, 120));
  } finally {
    child.stdin.end();
    child.kill();
  }
}

main().catch((e) => { console.error(e); process.exit(1); });
