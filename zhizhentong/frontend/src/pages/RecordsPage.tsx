/* ------------------------------------------------------------------
 * 我的病历 —— 跨院时间轴（真实数据）
 *
 * 这一页从"说明性页面"改成了**真读后端**：就诊记录按院区分组、
 * 提醒任务可标记完成。这是 HANDOFF §二·五 里排第一的补齐项 ——
 * 不接后端，「跨院」这个核心卖点在演示里根本看不见。
 *
 * 三个刻意的设计：
 *
 * 1. **后端不可用时降级，不白屏**。
 *    病历读不到仍然展示隐私说明，并明确提示"后端未启动"。
 *    整个页面不该被一个附属接口拖垮。
 *
 * 2. **院区用颜色区分**。
 *    「跨院」的关键是"这两个东西来自不同医院"，颜色是最快的传达方式。
 *
 * 3. **每条提醒都显示 reason**。
 *    这是提醒引擎的核心主张：不是闹钟，是"系统理解了你的记录后想到的"。
 *    藏着不显示等于白做。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ensureLogin,
  getBookings,
  getProfile,
  getRecords,
  getReminders,
  markReminder,
  hospitalName,
  loadHospitalCatalog,
  shortDate,
  type BackendFailure,
  type BookingOrder,
  type HospitalCatalogEntry,
  type MedicalRecord,
  type PatientProfile,
  type ReminderTask,
} from '../lib/api';
import { SubPageHeader } from '../components/ui/SubPageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Clamp, Fold } from '../components/ui/Fold';
import { ChevronRightIcon, PlusIcon } from '../components/ui/icons';
import { QueueEstimateCard } from '../components/QueueEstimateCard';
import { CancelBookingButton } from '../components/CancelBookingButton';
import { ReportSection } from '../components/ReportSection';
import { PrivacySection } from '../components/PrivacySection';
import { detectDuplicateExams } from '../lib/exam/duplicate';
import { detectUploadMetaConflict, type ExtractionDraft } from '../lib/exam/extract';
import { confirmUpload, prepareUpload } from '../lib/db/upload';
import { ExtractionReview } from '../components/ExtractionReview';
import { IMAGE_PRIVACY_NOTICE } from '../lib/db/ocr';

/** 院区配色。同一个 code 永远同一个颜色，跨页面一致 */
const HOSPITAL_TONE: Record<string, string> = {
  'Z2-JFL': 'bg-brand-50 text-brand-700 border-brand-200',
};

const TONE_FALLBACK = 'bg-gray-50 text-gray-600 border-gray-200';

interface DataState {
  loading: boolean;
  failure: BackendFailure | null;
  records: MedicalRecord[];
  reminders: ReminderTask[];
  profile: PatientProfile | null;
}

const EMPTY: DataState = {
  loading: true,
  failure: null,
  records: [],
  reminders: [],
  profile: null,
};

