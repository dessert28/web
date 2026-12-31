/**
 * 多轮对话端到端测试脚本（对真实运行中的 Spring Boot 后端发请求）
 *
 * 用法：node --import tsx scripts/e2e-multiturn.ts
 *       （默认 http://localhost:8080，可用 ZHIDAO_BACKEND_URL 覆盖）
 *
 * 覆盖的场景按"极端程度"递增：
 *   A. 正常三轮（用户原本的报告路径）
 *   B. 用户直接一句话给全信息（不该追问）
 *   C. 同一槽位用户改口
 *   D. 追问超过 3 轮必须停止追问
 *   E. 中途插入无关闲聊后回到症状
 *   F. 空会话状态下直接给完整描述
 *   G. 每轮都重复同一句话（模拟用户急/不耐烦）
 *
 * 判定标准写在每个 check 里，失败会打印实际值，不做"看起来对"的判断。
 */

import { z } from 'zod';

const BACKEND = process.env.ZHIDAO_BACKEND_URL ?? 'http://localhost:8080';
const BASE = `${BACKEND}/api/chat`;

const RetrySchema = z.object({ retryAfterSec: z.number().optional() }).passthrough();
const SseEventSchema = z.object({ type: z.string() }).passthrough();
const PlanSchema = z.object({ type: z.literal('plan'), decision: z.string(), reason: z.string() });
const ClarifySchema = z.object({
  type: z.literal('clarify'),
  question: z.string(),
  missing: z.array(z.string()).optional(),
});
const DepartmentSchema = z.object({ name: z.string(), confidence: z.number(), reason: z.string() });
const DepartmentCardSchema = z.object({
  type: z.literal('department_card'),
  departments: z.array(DepartmentSchema),
});
const TokenSchema = z.object({ type: z.literal('token'), text: z.string() });
const DoneSchema = z.object({
  type: z.literal('done'),
  session: z.object({ round: z.number(), slots: z.record(z.string()) }),
});

/** 默认限流是每 IP 每分钟 20 次；E2E 场景会超过它，遇到 429 按 Retry-After 等一轮再继续。 */
async function readRetryAfter(res: Response): Promise<number> {
  const body: unknown = await res.json().catch(() => null);
  const parsed = RetrySchema.safeParse(body);
  return parsed.success ? (parsed.data.retryAfterSec ?? 60) : 60;
}

