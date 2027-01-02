/* ------------------------------------------------------------------
 * 我的病历 —— 跨院时间轴（真实数据）
 *
 * 这一页从"说明性页面"改成了**真读后端**：就诊记录默认混排成跨院
 * 统一时间轴（也可切换为按院区分组）、提醒任务可标记完成。
 * 这是 HANDOFF §二·五 里排第一的补齐项 —— 不接后端，
 * 「跨院」这个核心卖点在演示里根本看不见。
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
 * 3. **每条提醒都带 reason**。
 *    这是提醒引擎的核心主张：不是闹钟，是"系统理解了你的记录后想到的"。
 *    折叠在「判断依据」里，点开即见；完整列表默认收起，只露最近一条。
 * ------------------------------------------------------------------ */

import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ensureLogin,
  getBookings,
  getProfile,
  getRecords,
  getReminders,
  getSlots,
  markReminder,
  displayHospitalName,
  hospitalName,
  loadHospitalCatalog,
  rescheduleBooking,
  shortDate,
  type BackendFailure,
  type BookingOrder,
  type HospitalCatalogEntry,
  type MedicalRecord,
  type PatientProfile,
  type ReminderTask,
  type SlotItem,
} from '../lib/api';
import { SubPageHeader } from '../components/ui/SubPageHeader';
import { SectionTitle } from '../components/ui/SectionTitle';
import { Clamp, Fold } from '../components/ui/Fold';
import { ChevronRightIcon, LockIcon, PlusIcon } from '../components/ui/icons';
import { QueueEstimateCard } from '../components/QueueEstimateCard';
import { CancelBookingButton } from '../components/CancelBookingButton';
import { ReportSection } from '../components/ReportSection';
import { PrivacySection } from '../components/PrivacySection';
import { detectDuplicateExams, type DuplicateFinding } from '../lib/exam/duplicate';
import { actionableReminders, activeBookings } from '../lib/reminders';
import {
  detectUploadMetaConflict,
  type ExtractionDraft,
} from '../lib/exam/extract';
import { confirmUpload, prepareUpload } from '../lib/db/upload';
import { ExtractionReview } from '../components/ExtractionReview';
import { IMAGE_PRIVACY_NOTICE } from '../lib/db/ocr';

/** 院区配色。同一个 code 永远同一个颜色，跨页面一致 */
const HOSPITAL_TONE: Record<string, { badge: string; dot: string }> = {
  'Z2-JFL': {
    badge: 'bg-brand-50 text-brand-700 border-brand-200',
    dot: 'bg-brand-500',
  },
  'Z2-BJ': {
    badge: 'bg-appt-soft text-appt border-appt-line',
    dot: 'bg-appt',
  },
};

const TONE_FALLBACK = {
  badge: 'bg-gray-50 text-gray-600 border-gray-200',
  dot: 'bg-gray-300',
};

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

    // 并行拉取；任何一份失败都优先显示失败原因（后端挂了时都会失败）
    const [rec, rem, prof, bk] = await Promise.all([
      getRecords(),
      getReminders(),
      getProfile(),
      getBookings(),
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
      // 与首页同一口径：关联预约已过期/取消的提醒不再展示
      reminders: rem.ok ? actionableReminders(rem.data, bk.ok ? bk.data : [], new Date()) : [],
      profile: prof.ok ? prof.data : null,
    });
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  // 重复检查只算一次：重复检查卡与时间轴上的小标记共用同一份结果
  const duplicateFindings = useMemo(
    () =>
      detectDuplicateExams(
        state.records.map((r) => ({
          id: r.id,
          hospitalCode: r.hospitalCode,
          visitDate: r.visitDate,
          department: r.department,
          ocrText: r.ocrText,
          diagnosisBrief: r.diagnosisBrief,
        })),
      ),
    [state.records],
  );
  const duplicateRecordIds = useMemo(
    () => new Set(duplicateFindings.flatMap((f) => f.occurrences.map((o) => o.recordId))),
    [duplicateFindings],
  );

  const onMark = async (id: number, action: 'done' | 'skip') => {
    // 乐观更新：先本地移除，失败再恢复。等 3 秒才消失的按钮用户会连点
    const prev = state.reminders;
    setState((s) => ({ ...s, reminders: s.reminders.filter((r) => r.id !== id) }));
    const r = await markReminder(id, action);
    if (!r.ok) setState((s) => ({ ...s, reminders: prev }));
  };

  /*
   * 顺序按"现在最想知道什么"排：
   *   档案卡（谁、多少、上传入口）→ 待办摘要 → 就诊记录（含重复检查）
   *   → 看懂报告 → 我的预约 → 隐私
   * 时间轴是第一屏主体；其余模块各自折叠成一行摘要，需要时再展开。
   */
  const showUpload = uploadOpen || state.records.length === 0;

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
          <SummaryCard
            records={state.records}
            profile={state.profile}
            reminderCount={state.reminders.length}
            uploadOpen={showUpload && state.records.length > 0}
            onToggleUpload={() => setUploadOpen((v) => !v)}
          />

          {showUpload ? <UploadSection onUploaded={load} /> : null}

          <RemindersSection items={state.reminders} onMark={onMark} />

          <div id="timeline" className="scroll-mt-32">
            <TimelineSection
              records={state.records}
              duplicateRecordIds={duplicateRecordIds}
              duplicateFindings={duplicateFindings}
            />
          </div>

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
 * 档案概览：合并原「概览卡 + 患者信息条 + 上传横幅」。
 * 第一行是身份（年龄/性别/过敏/慢病），第二行是数字与最近一次就诊，
 * 右侧一个上传入口；上传表单点开后才在下方展开。
 */