export default function RecordsPage() {
  const [state, setState] = useState<DataState>(EMPTY);
  /*
   * 上传表单默认收起。
   *
   * 这一页的核心是「这些记录说了什么」，不是「往里面塞东西」。
   * 一个常驻的两列表单（类型 / 日期 / 院区 / 科室 / 文件 / 两段隐私说明）
   * 会占掉手机一整屏，把时间轴推到第二屏 —— 第一次进来的人会以为
   * 这页只是个上传入口。
   *
   * 一份记录都没有时自动展开：那时的确没有别的事可做。
   */
  const [uploadOpen, setUploadOpen] = useState(false);

  const load = useCallback(async () => {
    setState((s) => ({ ...s, loading: true, failure: null }));

    const auth = await ensureLogin();
    if (!auth.ok) {
      setState({ ...EMPTY, loading: false, failure: auth.failure });
      return;
    }

    // 并行拉三份；任何一份失败都优先显示失败原因（后端挂了时三份都会失败）
    const [rec, rem, prof] = await Promise.all([
      getRecords(),
      getReminders(),
      getProfile(),
      // 目录只用来把 Z2-JFL 翻译成院区名，失败不影响这一页的其它内容
      loadHospitalCatalog(),
    ]);

    const failure = !rec.ok ? rec.failure : !rem.ok ? rem.failure : !prof.ok ? prof.failure : null;
    if (failure) {
      setState({ ...EMPTY, loading: false, failure });
      return;
    }

    setState({
      loading: false,
      failure: null,
      records: rec.ok ? rec.data.records : [],
      reminders: rem.ok ? rem.data : [],
      profile: prof.ok ? prof.data : null,
    });
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const onMark = async (id: number, action: 'done' | 'skip') => {
    // 乐观更新：先本地移除，失败再恢复。等 3 秒才消失的按钮用户会连点
    const prev = state.reminders;
    setState((s) => ({ ...s, reminders: s.reminders.filter((r) => r.id !== id) }));
    const r = await markReminder(id, action);
    if (!r.ok) setState((s) => ({ ...s, reminders: prev }));
  };

  /*
   * 顺序按"现在最想知道什么"排：
   *   概览 → 上传 → 该做什么 → 这些记录说了什么 → 校验 → 预约 → 隐私
   * 时间轴从页面最底部提到中间：它是这一页最值钱的部分，
   * 排在六块内容之后等于要求患者先滚过六屏才看见。
   */
  return (
    <div className="space-y-6">
      <SubPageHeader
        title="我的病历"
        subtitle="把散在各家医院的记录放在一起，换医院时不用再凭记忆复述。"
      />

      {state.loading ? <Skeleton /> : null}

      {!state.loading && state.failure ? (
        <BackendNotice failure={state.failure} onRetry={load} />
      ) : null}

      {!state.loading && !state.failure ? (
        <>
          <OverviewCard
            records={state.records}
            reminderCount={state.reminders.length}
          />

          {state.profile ? <ProfileStrip profile={state.profile} /> : null}

          {/*
            页内跳转。
            这一页折完之后还有五块，手机上仍要划三四屏。老人不擅长
            "滚到底再往回找"，找不到就等于没有 —— 所以把块名摆在前面。
            只列记录多时才有意义的三块，其余块本来就在第一屏附近。
          */}
          {state.records.length >= 4 ? (
            <nav aria-label="页内跳转" className="-mt-2 flex flex-wrap gap-1.5">
              {[
                { id: 'timeline', label: '就诊记录' },
                { id: 'reports', label: '报告解读' },
                { id: 'appointments', label: '我的预约' },
              ].map((a) => (
                <a
                  key={a.id}
                  href={`#${a.id}`}
                  className="rounded-full border border-gray-200 bg-surface px-2.5 py-1 text-xs text-gray-600 transition-colors hover:border-brand-300 hover:text-brand-700"
                >
                  {a.label}
                </a>
              ))}
            </nav>
          ) : null}

          <UploadSection
            open={uploadOpen || state.records.length === 0}
            onToggle={() => setUploadOpen((v) => !v)}
            collapsible={state.records.length > 0}
            onUploaded={load}
          />

          <RemindersSection items={state.reminders} onMark={onMark} />

          <div id="timeline" className="scroll-mt-32">
            <TimelineSection records={state.records} />
          </div>

          <DuplicateExamSection records={state.records} />
          {/* 影像 / 心电 / 内镜：结论型报告单独一块，与化验数值分开看 */}
          <div id="reports" className="scroll-mt-32">
            <ReportSection records={state.records} />
          </div>

          <div id="appointments" className="scroll-mt-32">
            <AppointmentsSection />
          </div>
          {/* 谁看过我的数据 —— 「就诊即授权」能成立的前提 */}
          <PrivacySection />
        </>
      ) : null}

      {/* 隐私说明常驻：即使后端挂了，这条也是我们最想让用户看到的 */}
      <PrivacyNote />
    </div>
  );
}

/**
 * 概览：三件事 —— 有多少、在哪几家、还有几件没办。
 *
 * <p>不做成三张 Stat 卡：这一页已经有七八个卡片区块了，
 * 顶上也来三张会让第一屏完全被"容器"占满。一行字加一条细线足够。
 */
function OverviewCard({
  records,
  reminderCount,
}: {
  records: MedicalRecord[];
  reminderCount: number;
}) {
  const hospitals = new Set(records.map((r) => r.hospitalCode)).size;
  const last = [...records].sort((a, b) => b.visitDate.localeCompare(a.visitDate))[0];

  if (records.length === 0) return null;

  return (
    <div className="rounded-2xl border border-gray-200/80 bg-surface px-4 py-3 shadow-card">
      <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1 text-sm text-gray-700">
        <span className="text-lg font-semibold tabular-nums text-gray-900">{records.length}</span>
        份记录
        <span aria-hidden="true" className="text-gray-300">
          ·
        </span>
        <span className="text-lg font-semibold tabular-nums text-gray-900">{hospitals}</span>
        家医院
        {reminderCount > 0 ? (
          <>
            <span aria-hidden="true" className="text-gray-300">
              ·
            </span>
            <span className="text-lg font-semibold tabular-nums text-alert">{reminderCount}</span>
            条待办
          </>
        ) : null}
      </div>
      {last ? (
        <p className="mt-1 text-xs leading-relaxed text-gray-500">
          最近一次：{hospitalName(last.hospitalCode)} · {last.department ?? '未记录科室'} ·{' '}
          {shortDate(last.visitDate)}
        </p>
      ) : null}
    </div>
  );
}

/* ============================ 子组件 ============================ */

function Skeleton() {
  return (
    <div className="space-y-3">
      {[0, 1, 2].map((i) => (
        <div key={i} className="h-20 animate-pulse rounded-xl bg-gray-100" />
      ))}
    </div>
  );
}

/**
 * 上传病历。
 *
 * <p>这是整个项目最核心的隐私契约的**执行现场**：
 * 原文存 IndexedDB → 本地脱敏 → 只发脱敏结果。
 * 顺序写在 `lib/db/upload.ts` 里，这里只负责收集参数与展示状态。
 *
 * <p>点「上传」只做第一阶段（读取 + 脱敏 + 抽草稿），
 * 草稿在下方展开给患者核对；点「确认保存」才真正落库并提交。
 * 抽取结果会驱动到院路线，不能让患者没看过就生效。
 *
 * <p>为什么把"原文留本地"写在按钮旁边而不是藏在说明里：
 * 用户在上传的那一刻最关心"这个文件会被传到哪"，
 * 那一刻给出的答案才有人读。
 */
function UploadSection({
  open,
  onToggle,
  collapsible,
  onUploaded,
}: {
  open: boolean;
  onToggle: () => void;
  /** 有记录时才允许收起：一份都没有时这是唯一能做的事 */
  collapsible: boolean;
  onUploaded: () => void;
}) {
  const [file, setFile] = useState<File | null>(null);
  /**
   * 待确认的抽取草稿。
   *
   * <p>它存在只说明"第一阶段完成了"：此时既没写 IndexedDB，也没调后端。
   * 取消直接置空即可，不需要回滚任何持久化数据 —— 这正是两阶段的目的。
   */
  const [draft, setDraft] = useState<ExtractionDraft | null>(null);
  const [visitDate, setVisitDate] = useState(() => new Date().toLocaleDateString('sv-SE'));

  /**
   * 上传的是既往病历，还是医生刚开的检查单。
   *
   * <p>两者走同一条隐私链路（存本地 → 脱敏 → 只发脱敏文本），
   * 区别只在**用途**：病历进时间轴，检查单要去驱动到院指引。
   * 默认 `record` —— 绝大多数上传是病历，不该让用户每次都选。
   */
  const [kind, setKind] = useState<'record' | 'examOrder'>('record');
  /**
   * 院区选项来自后端目录，不在这里硬编码。
   *
   * <p>原来这里写死两个 option（MOCK-A / MOCK-B），而排程推荐的是浙二 ——
   * 于是"AI 说挂浙二、上传病历时却选不到浙二"，跨院时间轴的两条路对不上。
   * 现在两端看的是同一份院方目录。
   */
  const [hospitals, setHospitals] = useState<HospitalCatalogEntry[]>([]);
  const [hospitalCode, setHospitalCode] = useState('');
  const [department, setDepartment] = useState('');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ tone: 'ok' | 'warn' | 'err'; text: string } | null>(null);
  const metaConflict = useMemo(
    () => (draft ? detectUploadMetaConflict(draft, { hospitalCode, department }, hospitals) : null),
    [draft, hospitalCode, department, hospitals],
  );

  useEffect(() => {
    let cancelled = false;
    void loadHospitalCatalog().then((r) => {
      if (cancelled || !r.ok) return;
      setHospitals(r.data);
      // 只在还没选过时给默认值：不能覆盖用户已经选好的院区
      setHospitalCode((prev) => prev || (r.data[0]?.code ?? ''));
    });
    return () => {
      cancelled = true;
    };
  }, []);

  /**
   * 第一阶段：读取 + 脱敏 + 抽草稿。
   *
   * <p>这一步不落库、不提交。患者没点「确认保存」之前，
   * 检查项目就不该影响到院路线 —— 那等于替他做了决定。
   */
  const startReview = async () => {
    if (!file || draft) return;
    setBusy(true);
    setMsg(null);

    const r = await prepareUpload({
      file,
      visitDate,
      hospitalCode,
      department: department.trim(),
      kind,
    });

    setBusy(false);
    if (r.ok) {
      setDraft(r.draft);
    } else {
      setMsg({ tone: 'err', text: r.message });
    }
  };

  /** 第二阶段：按患者校对后的草稿真正落库并提交 */
  const save = async (edited: ExtractionDraft) => {
    if (!file) return;
    setBusy(true);
    setMsg(null);

    const r = await confirmUpload(
      {
        file,
        visitDate,
        hospitalCode,
        department: department.trim(),
        kind,
      },
      edited,
    );

    setBusy(false);
    if (r.ok) {
      // 成功文案沿用原来的逻辑：患者最关心"原文去哪了、提交了多少"
      setMsg({
        tone: 'ok',
        text:
          kind === 'examOrder'
            ? '检查单已保存。到院页的指引已按这上面开的项目重算。'
            : `已保存。原文留在本机，提交给服务器的是脱敏后的 ${r.redactedLength} 字（遮蔽 ${r.maskedCount} 处）。`,
      });
      setFile(null);
      setDraft(null);
      onUploaded();
    } else {
      setMsg({ tone: r.stage === 'backend' ? 'warn' : 'err', text: r.message });
    }
  };

  /**
   * 取消：只丢草稿。
   *
   * <p>保留已选的文件，患者可以改完日期/类型再重新解析 ——
   * 清掉文件会逼他重新找一遍，而取消往往只是想改个参数。
   */
  const cancelReview = () => {
    setDraft(null);
    setMsg(null);
  };

  if (!open) {
    return (
      <section>
        <button
          type="button"
          onClick={onToggle}
          className="flex w-full items-center gap-3 rounded-2xl border border-dashed border-gray-300 bg-surface/70 px-3.5 py-3 text-left transition-colors hover:border-brand-300"
        >
          <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-brand-50 text-brand-700">
            <PlusIcon size={16} />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-sm font-medium text-gray-900">上传病历或检查单</span>
            <span className="mt-0.5 block text-2xs leading-relaxed text-gray-500">
              原文留在本机，只把脱敏后的文本发出去
            </span>
          </span>
          <span aria-hidden="true" className="shrink-0 text-gray-300">
            <ChevronRightIcon size={15} />
          </span>
        </button>
      </section>
    );
  }

  return (
    <section>
      <SectionTitle
        action={
          collapsible ? (
            <button
              type="button"
              onClick={onToggle}
              className="rounded px-1.5 py-0.5 text-xs text-gray-500 hover:bg-gray-100 hover:text-gray-800"
            >
              收起
            </button>
          ) : undefined
        }
      >
        上传病历或检查单
      </SectionTitle>

      <div className="rounded-2xl border border-gray-200 bg-surface p-4">
        {/*
          类型选择放最上面。
          它是这份材料"要不要驱动到院指引"的分叉点，
          放下面会被忽略 —— 而选错的表现是"上传了但指引没变"，
          用户根本不知道问题出在哪。
        */}
        <div className="mb-3">
          <div className="text-xs text-gray-500">这是什么</div>
          <div className="mt-1 flex gap-2">
            {(
              [
                { v: 'record', label: '既往病历', hint: '化验单、出院小结等' },
                { v: 'examOrder', label: '医生开的检查单', hint: '会上传到院指引' },
              ] as const
            ).map((o) => (
              <button
                key={o.v}
                type="button"
                onClick={() => {
                  if (o.v === kind) return;
                  setKind(o.v);
                  /*
                   * 草稿是按旧类型抽的。类型一变就必须重新解析：
                   * 否则检查单的项目会被带进一份病历，或者病历
                   * 被当成检查单去重算到院路线。
                   */
                  setDraft(null);
                  setMsg(null);
                }}
                aria-pressed={kind === o.v}
                className={
                  'flex-1 rounded-lg border px-3 py-2 text-left transition-colors ' +
                  (kind === o.v
                    ? 'border-brand-400 bg-brand-50/60'
                    : 'border-gray-200 bg-surface hover:border-gray-300')
                }
              >
                <div className="text-sm font-medium text-gray-900">{o.label}</div>
                <div className="mt-0.5 text-2xs text-gray-500">{o.hint}</div>
              </button>
            ))}
          </div>
          {kind === 'examOrder' ? (
            <p className="mt-1.5 rounded bg-brand-50 px-2 py-1 text-2xs leading-relaxed text-brand-800">
              上传后，到院页的「现在去哪」会按检查单上的项目重算 ——
              要拍片还是直接抽血、要不要空腹，都会跟着变。
            </p>
          ) : null}
        </div>

        <div className="grid gap-2 sm:grid-cols-2">
          <label className="text-xs text-gray-500">
            就诊日期
            <input
              type="date"
              value={visitDate}
              max={new Date().toLocaleDateString('sv-SE')}
              onChange={(e) => setVisitDate(e.target.value)}
              className="mt-1 block h-9 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
            />
          </label>

          <label className="text-xs text-gray-500">
            院区
            <select
              value={hospitalCode}
              onChange={(e) => setHospitalCode(e.target.value)}
              className="mt-1 block h-9 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
            >
              {hospitals.length === 0 ? (
                // 目录没拉到时不要给一个假选项：那会让病历挂到一个不存在的院区
                <option value="">（暂时读不到院区列表）</option>
              ) : (
                hospitals.map((h) => (
                  <option key={h.code} value={h.code}>
                    {h.name}
                  </option>
                ))
              )}
            </select>
          </label>

          <label className="text-xs text-gray-500 sm:col-span-2">
            科室（可选）
            <input
              type="text"
              value={department}
              onChange={(e) => setDepartment(e.target.value)}
              placeholder="如 内分泌科"
              list="upload-departments"
              className="mt-1 block h-9 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
            />
            {/* 科室来自所选院区，减少手打出错 —— 手打错了病历会挂到不存在的科室下 */}
            <datalist id="upload-departments">
              {(hospitals.find((h) => h.code === hospitalCode)?.departments ?? []).map((d) => (
                <option key={d} value={d} />
              ))}
            </datalist>
          </label>
        </div>

        <div className="mt-3 flex flex-wrap items-center gap-2">
          <input
            type="file"
            accept=".txt,.md,.pdf,text/plain,application/pdf,image/png,image/jpeg,image/webp"
            onChange={(e) => {
              setFile(e.target.files?.[0] ?? null);
              // 换了文件，旧草稿就作废了 —— 继续展示会让患者校对的是上一份材料
              setDraft(null);
              setMsg(null);
            }}
            className="text-xs text-gray-600 file:mr-2 file:rounded-lg file:border-0 file:bg-gray-100 file:px-3 file:py-1.5 file:text-xs file:text-gray-700"
          />
          <button
            type="button"
            onClick={startReview}
            // 草稿打开时禁用：必须先「确认保存」或「取消」，避免重复解析
            disabled={!file || busy || draft !== null}
            className="h-9 rounded-lg bg-action px-4 text-sm font-medium text-white transition-colors hover:bg-action-hover disabled:cursor-not-allowed disabled:bg-gray-300"
          >
            {busy ? '处理中…' : draft ? '待确认' : '上传'}
          </button>
        </div>

        {draft ? (
          <div className="mt-3 space-y-2">
            {metaConflict ? (
              <div
                role="status"
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900"
              >
                <span>
                  正文写的是{' '}
                  <strong className="font-medium">
                    {[
                      metaConflict.suggestedHospitalCode
                        ? (metaConflict.suggestedHospitalName ?? metaConflict.detectedHospital ?? metaConflict.suggestedHospitalCode)
                        : null,
                      metaConflict.suggestedDepartment,
                    ].filter(Boolean).join(' · ')}
                  </strong>
                  ，与当前选择不同。可以保留手动选择，或一键修正。
                </span>
                <button
                  type="button"
                  onClick={() => {
                    if (metaConflict.suggestedHospitalCode) setHospitalCode(metaConflict.suggestedHospitalCode);
                    if (metaConflict.suggestedDepartment) setDepartment(metaConflict.suggestedDepartment);
                  }}
                  disabled={busy}
                  className="shrink-0 rounded-lg border border-amber-300 bg-surface px-2.5 py-1 text-xs text-amber-900 hover:bg-amber-100 disabled:opacity-50"
                >
                  一键修正
                </button>
              </div>
            ) : null}
            <ExtractionReview
              draft={draft}
              busy={busy}
              onConfirm={save}
              onCancel={cancelReview}
            />
          </div>
        ) : null}

        {msg ? (
          <p
            className={
              'mt-2 rounded-lg px-3 py-2 text-xs leading-relaxed ' +
              (msg.tone === 'ok'
                ? 'bg-green-50 text-green-700'
                : msg.tone === 'warn'
                  ? 'bg-amber-50 text-amber-800'
                  : 'bg-red-50 text-red-700')
            }
          >
            {msg.text}
          </p>
        ) : null}

        <p className="mt-2 text-xs leading-relaxed text-gray-400">
          支持纯文本（.txt / .md）、文本型 PDF，以及拍照上传的
          <b className="font-medium text-gray-600">化验单、X 线、CT、磁共振、彩超、心电图、内镜报告</b>
          （PNG / JPG / WebP）。扫描件 PDF 暂不支持，会明确提示。
        </p>

        {/*
          图像路径的隐私提示必须显眼且常驻。
          这是唯一一条原图会离开设备的路径 —— 藏起来说不过去。
        */}
        <p className="mt-1.5 rounded-lg bg-amber-50 px-3 py-2 text-xs leading-relaxed text-amber-800">
          {IMAGE_PRIVACY_NOTICE}
        </p>
      </div>
    </section>
  );
}

/**
 * 后端不可用时的提示。
 *
 * <p>三种失败给三种话术：没启动 → 告诉你去起后端；
 * 未启用 → 说明这是配置选择；其他 → 说清原因。
 * 一律说"加载失败"是最没用的提示。
 */
function BackendNotice({
  failure,
  onRetry,
}: {
  failure: BackendFailure;
  onRetry: () => void;
}) {
  const text =
    failure.kind === 'unreachable'
      ? '后端未启动，病历与提醒无法加载。在 backend 目录执行 mvn spring-boot:run 后点重试。'
      : failure.kind === 'disabled'
        ? '本次部署未启用后端（BACKEND_BASE_URL=none），病历与提醒不可用。'
        : failure.kind === 'unauthorized'
          ? '登录已失效，请重新加载页面。'
          : failure.message;

  return (
    <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
      <div className="text-sm font-medium text-amber-900">无法读取病历数据</div>
      <p className="mt-1 text-xs leading-relaxed text-amber-800">{text}</p>
      <button
        type="button"
        onClick={onRetry}
        className="mt-2 rounded-lg border border-amber-300 bg-surface px-3 py-1 text-xs text-amber-800 hover:bg-amber-100"
      >
        重试
      </button>
    </div>
  );
}

function ProfileStrip({ profile }: { profile: PatientProfile }) {
  const items: Array<[string, string]> = [];
  if (profile.age != null) items.push(['年龄', `${profile.age} 岁`]);
  if (profile.gender) items.push(['性别', profile.gender === 'MALE' ? '男' : profile.gender === 'FEMALE' ? '女' : '其他']);
  if (profile.allergies.length) items.push(['过敏史', profile.allergies.join('、')]);
  if (profile.chronics.length) items.push(['慢病', profile.chronics.join('、')]);

  if (items.length === 0) return null;

  return (
    <div className="flex flex-wrap gap-x-5 gap-y-2 rounded-xl border border-gray-200 bg-surface px-4 py-3">
      {items.map(([k, v]) => (
        <div key={k} className="text-sm">
          <span className="text-xs text-gray-400">{k}</span>
          <span className="ml-1.5 text-gray-800">{v}</span>
        </div>
      ))}
    </div>
  );
}

/**
 * 我的预约与排队。
 *
 * <p>只列**还没结束**的预约（CREATED / CONFIRMED）。
 * 已取消、已完成的不占队列，列出来只会让患者以为还要去。
 *
 * <p>每张单下面挂一个排队估算卡。为什么不在列表里直接显示：
 * 估算要按单查（每单的时段不同），而且失败时不该拖垮整个列表。
 */
function AppointmentsSection() {
  const [orders, setOrders] = useState<BookingOrder[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  /**
   * 抽成 useCallback 是为了给退号按钮用。
   *
   * <p>退号成功后必须重新拉一次：不刷新的话，用户会看到一条
   * 已经失效的记录还挂在那里，点排队估算还会算出"前面还有 N 人"。
   * 那比没有这条记录更让人困惑。
   */
  const reload = useCallback(() => {
    void (async () => {
      const r = await getBookings();
      if (r.ok) {
        setOrders(
          r.data.filter((o) => o.status === 'CREATED' || o.status === 'CONFIRMED'),
        );
        setError(null);
      } else {
        setError(
          r.failure.kind === 'unreachable'
            ? '后端未启动'
            : r.failure.kind === 'unauthorized'
              ? '登录已失效'
              : r.failure.message,
        );
        setOrders([]);
      }
    })();
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  if (orders === null) {
    return (
      <section>
        <SectionTitle>我的预约</SectionTitle>
        <div className="h-16 animate-pulse rounded-xl bg-gray-100" />
      </section>
    );
  }

  if (orders.length === 0) {
    return (
      <section>
        <SectionTitle>我的预约</SectionTitle>
        <div className="rounded-xl border border-gray-200 bg-surface p-4 text-sm text-gray-400">
          {error ? `暂时读不到预约（${error}）` : '还没有进行中的预约。'}
        </div>
      </section>
    );
  }

  return (
    <section>
      <SectionTitle>
        我的预约
        <span className="ml-2 text-xs font-normal text-gray-400">{orders.length} 条</span>
      </SectionTitle>

      {/*
        超过 2 条就折起。一个人同时挂三个科的情况很少，
        真挂了三单也只关心最近那两单；多出来的点一下就能看到。
      */}
      <Clamp
        items={orders}
        initial={2}
        itemKey={(o) => o.id}
        gap="space-y-3"
        render={(o) => (
          <div className="rounded-xl border border-gray-200 bg-surface p-3">
            <div className="flex items-baseline gap-2">
              <span className="text-sm font-medium text-gray-900">
                {hospitalName(o.hospitalCode)}
              </span>
              <span className="text-sm text-gray-600">{o.department}</span>
              <span className="ml-auto text-xs tabular-nums text-gray-500">
                {o.visitTime.slice(5, 10)} {o.visitTime.slice(11, 16)}
              </span>
            </div>
            {o.status === 'CREATED' ? (
              <p className="mt-0.5 text-xs text-amber-700">待确认（到院后请在自助机取号）</p>
            ) : null}

            {/* 排队估算挂在这里：每单的时段不同，要分别算 */}
            <div className="mt-2">
              <QueueEstimateCard orderId={o.id} />
            </div>

            {/* 退号：能不能退由后端政策决定，前端只负责展示与确认 */}
            <CancelBookingButton orderId={o.id} onCancelled={reload} />
          </div>
        )}
      />
    </section>
  );
}

function RemindersSection({
  items,
  onMark,
}: {
  items: ReminderTask[];
  onMark: (id: number, action: 'done' | 'skip') => void;
}) {
  if (items.length === 0) {
    return (
      <section>
        <SectionTitle>接下来要做的事</SectionTitle>
        <div className="rounded-xl border border-gray-200 bg-surface p-4 text-sm text-gray-400">
          暂时没有待办的提醒。
        </div>
      </section>
    );
  }

  return (
    <section>
      <SectionTitle>接下来要做的事（{items.length}）</SectionTitle>
      <div className="space-y-2">
        {items.map((r) => (
          <div key={r.id} className="rounded-xl border border-gray-200 bg-surface p-4">
            <div className="flex items-start gap-2">
              <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-500" />
              <div className="min-w-0 flex-1">
                <div className="text-sm font-medium text-gray-900">{r.title}</div>
                {r.detail ? (
                  <p className="mt-1 text-xs leading-relaxed text-gray-500">{r.detail}</p>
                ) : null}
                {/*
                  reason 是提醒引擎的核心主张：不是闹钟，是"系统理解了
                  你的记录后想到的"。藏在数据库里等于白做，所以显式展示。
                */}
                {r.reason ? (
                  <p className="mt-1.5 rounded bg-gray-50 px-2 py-1 text-xs leading-relaxed text-gray-500">
                    依据：{r.reason}
                  </p>
                ) : null}
                <div className="mt-2 flex items-center gap-2">
                  <span className="text-xs text-gray-400">{shortDate(r.dueAt)}</span>
                  <button
                    type="button"
                    onClick={() => onMark(r.id, 'done')}
                    className="ml-auto rounded px-2 py-0.5 text-xs text-brand-700 hover:bg-brand-50"
                  >
                    已完成
                  </button>
                  <button
                    type="button"
                    onClick={() => onMark(r.id, 'skip')}
                    className="rounded px-2 py-0.5 text-xs text-gray-400 hover:bg-gray-100"
                  >
                    忽略
                  </button>
                </div>
              </div>
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}

/**
 * 跨院重复检查提示。
 *
 * <p>这是 README §2 承诺的第三个差异化。检测逻辑在 `lib/exam/duplicate.ts`
 * （纯函数，17 条用例覆盖误报与漏报两个方向）。
 *
 * <p>文案原则：**陈述事实 + 建议询问，不下结论**。
 * 不说"你被重复检查了"（那是指控医院），
 * 也不说"这次不用查了"（那是医学判断）。
 * 说"就诊时可以告诉医生已经做过"——把决定权交回患者和医生。
 *
 * <p>没有检出时整个区块不渲染：空状态提示"没有发现重复检查"
 * 只会让用户以为系统在邀功。
 */
function DuplicateExamSection({ records }: { records: MedicalRecord[] }) {
  const findings = useMemo(
    () =>
      detectDuplicateExams(
        records.map((r) => ({
          id: r.id,
          hospitalCode: r.hospitalCode,
          visitDate: r.visitDate,
          department: r.department,
          ocrText: r.ocrText,
          diagnosisBrief: r.diagnosisBrief,
        })),
      ),
    [records],
  );

  if (findings.length === 0) return null;

  return (
    <section>
      <SectionTitle>
        跨院重复检查
        <span className="ml-2 text-xs font-normal text-gray-400">
          发现 {findings.length} 项
        </span>
      </SectionTitle>

      <div className="space-y-2">
        {findings.map((f) => (
          <div
            key={f.item}
            className="rounded-xl border border-amber-200 bg-amber-50/60 p-4"
          >
            <div className="flex items-start gap-2">
              <span className="mt-1 shrink-0 text-sm" aria-hidden="true">
                🔁
              </span>
              <div className="min-w-0 flex-1">
                <div className="text-sm font-medium text-amber-900">{f.message}</div>

                {/* 两次检查的具体出处：用户要能自己核对，而不是只信一句结论 */}
                <div className="mt-2 flex flex-wrap items-center gap-1.5">
                  {f.occurrences.map((o, i) => (
                    <span key={i} className="flex items-center gap-1.5">
                      {i > 0 ? <span className="text-xs text-amber-400">→</span> : null}
                      <span className="rounded border border-amber-200 bg-surface px-1.5 py-0.5 text-xs text-amber-800">
                        {hospitalName(o.hospitalCode)} · {shortDate(o.visitDate)}
                      </span>
                    </span>
                  ))}
                </div>

                <p className="mt-1.5 text-xs leading-relaxed text-amber-700">{f.rationale}</p>
              </div>
            </div>
          </div>
        ))}
      </div>

      <p className="mt-2 text-xs leading-relaxed text-gray-400">
        我们只根据你上传的病历做提示，不知道医生的检查目的。是否真的重复，请让医生判断。
      </p>
    </section>
  );
}

/**
 * 跨院时间轴。
 *
 * <p>按院区分组而不是纯按时间排：这个项目的核心主张就是
 * "这些记录来自不同医院"，按院区分组才看得出来。
 * 每组内部再按时间倒序。
 */
function TimelineSection({ records }: { records: MedicalRecord[] }) {
  if (records.length === 0) {
    return (
      <section>
        <SectionTitle>跨院就诊记录</SectionTitle>
        <div className="rounded-xl border border-gray-200 bg-surface p-6 text-center text-sm text-gray-400">
          还没有上传过病历。
        </div>
      </section>
    );
  }

  const groups = new Map<string, MedicalRecord[]>();
  for (const r of records) {
    const list = groups.get(r.hospitalCode) ?? [];
    list.push(r);
    groups.set(r.hospitalCode, list);
  }
  const hospitalCount = groups.size;

  return (
    <section>
      <SectionTitle>
        跨院就诊记录
        <span className="ml-2 text-xs font-normal text-gray-400">
          共 {records.length} 次 · {hospitalCount} 家医院
        </span>
      </SectionTitle>

      <div className="space-y-3">
        {[...groups.entries()].map(([code, list]) => (
          <HospitalGroup key={code} code={code} list={list} />
        ))}
      </div>
    </section>
  );
}

/**
 * 一家医院的就诊列表。
 *
 * <p>默认只展开最近 3 次：一家医院看十几次病的慢病患者，时间轴能拉出
 * 四五屏，把底下的「重复检查」「报告解读」全推没了。诊断与日期露着，
 * OCR 原文折进去 —— 那是给"我核对一下系统有没有读错"用的，不是必读。
 */
function HospitalGroup({ code, list }: { code: string; list: MedicalRecord[] }) {
  const [open, setOpen] = useState(false);

  const sorted = [...list].sort((a, b) => b.visitDate.localeCompare(a.visitDate));
  const INITIAL = 3;
  const rest = sorted.length - INITIAL;
  const shown = open || rest <= 0 ? sorted : sorted.slice(0, INITIAL);

  return (
    <div className="rounded-xl border border-gray-200 bg-surface">
      <div className="flex items-center gap-2 border-b border-gray-100 px-4 py-2.5">
        <span
          className={
            'rounded border px-1.5 py-0.5 text-xs ' + (HOSPITAL_TONE[code] ?? TONE_FALLBACK)
          }
        >
          {hospitalName(code)}
        </span>
        <span className="text-xs text-gray-400">{list.length} 次就诊</span>
      </div>

      <ol className="divide-y divide-gray-50">
        {shown.map((r) => (
          <li key={r.id} className="px-4 py-3">
            <div className="flex items-baseline gap-2">
              <span className="text-sm text-gray-800">{r.department ?? '未记录科室'}</span>
              <span className="ml-auto shrink-0 text-xs tabular-nums text-gray-400">
                {shortDate(r.visitDate)}
              </span>
            </div>
            {r.diagnosisBrief ? (
              <p className="mt-1 text-xs leading-relaxed text-gray-600">{r.diagnosisBrief}</p>
            ) : null}
            {/* OCR 全文折起来：它是"核对用"的，不是"阅读用"的 */}
            {r.ocrText ? (
              <Fold label="病历原文" hint={`${r.ocrText.length} 字`} className="mt-1">
                <p className="max-h-64 overflow-y-auto whitespace-pre-wrap rounded-lg bg-gray-50 px-2.5 py-2 text-xs leading-relaxed text-gray-500">
                  {r.ocrText}
                </p>
              </Fold>
            ) : null}
          </li>
        ))}
      </ol>

      {rest > 0 ? (
        <button
          type="button"
          onClick={() => setOpen((v) => !v)}
          className="flex w-full items-center justify-center gap-1 rounded-b-xl border-t border-gray-100 py-2 text-xs text-gray-500 hover:bg-gray-50 hover:text-brand-700"
        >
          {open ? '只看最近 3 次' : `还有 ${rest} 次，展开`}
          <ChevronRightIcon
            size={11}
            className={
              'text-gray-400 transition-transform duration-150 ' + (open ? '-rotate-90' : 'rotate-90')
            }
          />
        </button>
      ) : null}
    </div>
  );
}


function PrivacyNote() {
  return (
    <div className="rounded-xl bg-gray-100 p-4">
      <p className="text-xs leading-relaxed text-gray-600">
        <strong className="font-medium text-gray-800">这些数据在哪儿：</strong>
        病历原文只存在你这台设备的浏览器里，上传到服务端的只有脱敏后的摘要。
        我们的数据库里连存原文的字段都没有。
      </p>
    </div>
  );
}