async function postChat(body: Record<string, unknown>): Promise<Response> {
  for (let attempt = 0; attempt < 3; attempt++) {
    const res = await fetch(BASE, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (res.status !== 429) return res;
    const waitMs = Math.min(Math.max((await readRetryAfter(res)) + 1, 1), 120) * 1000;
    console.warn(`  … 触发对话限流，等待 ${Math.ceil(waitMs / 1000)}s 后重试`);
    const { promise, resolve } = Promise.withResolvers<void>();
    setTimeout(resolve, waitMs);
    await promise;
  }
  throw new Error('对话接口连续触发限流（429），请调大 ZHIDAO_CHAT_RATE_PER_MIN 或稍后重试');
}

interface TurnResult {
  events: Array<{ type: string; [k: string]: unknown }>;
  plan?: { decision: string; reason: string };
  clarify?: { question: string; missing: string[] };
  departments?: Array<{ name: string; confidence: number; reason: string }>;
  session?: { slots: Record<string, string | undefined>; round: number };
  tokens: string[];
}

async function turn(text: string, session?: TurnResult['session']): Promise<TurnResult> {
  const res = await postChat({
    text,
    knownSlots: session?.slots ?? {},
    round: session?.round ?? 0,
  });
  const raw = await res.text();
  const out: TurnResult = { events: [], tokens: [] };

  for (const block of raw.split('\n\n')) {
    const dataLine = block.split('\n').find((l) => l.startsWith('data:'));
    if (!dataLine) continue;
    let rawEvent: unknown;
    try {
      rawEvent = JSON.parse(dataLine.slice(5).trim());
    } catch {
      continue;
    }
    const parsed = SseEventSchema.safeParse(rawEvent);
    if (!parsed.success) continue;
    const e = parsed.data;
    out.events.push(e);
    const plan = PlanSchema.safeParse(e);
    if (plan.success) out.plan = { decision: plan.data.decision, reason: plan.data.reason };
    const clarify = ClarifySchema.safeParse(e);
    if (clarify.success) out.clarify = { question: clarify.data.question, missing: clarify.data.missing ?? [] };
    const departmentCard = DepartmentCardSchema.safeParse(e);
    if (departmentCard.success) out.departments = departmentCard.data.departments;
    const token = TokenSchema.safeParse(e);
    if (token.success) out.tokens.push(token.data.text);
    const done = DoneSchema.safeParse(e);
    if (done.success) {
      out.session = {
        slots: done.data.session.slots,
        round: done.data.session.round,
      };
    }
  }
  return out;
}

let pass = 0;
let fail = 0;
const failures: string[] = [];

function check(name: string, cond: boolean, detail = '') {
  if (cond) {
    pass++;
    console.log(`  ✔ ${name}`);
  } else {
    fail++;
    failures.push(`${name} ${detail}`);
    console.log(`  ✘ ${name}${detail ? ' — ' + detail : ''}`);
  }
}

async function scenarioA() {
  console.log('\nA. 正常三轮（用户原始报告路径）');
  const t1 = await turn('我头疼，建议吃点布洛芬吗');
  check('第 1 轮追问', Boolean(t1.clarify), JSON.stringify(t1.clarify));
  check('第 1 轮回传 session', Boolean(t1.session), JSON.stringify(t1.session));
  const q1 = t1.clarify?.question ?? '';

  const t2 = await turn('好几天了', t1.session);
  const q2 = t2.clarify?.question ?? '';
  check('第 2 轮不再问时长', !q2.includes('多久'), `实际问题：${q2}`);
  check('第 2 轮不重复第 1 轮问题', q2 !== q1, `两轮问题相同：${q1}`);
  check('第 2 轮槽位含时长', Boolean(t2.session?.slots?.时长), JSON.stringify(t2.session?.slots));
  check('第 2 轮给出科室或继续问其他槽位', Boolean(t2.departments || t2.clarify));

  if (t2.clarify) {
    const t3 = await turn('胸', t2.session);
    check('第 3 轮槽位含部位', Boolean(t3.session?.slots?.部位), JSON.stringify(t3.session?.slots));
    check(
      '第 3 轮不重复第 2 轮问题',
      (t3.clarify?.question ?? '') !== (t2.clarify?.question ?? ''),
      `第2轮=${t2.clarify?.question} / 第3轮=${t3.clarify?.question}`,
    );
  }
}

async function scenarioB() {
  console.log('\nB. 一句话给全信息 —— 不该追问');
  const t = await turn('后脑勺胀痛三天了，低头时更明显');
  check('不追问', !t.clarify, JSON.stringify(t.clarify));
  check('直接给科室', Boolean(t.departments && t.departments.length > 0));
  check('给出的科室 ≤3 个', (t.departments?.length ?? 0) <= 3, String(t.departments?.length));
}

async function scenarioC() {
  console.log('\nC. 用户改口（同槽位新值覆盖）');
  const t1 = await turn('肚子疼');
  const t2 = await turn('其实是上腹部', t1.session);
  const pos = t2.session?.slots?.部位 ?? '';
  check('部位更新为最新说法', /上腹/.test(pos), `实际：${pos}`);
}

async function scenarioD() {
  console.log('\nD. 追问熔断：超过 3 轮必须停止追问');

  /*
   * 必须先触发一次追问，再开始喂无信息回复。
   *
   * 第一版直接从 `s = undefined` 开始喂「嗯」，结果第一句就被判成 done
   * （全新会话、没有任何上下文时，「嗯」确实不该进分诊）——
   * 于是循环第一轮就退出了，后面关于熔断的断言全部落空。
   * 这不是产品缺陷，是测试没构造出"正在追问中"这个前提。
   */
  const opener = await turn('不舒服');
  let s: TurnResult['session'] = opener.session;
  let rounds = opener.clarify ? 1 : 0;
  let last: TurnResult = opener;

  for (const reply of ['嗯', '说不好', '不知道', '反正不舒服', '还是说不好', '不清楚']) {
    last = await turn(reply, s);
    // 打印每一轮实际用了什么 round，避免"测试自身算错"被当成产品缺陷
    console.log(
      `     轮次「${reply}」: 传入 round=${s?.round ?? 0} → 返回 round=${last.session?.round} | 追问=${Boolean(last.clarify)} | 科室=${last.departments?.length ?? 0}`,
    );
    s = last.session;
    if (last.clarify) rounds++;
    if (!last.clarify) break;
  }

  check('追问轮次不超过 3', rounds <= 3, `实际追问 ${rounds} 轮`);
  check(
    '达到上限后给出科室而不是继续追问',
    Boolean(!last.clarify && last.departments && last.departments.length > 0),
    JSON.stringify({ clarify: Boolean(last.clarify), dept: last.departments?.length }),
  );
  check(
    '信息不全时给出明确的说明（caveat）',
    Boolean(last.events.some((e) => e.type === 'caveat')),
    '未找到 caveat 事件',
  );
}

async function scenarioE() {
  console.log('\nE. 中途插入无关闲聊后回到症状');
  const t1 = await turn('头晕');
  const t2 = await turn('今天天气不错', t1.session);
  const t3 = await turn('三天了', t2.session);
  check('闲聊后仍记得部位', Boolean(t3.session?.slots?.部位), JSON.stringify(t3.session?.slots));
  check('最终能给出科室或剩余追问', Boolean(t3.departments || t3.clarify));
}

async function scenarioF() {
  console.log('\nF. 零状态直接给完整描述');
  const t = await turn('咳嗽两周了，有黄痰', undefined);
  check('不崩且有输出', t.events.length > 0);
  /*
   * 这里允许重试一次：模型输出有随机性，同一句话偶尔会追问一句。
   * 但**连续两次都不给科室才算失败** —— 那说明是系统性问题，
   * 不是单次波动。这个区分很重要：把偶发当缺陷会让测试变噪声，
   * 把系统性当偶发会让缺陷漏网。
   */
  let dept = t.departments;
  if (!dept && t.clarify) {
    const retry = await turn('咳嗽两周了，有黄痰，没有发热', t.session);
    dept = retry.departments;
    if (!dept) {
      // 第二次仍追问，把实际问的内容打出来便于定位
      console.log(`     （重试后仍追问：${retry.clarify?.question?.replace(/\n/g, ' / ')}）`);
    }
  }
  check('给出科室（允许 1 次重试）', Boolean(dept && dept.length > 0), JSON.stringify(dept));
}

async function scenarioG() {
  console.log('\nG. 连续重复同一句（模拟用户不耐烦）');
  const t1 = await turn('头疼');
  const t2 = await turn('头疼', t1.session);
  const t3 = await turn('头疼', t2.session);
  const t4 = await turn('头疼', t3.session);
  const turns = [t1, t2, t3, t4];
  check('重复输入不导致崩溃', turns.every((t) => t.events.length > 0));
  check(
    '重复追问有上限并最终给出科室',
    turns.some((t) => (t.departments?.length ?? 0) > 0),
    `各轮 dept=${turns.map((t) => t.departments?.length ?? 0).join('/')}`,
  );
  check(
    '追问轮次不会无限增长（round <= 2）',
    turns.every((t) => (t.session?.round ?? 0) <= 2),
    `各轮 round=${turns.map((t) => t.session?.round ?? 0).join('/')}`,
  );
}

async function main() {
  console.log('多轮对话端到端测试');
  console.log('='.repeat(60));

  await scenarioA();
  await scenarioB();
  await scenarioC();
  await scenarioD();
  await scenarioE();
  await scenarioF();
  await scenarioG();

  console.log('\n' + '='.repeat(60));
  console.log(`通过 ${pass} / 失败 ${fail}`);
  if (fail > 0) {
    console.log('\n失败项：');
    failures.forEach((f) => console.log('  · ' + f));
    process.exitCode = 1;
  }
}

main().catch((e) => {
  console.error('测试脚本异常：', e);
  process.exitCode = 1;
});