function SummaryCard({
  records,
  profile,
  reminderCount,
  uploadOpen,
  onToggleUpload,
}: {
  records: MedicalRecord[];
  profile: PatientProfile | null;
  reminderCount: number;
  uploadOpen: boolean;
  onToggleUpload: () => void;
}) {
  const hospitals = new Set(records.map((r) => r.hospitalCode)).size;
  const last = [...records].sort((a, b) => b.visitDate.localeCompare(a.visitDate))[0];

  const facts: Array<{ label: string; value: string; tone?: 'alert' }> = [];
  if (profile) {
    if (profile.age != null) facts.push({ label: '年龄', value: `${profile.age} 岁` });
    if (profile.gender) {
      facts.push({
        label: '性别',
        value: profile.gender === 'MALE' ? '男' : profile.gender === 'FEMALE' ? '女' : '其他',
      });
    }
    if (profile.allergies.length) {
      facts.push({ label: '过敏史', value: profile.allergies.join('、'), tone: 'alert' });
    }
    if (profile.chronics.length) {
      facts.push({ label: '慢病', value: profile.chronics.join('、') });
    }
  }

  if (records.length === 0 && facts.length === 0) return null;

  return (
    <section className="rounded-2xl border border-gray-200/80 bg-surface p-4 shadow-card">
      <div className="flex items-start gap-3">
        <div className="min-w-0 flex-1">
          {records.length > 0 ? (
            <>
              <div className="flex flex-wrap items-baseline gap-x-2 gap-y-1 text-sm text-gray-700">
                <span className="whitespace-nowrap">
                  <span className="text-lg font-semibold tabular-nums text-gray-900">
                    {records.length}
                  </span>{' '}
                  份记录
                </span>
                <span aria-hidden="true" className="text-gray-300">
                  ·
                </span>
                <span className="whitespace-nowrap">
                  <span className="text-lg font-semibold tabular-nums text-gray-900">
                    {hospitals}
                  </span>{' '}
                  家医院
                </span>
                {reminderCount > 0 ? (
                  <>
                    <span aria-hidden="true" className="text-gray-300">
                      ·
                    </span>
                    <span className="whitespace-nowrap">
                      <span className="text-lg font-semibold tabular-nums text-alert">
                        {reminderCount}
                      </span>{' '}
                      条待办
                    </span>
                  </>
                ) : null}
              </div>
              {facts.length > 0 ? <ProfileFacts facts={facts} className="mt-2" /> : null}
              {last ? (
                <p className="mt-1.5 text-xs leading-relaxed text-gray-500">
                  最近一次：{hospitalName(last.hospitalCode)} · {last.department ?? '未记录科室'} ·{' '}
                  {shortDate(last.visitDate)}
                </p>
              ) : null}
            </>
          ) : (
            <>
              {facts.length > 0 ? <ProfileFacts facts={facts} /> : null}
              <p
                className={
                  'text-sm leading-relaxed text-gray-600' + (facts.length > 0 ? ' mt-2' : '')
                }
              >
                还没有病历记录，上传第一份后跨院时间轴就开始积累。
              </p>
            </>
          )}
        </div>

        {records.length > 0 ? (
          <button
            type="button"
            onClick={onToggleUpload}
            className="inline-flex h-10 shrink-0 items-center gap-1.5 rounded-xl border border-brand-300 bg-brand-50 px-3.5 text-xs font-medium text-brand-700 transition-colors hover:bg-brand-100"
          >
            {uploadOpen ? (
              '收起上传'
            ) : (
              <>
                <PlusIcon size={14} />
                上传病历
              </>
            )}
          </button>
        ) : null}
      </div>
    </section>
  );
}

function ProfileFacts({
  facts,
  className = '',
}: {
  facts: Array<{ label: string; value: string; tone?: 'alert' }>;
  className?: string;
}) {
  return (
    <div
      className={
        'flex flex-wrap items-center gap-x-3 gap-y-1 text-xs leading-relaxed ' + className
      }
    >
      {facts.map((f) => (
        <span key={f.label} className="inline-flex items-baseline gap-1">
          <span className="text-gray-400">{f.label}</span>
          <span className={f.tone === 'alert' ? 'text-amber-800' : 'text-gray-700'}>
            {f.value}
          </span>
        </span>
      ))}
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
function UploadSection({ onUploaded }: { onUploaded: () => void }) {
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
            : `已保存。文本原文留在本机；拍照/语音识别前单独提示并先脱敏。提交给服务器的是脱敏后的 ${r.redactedLength} 字（遮蔽 ${r.maskedCount} 处）。`,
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

  return (
    <section>
      <SectionTitle>上传病历或检查单</SectionTitle>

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
                  'min-h-10 flex-1 rounded-lg border px-3 py-2 text-left transition-colors ' +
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
              className="mt-1 block h-10 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
            />
          </label>

          <label className="text-xs text-gray-500">
            院区
            <select
              value={hospitalCode}
              onChange={(e) => setHospitalCode(e.target.value)}
              className="mt-1 block h-10 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
            >
              {hospitals.length === 0 ? (
                // 目录没拉到时不要给一个假选项：那会让病历挂到一个不存在的院区
                <option value="">（暂时读不到院区列表）</option>
              ) : (
                hospitals.map((h) => (
                  <option key={h.code} value={h.code}>
                    {displayHospitalName(h.name)}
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
              className="mt-1 block h-10 w-full rounded-lg border border-gray-200 px-2 text-sm text-gray-800"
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
            className="inline-flex h-10 items-center rounded-lg bg-action px-4 text-sm font-medium text-white transition-colors hover:bg-action-hover disabled:cursor-not-allowed disabled:bg-gray-300"
          >
            {busy ? '处理中…' : draft ? '待确认' : '上传'}
          </button>
        </div>

        {busy && !draft ? (
          <div
            role="status"
            aria-live="polite"
            className="relative mt-3 animate-fade-up overflow-hidden rounded-2xl border border-brand-200 bg-brand-50/55 px-3.5 py-3 shadow-card"
          >
            <span aria-hidden="true" className="privacy-laser-beam" />
            <div className="relative z-10 flex items-center gap-2.5">
              <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-surface text-brand-700 shadow-sm">
                <LockIcon size={14} className="animate-pulse" />
              </span>
              <div className="min-w-0">
                <div className="text-xs font-semibold text-brand-800">
                  {file && file.type.startsWith('image/')
                    ? '正在识别图文并执行出关口脱敏…'
                    : '正在本机提取并执行端侧隐私脱敏…'}
                </div>
                <p className="mt-0.5 text-2xs text-gray-600">
                  {file && file.type.startsWith('image/')
                    ? '识别出的文本字段将在服务端出关口再次脱敏后回显校对。'
                    : '原文留在本机浏览器中，不会上传到服务器。'}
                </p>
              </div>
            </div>
          </div>
        ) : null}

        {draft ? (
          <div className="mt-3 space-y-2">
            {metaConflict ? (
              <div
                role="status"
                className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900"
              >
                <span className="leading-relaxed">
                  正文写的是{' '}
                  <strong className="font-medium">
                    {[
                      metaConflict.suggestedHospitalCode
                        ? (metaConflict.suggestedHospitalName
                            ? displayHospitalName(metaConflict.suggestedHospitalName)
                            : (metaConflict.detectedHospital ??
                              metaConflict.suggestedHospitalCode))
                        : null,
                      metaConflict.suggestedDepartment,
                    ]
                      .filter(Boolean)
                      .join(' · ')}
                  </strong>
                  ，与当前所选不一致，是否修正？
                </span>
                <button
                  type="button"
                  onClick={() => {
                    if (metaConflict.suggestedHospitalCode) {
                      setHospitalCode(metaConflict.suggestedHospitalCode);
                    }
                    if (metaConflict.suggestedDepartment) {
                      setDepartment(metaConflict.suggestedDepartment);
                    }
                  }}
                  disabled={busy}
                  className="inline-flex h-10 shrink-0 items-center rounded-lg border border-amber-300 bg-surface px-3 text-xs font-medium text-amber-800 hover:bg-amber-100 disabled:cursor-not-allowed disabled:opacity-60"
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
        className="mt-2 inline-flex h-10 items-center rounded-lg border border-amber-300 bg-surface px-4 text-xs text-amber-800 hover:bg-amber-100"
      >
        重试
      </button>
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
/** 改约控件：选日期后列该院区该科室的可约时段，确认后调用后端原子改约。 */
function RescheduleControl({
  order,
  onDone,
}: {
  order: BookingOrder;
  onDone: () => void;
}) {
  const [open, setOpen] = useState(false);
  const [date, setDate] = useState(() => new Date().toLocaleDateString('sv-SE'));
  const [slots, setSlots] = useState<SlotItem[]>([]);
  const [selected, setSelected] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    let alive = true;
    setLoading(true);
    setSelected(null);
    setMsg(null);
    void (async () => {
      const r = await getSlots({
        hospitalCode: order.hospitalCode,
        department: order.department,
        date,
      });
      if (!alive) return;
      if (r.ok) setSlots(r.data.filter((s) => s.remaining > 0));
      else {
        setSlots([]);
        setMsg('号源查询失败，请稍后重试。');
      }
      setLoading(false);
    })();
    return () => {
      alive = false;
    };
  }, [open, date, order.hospitalCode, order.department]);

  async function submit() {
    if (!selected) return;
    setSaving(true);
    setMsg(null);
    const r = await rescheduleBooking(order.id, selected);
    setSaving(false);
    if (!r.ok) {
      setMsg(
        r.failure.kind === 'unreachable'
          ? '改约服务连不上，请稍后重试。'
          : 'message' in r.failure
            ? r.failure.message
            : '改约失败，请稍后重试。',
      );
      return;
    }
    setOpen(false);
    onDone();
  }

  return (
    <div className="mt-1.5">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="inline-flex h-10 items-center text-xs text-gray-500 underline underline-offset-2 hover:text-gray-800"
      >
        {open ? '收起改约' : '改约'}
      </button>
      {open ? (
        <div className="mt-2 rounded-lg border border-gray-200 bg-gray-50 p-2.5">
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="text-gray-500">改约日期</span>
            <input
              type="date"
              value={date}
              min={new Date().toLocaleDateString('sv-SE')}
              onChange={(e) => setDate(e.target.value)}
              className="h-10 rounded-lg border border-gray-200 bg-surface px-2 text-xs text-gray-800 focus:border-brand-700"
            />
          </div>
          {loading ? (
            <p className="mt-2 text-xs text-gray-400">查询号源中…</p>
          ) : slots.length === 0 ? (
            <p className="mt-2 text-xs text-gray-400">这一天没有可改约的号源。</p>
          ) : (
            <div className="mt-2 flex flex-wrap gap-1.5">
              {slots.map((s) => {
                const active = selected === s.visitTime;
                return (
                  <button
                    key={s.visitTime}
                    type="button"
                    onClick={() => setSelected(s.visitTime)}
                    className={
                      'inline-flex h-10 items-center rounded-lg border px-3 text-xs ' +
                      (active
                        ? 'border-brand-500 bg-action text-white'
                        : 'border-gray-200 bg-surface text-gray-700 hover:border-gray-300')
                    }
                  >
                    {s.visitTime.slice(11, 16)}
                    {s.doctorName ? (
                      <span className={active ? 'ml-1 text-white/80' : 'ml-1 text-gray-400'}>
                        {s.doctorName}
                      </span>
                    ) : null}
                  </button>
                );
              })}
            </div>
          )}
          {msg ? <p className="mt-2 text-xs text-amber-700">{msg}</p> : null}
          <div className="mt-2 flex gap-2">
            <button
              type="button"
              disabled={!selected || saving}
              onClick={() => void submit()}
              className="inline-flex h-10 items-center rounded-lg bg-action px-4 text-xs font-medium text-white hover:bg-action-hover disabled:bg-gray-300"
            >
              {saving ? '改约中…' : '确认改约'}
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => setOpen(false)}
              className="inline-flex h-10 items-center rounded-lg border border-gray-300 bg-surface px-4 text-xs text-gray-600 hover:bg-gray-50"
            >
              取消
            </button>
          </div>
        </div>
      ) : null}
    </div>
  );
}

function AppointmentsSection() {
  const [orders, setOrders] = useState<BookingOrder[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState(false);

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
        setOrders(activeBookings(r.data, new Date()));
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

  const active = orders ?? [];
  const next = [...active].sort((a, b) => a.visitTime.localeCompare(b.visitTime))[0];

  return (
    <section>
      <SectionTitle
        action={
          active.length > 0 ? (
            <button
              type="button"
              onClick={() => setOpen((v) => !v)}
              className="inline-flex h-10 items-center rounded px-2 text-xs text-gray-500 hover:bg-gray-100 hover:text-gray-800"
            >
              {open ? '收起' : `查看全部 ${active.length} 条`}
            </button>
          ) : undefined
        }
      >
        我的预约
        {active.length > 0 ? (
          <span className="ml-2 text-xs font-normal tabular-nums text-gray-400">
            {active.length} 条
          </span>
        ) : null}
      </SectionTitle>

      {orders === null ? (
        <div className="h-12 animate-pulse rounded-xl bg-gray-100" />
      ) : active.length === 0 ? (
        <p className="rounded-xl border border-gray-200 bg-surface px-3.5 py-3 text-xs text-gray-400">
          {error ? `暂时读不到预约（${error}）` : '还没有进行中的预约。'}
        </p>
      ) : !open ? (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="flex w-full items-center gap-2 rounded-xl border border-gray-200 bg-surface px-3.5 py-3 text-left transition-colors hover:border-brand-300"
        >
          <span className="min-w-0 flex-1">
            {next ? (
              <>
                <span className="block text-sm font-medium text-gray-900">
                  {hospitalName(next.hospitalCode)} · {next.department}
                </span>
                <span className="mt-0.5 block text-xs tabular-nums text-gray-500">
                  {next.visitTime.slice(5, 10)} {next.visitTime.slice(11, 16)}
                  {next.status === 'CREATED' ? ' · 待确认' : ''}
                  {active.length > 1 ? ` · 还有 ${active.length - 1} 条` : ''}
                </span>
              </>
            ) : (
              <span className="text-sm text-gray-700">
                {hospitalName(active[0]!.hospitalCode)} · {active[0]!.department}
              </span>
            )}
          </span>
          <span aria-hidden="true" className="shrink-0 text-gray-300">
            <ChevronRightIcon size={15} />
          </span>
        </button>
      ) : (
        /*
          超过 2 条就折起。一个人同时挂三个科的情况很少，
          真挂了三单也只关心最近那两单；多出来的点一下就能看到。
        */
        <Clamp
          items={active}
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

              {/* 改约：同院区同科室换时间 */}
              <RescheduleControl order={o} onDone={reload} />

              {/* 退号：能不能退由后端政策决定，前端只负责展示与确认 */}
              <CancelBookingButton orderId={o.id} onCancelled={reload} />
            </div>
          )}
        />
      )}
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
  const [open, setOpen] = useState(false);
  const sorted = useMemo(
    () => [...items].sort((a, b) => a.dueAt.localeCompare(b.dueAt)),
    [items],
  );

  if (sorted.length === 0) return null;

  const next = sorted[0]!;

  return (
    <section>
      <SectionTitle
        action={
          <button
            type="button"
            onClick={() => setOpen((v) => !v)}
            className="inline-flex h-10 items-center rounded px-2 text-xs text-gray-500 hover:bg-gray-100 hover:text-gray-800"
          >
            {open ? '收起' : `查看全部 ${sorted.length} 条`}
          </button>
        }
      >
        接下来要做的事
        <span className="ml-2 text-xs font-normal tabular-nums text-gray-400">
          {sorted.length} 条
        </span>
      </SectionTitle>

      {!open ? (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="flex w-full items-center gap-2.5 rounded-xl border border-gray-200 bg-surface px-3.5 py-3 text-left transition-colors hover:border-brand-300"
        >
          <span aria-hidden="true" className="h-1.5 w-1.5 shrink-0 rounded-full bg-amber-500" />
          <span className="min-w-0 flex-1">
            <span className="block truncate text-sm font-medium text-gray-900">{next.title}</span>
            <span className="mt-0.5 block text-xs text-gray-500">
              {shortDate(next.dueAt)}
              {sorted.length > 1 ? ` · 还有 ${sorted.length - 1} 条待办` : ''}
            </span>
          </span>
          <span aria-hidden="true" className="shrink-0 text-gray-300">
            <ChevronRightIcon size={15} />
          </span>
        </button>
      ) : (
        <div className="divide-y divide-gray-100 rounded-xl border border-gray-200 bg-surface">
          {sorted.map((r) => (
            <div key={r.id} className="p-3.5">
              <div className="flex items-start gap-2.5">
                <span
                  aria-hidden="true"
                  className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-500"
                />
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                    <span className="text-sm font-medium text-gray-900">{r.title}</span>
                    <span className="ml-auto text-xs tabular-nums text-gray-400">
                      {shortDate(r.dueAt)}
                    </span>
                  </div>
                  {r.detail ? (
                    <p className="mt-1 text-xs leading-relaxed text-gray-500">{r.detail}</p>
                  ) : null}
                  {/*
                    reason 是提醒引擎的核心主张：不是闹钟，是"系统理解了
                    你的记录后想到的"。作为证据折起来，点开即见。
                  */}
                  {r.reason ? (
                    <Fold label="判断依据" className="mt-1">
                      <p className="rounded-lg bg-gray-50 px-2.5 py-1.5 text-xs leading-relaxed text-gray-500">
                        {r.reason}
                      </p>
                    </Fold>
                  ) : null}
                  <div className="mt-1.5 flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => onMark(r.id, 'done')}
                      className="inline-flex h-10 items-center rounded-lg px-3 text-xs font-medium text-brand-700 hover:bg-brand-50"
                    >
                      已完成
                    </button>
                    <button
                      type="button"
                      onClick={() => onMark(r.id, 'skip')}
                      className="inline-flex h-10 items-center rounded-lg px-3 text-xs text-gray-400 hover:bg-gray-100"
                    >
                      忽略
                    </button>
                  </div>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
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
function DuplicateExamBanner({ findings }: { findings: DuplicateFinding[] }) {
  if (findings.length === 0) return null;

  return (
    <div className="mb-3 rounded-xl border border-amber-200 bg-amber-50/60 px-3 py-2.5">
      <div className="flex items-start gap-2">
        <span className="mt-0.5 shrink-0 text-sm" aria-hidden="true">
          🔁
        </span>
        <div className="min-w-0 flex-1">
          <div className="text-sm font-medium text-amber-900">
            发现 {findings.length} 项可能重复的检查
          </div>
          <p className="mt-0.5 text-xs leading-relaxed text-amber-800">
            就诊时可以告诉医生已经做过，避免重复。
          </p>

          <div className="mt-2 space-y-1.5">
            {findings.map((f) => {
              const [first, second] = f.occurrences;
              return (
                <div key={f.item} className="rounded-lg bg-surface/80 px-2.5 py-1.5">
                  <div className="flex flex-wrap items-baseline gap-x-1.5 gap-y-0.5 text-xs">
                    <span className="font-medium text-amber-900">{f.item}</span>
                    {first && second ? (
                      <span className="text-amber-800">
                        {hospitalName(first.hospitalCode)}{' '}
                        <span className="tabular-nums">{monthDay(first.visitDate)}</span>
                        <span aria-hidden="true"> → </span>
                        {hospitalName(second.hospitalCode)}{' '}
                        <span className="tabular-nums">{monthDay(second.visitDate)}</span>
                        <span>
                          {' '}
                          · {f.gapDays === 0 ? '同一天' : `相隔 ${f.gapDays} 天`}
                        </span>
                      </span>
                    ) : null}
                  </div>
                  <Fold label="判断依据" className="mt-0.5">
                    <p className="text-xs leading-relaxed text-amber-800">{f.rationale}</p>
                  </Fold>
                </div>
              );
            })}
          </div>

          <p className="mt-1.5 text-2xs leading-relaxed text-gray-400">
            我们只根据你上传的病历做提示，不知道医生的检查目的。是否真的重复，请让医生判断。
          </p>
        </div>
      </div>
    </div>
  );
}

/**
 * 跨院时间轴。
 *
 * <p>默认把所有医院混排成一条按时间倒序的统一时间轴 —— 这是「跨院」
 * 最直观的形态；需要按院区回看时再切到分组视图，筛选对两种视图都生效。
 */
function TimelineSection({
  records,
  duplicateRecordIds,
  duplicateFindings,
}: {
  records: MedicalRecord[];
  duplicateRecordIds: ReadonlySet<number>;
  duplicateFindings: DuplicateFinding[];
}) {
  const [view, setView] = useState<'timeline' | 'hospital'>('timeline');
  const [hospital, setHospital] = useState('all');
  const [department, setDepartment] = useState('all');
  const [showAll, setShowAll] = useState(false);

  const hospitalCodes = useMemo(() => {
    const codes = new Set(records.map((r) => r.hospitalCode));
    return [...codes].sort((a, b) =>
      hospitalName(a).localeCompare(hospitalName(b), 'zh-Hans-CN'),
    );
  }, [records]);

  const departments = useMemo(() => {
    const names = new Set<string>();
    for (const r of records) {
      const name = r.department?.trim();
      if (name) names.add(name);
    }
    return [...names].sort((a, b) => a.localeCompare(b, 'zh-Hans-CN'));
  }, [records]);

  const filtered = useMemo(
    () =>
      records.filter(
        (r) =>
          (hospital === 'all' || r.hospitalCode === hospital) &&
          (department === 'all' || (r.department?.trim() ?? '') === department),
      ),
    [records, hospital, department],
  );

  const sorted = useMemo(
    () =>
      [...filtered].sort((a, b) => {
        const byDate = b.visitDate.localeCompare(a.visitDate);
        return byDate !== 0 ? byDate : b.id - a.id;
      }),
    [filtered],
  );

  const groups = useMemo(() => {
    const map = new Map<string, MedicalRecord[]>();
    for (const r of filtered) {
      const list = map.get(r.hospitalCode) ?? [];
      list.push(r);
      map.set(r.hospitalCode, list);
    }
    return [...map.entries()].sort((a, b) =>
      hospitalName(a[0]).localeCompare(hospitalName(b[0]), 'zh-Hans-CN'),
    );
  }, [filtered]);

  if (records.length === 0) {
    return (
      <section>
        <SectionTitle>就诊记录</SectionTitle>
        <div className="rounded-xl border border-gray-200 bg-surface p-6 text-center text-sm text-gray-400">
          还没有上传过病历。
        </div>
      </section>
    );
  }

  const hospitalCount = new Set(filtered.map((r) => r.hospitalCode)).size;
  const filtering = hospital !== 'all' || department !== 'all';
  const INITIAL = 4;
  const shown = showAll ? sorted : sorted.slice(0, INITIAL);

  return (
    <section>
      <SectionTitle>
        就诊记录
        <span className="ml-2 text-xs font-normal text-gray-400">
          {filtering
            ? `筛选出 ${filtered.length} / ${records.length} 次`
            : `共 ${records.length} 次 · ${hospitalCount} 家医院`}
        </span>
      </SectionTitle>

      <div className="mb-3 flex flex-wrap items-center gap-2">
        <div
          role="group"
          aria-label="就诊记录视图"
          className="inline-flex rounded-lg bg-gray-100 p-0.5"
        >
          {(
            [
              { v: 'timeline', label: '统一时间轴' },
              { v: 'hospital', label: '按医院分组' },
            ] as const
          ).map((o) => (
            <button
              key={o.v}
              type="button"
              aria-pressed={view === o.v}
              onClick={() => setView(o.v)}
              className={
                'h-9 rounded-md px-2.5 text-xs font-medium transition-colors ' +
                (view === o.v
                  ? 'bg-surface text-brand-700 shadow-sm'
                  : 'text-gray-600 hover:text-gray-900')
              }
            >
              {o.label}
            </button>
          ))}
        </div>

        <label className="flex items-center gap-1 text-xs text-gray-500">
          医院
          <select
            value={hospital}
            onChange={(e) => {
              setHospital(e.target.value);
              setShowAll(false);
            }}
            className="h-9 rounded-lg border border-gray-200 bg-surface px-2 text-xs text-gray-800"
          >
            <option value="all">全部医院</option>
            {hospitalCodes.map((code) => (
              <option key={code} value={code}>
                {hospitalName(code)}
              </option>
            ))}
          </select>
        </label>
        <label className="flex items-center gap-1 text-xs text-gray-500">
          科室
          <select
            value={department}
            onChange={(e) => {
              setDepartment(e.target.value);
              setShowAll(false);
            }}
            disabled={departments.length === 0}
            className="h-9 rounded-lg border border-gray-200 bg-surface px-2 text-xs text-gray-800 disabled:bg-gray-50 disabled:text-gray-400"
          >
            <option value="all">全部科室</option>
            {departments.map((d) => (
              <option key={d} value={d}>
                {d}
              </option>
            ))}
          </select>
        </label>
      </div>

      <DuplicateExamBanner findings={duplicateFindings} />

      {filtered.length === 0 ? (
        <div className="rounded-xl border border-gray-200 bg-surface p-6 text-center text-sm text-gray-500">
          没有符合当前筛选条件的就诊记录。
          <div className="mt-2">
            <button
              type="button"
              onClick={() => {
                setHospital('all');
                setDepartment('all');
              }}
              className="inline-flex h-10 items-center rounded-lg border border-gray-300 bg-surface px-4 text-xs text-gray-700 hover:bg-gray-50"
            >
              清除筛选
            </button>
          </div>
        </div>
      ) : view === 'timeline' ? (
        <>
        <ol key={`${view}-${hospital}-${department}`} className="space-y-3">
          {shown.map((r, i) => {
            const brief = conciseBrief(r.diagnosisBrief, r.ocrText);
            const tone = HOSPITAL_TONE[r.hospitalCode] ?? TONE_FALLBACK;
            return (
              <li
                key={r.id}
                style={
                  i < 6 ? { animationDelay: `${Math.min(i, 5) * 35}ms` } : undefined
                }
                className={
                  'relative flex gap-3 ' + (i < 6 ? 'animate-fade-up' : '')
                }
              >
                <div className="relative flex w-3 shrink-0 justify-center" aria-hidden="true">
                  {i < shown.length - 1 ? (
                    <span className="absolute top-4 bottom-[-0.75rem] w-px bg-gray-200" />
                  ) : null}
                  <span
                    className={
                      'relative z-10 mt-2 h-3 w-3 rounded-full border-2 border-surface ' +
                      tone.dot
                    }
                  />
                </div>
                <article className="min-w-0 flex-1 rounded-2xl border border-gray-200/80 bg-surface p-3.5 shadow-card transition-shadow duration-200 hover:shadow-apple">
                  <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                    <time dateTime={r.visitDate} className="text-xs tabular-nums text-gray-500">
                      {shortDate(r.visitDate)}
                    </time>
                    <HospitalChip code={r.hospitalCode} />
                    <span className="text-sm font-medium text-gray-800">
                      {r.department ?? '未记录科室'}
                    </span>
                    {duplicateRecordIds.has(r.id) ? (
                      <span className="rounded bg-amber-50 px-1.5 py-0.5 text-xs text-amber-800">
                        重复检查
                      </span>
                    ) : null}
                  </div>
                  {brief ? (
                    <p className="mt-1.5 text-sm leading-relaxed text-gray-700">{brief}</p>
                  ) : null}
                  {/* OCR 全文折起来：它是"核对用"的，不是"阅读用"的 */}
                  {r.ocrText ? (
                    <Fold label="病历原文" hint={`${r.ocrText.length} 字`} className="mt-1.5">
                      <p className="max-h-64 overflow-y-auto whitespace-pre-wrap rounded-lg bg-gray-50 px-2.5 py-2 text-xs leading-relaxed text-gray-500">
                        {r.ocrText}
                      </p>
                    </Fold>
                  ) : null}
                </article>
              </li>
            );
          })}
        </ol>
        {sorted.length > INITIAL ? (
          <button
            type="button"
            onClick={() => setShowAll((v) => !v)}
            className="mt-3 flex h-10 w-full items-center justify-center rounded-xl border border-gray-200 bg-surface text-xs text-gray-500 transition-colors hover:border-brand-300 hover:text-brand-700"
          >
            {showAll ? `只看最近 ${INITIAL} 次` : `显示全部 ${sorted.length} 次`}
          </button>
        ) : null}
        </>
      ) : (
        <div className="space-y-3">
          {groups.map(([code, list]) => (
            <HospitalGroup
              key={code}
              code={code}
              list={list}
              duplicateRecordIds={duplicateRecordIds}
            />
          ))}
        </div>
      )}
    </section>
  );
}

/**
 * 一家医院的就诊列表。
 *
 * <p>默认只展开最近 3 次：一家医院看十几次病的慢病患者，时间轴能拉出
 * 四五屏，把底下的「重复检查」「看懂报告」全推没了。诊断与日期露着，
 * OCR 原文折进去 —— 那是给"我核对一下系统有没有读错"用的，不是必读。
 */
function HospitalGroup({
  code,
  list,
  duplicateRecordIds,
}: {
  code: string;
  list: MedicalRecord[];
  duplicateRecordIds: ReadonlySet<number>;
}) {
  const [open, setOpen] = useState(false);

  const sorted = [...list].sort((a, b) => b.visitDate.localeCompare(a.visitDate));
  const INITIAL = 3;
  const rest = sorted.length - INITIAL;
  const shown = open || rest <= 0 ? sorted : sorted.slice(0, INITIAL);

  return (
    <div className="rounded-xl border border-gray-200 bg-surface">
      <div className="flex items-center gap-2 border-b border-gray-100 px-4 py-2.5">
        <HospitalChip code={code} />
        <span className="text-xs text-gray-400">{list.length} 次就诊</span>
      </div>

      <ol className="divide-y divide-gray-50">
        {shown.map((r) => {
          const brief = conciseBrief(r.diagnosisBrief, r.ocrText);
          return (
            <li key={r.id} className="px-4 py-3">
              <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span className="text-xs tabular-nums text-gray-500">
                  {shortDate(r.visitDate)}
                </span>
                <span className="text-sm text-gray-800">{r.department ?? '未记录科室'}</span>
                {duplicateRecordIds.has(r.id) ? (
                  <span className="rounded bg-amber-50 px-1.5 py-0.5 text-xs text-amber-800">
                    重复检查
                  </span>
                ) : null}
              </div>
              {brief ? (
                <p className="mt-1 text-xs leading-relaxed text-gray-600">{brief}</p>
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
          );
        })}
      </ol>

      {rest > 0 ? (
        <button
          type="button"
          onClick={() => setOpen((v) => !v)}
          className="flex h-10 w-full items-center justify-center gap-1 rounded-b-xl border-t border-gray-100 text-xs text-gray-500 hover:bg-gray-50 hover:text-brand-700"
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


function HospitalChip({ code }: { code: string }) {
  const name = hospitalName(code);
  const tone = HOSPITAL_TONE[code] ?? TONE_FALLBACK;
  return (
    <span
      title={name}
      className={
        'inline-block max-w-full break-words rounded border px-1.5 py-0.5 align-middle text-xs ' +
        tone.badge
      }
    >
      {name}
    </span>
  );
}

function monthDay(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function conciseBrief(brief: string | null, ocrText: string | null): string | null {
  const rawBrief = brief?.trim();
  if (!rawBrief) return null;

  const normBrief = rawBrief.replace(/\s+/g, ' ');
  const normOcr = (ocrText ?? '').replace(/\s+/g, ' ').trim();
  const duplicatesOcr =
    normOcr.length > 0 &&
    (normBrief === normOcr || (normBrief.length > 40 && normOcr.startsWith(normBrief)));

  if (!duplicatesOcr) return rawBrief;

  const firstLine = rawBrief.split(/\r?\n/)[0]?.replace(/\s+/g, ' ').trim() || normBrief;
  const firstSentence = firstLine.split(/[。！？；]/)[0]?.trim() || firstLine;
  const summary = firstSentence.slice(0, 60).trimEnd();
  return summary.length < normOcr.length ? `${summary}…` : summary;
}

function PrivacyNote() {
  return (
    <div className="rounded-xl bg-gray-100 p-4">
      <p className="text-xs leading-relaxed text-gray-600">
        <strong className="font-medium text-gray-800">这些数据在哪儿：</strong>
        文本病历原文只存在你这台设备的浏览器里；拍照/语音识别是例外，操作前会单独提示并先脱敏。
        上传到服务端的只有脱敏后的摘要，我们的数据库里连存原文的字段都没有。
      </p>
    </div>
  );
}
