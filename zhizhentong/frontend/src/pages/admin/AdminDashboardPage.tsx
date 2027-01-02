/* ------------------------------------------------------------------
 * 管理概览 —— 后台的"一屏看全"
 *
 * ============ 布局为什么是"数字 + 三张图" ============
 *
 * 管理员进后台的第一件事不是操作，而是判断"今天有没有异常"。
 * 所以最上面放四个可数的数字（人、院区、预约、病历），下面才放趋势。
 * 图表全部只回答一个问题，不做成可切换的多功能面板 ——
 * 答辩时一屏能讲完，真实使用中也不用点了才看得见。
 *
 * ============ 四个请求分别容错 ============
 *
 * 统计接口走同一条链路，但任何一个挂掉都只影响自己那一块：
 * 概览数字拿不到时图表照样能看，反之亦然。如果共用一个 error 状态，
 * 一个 500 会让整页变成一条红字，管理员会以为整个后台坏了。
 *
 * ============ 院区口径 ============
 *
 * 顶部下拉可以切"全部院区 / 某个院区"。平台管理员看全部；院区管理员
 * 只能看到自己被绑定的院区（下拉数据来自 `/api/admin/hospitals`，
 * 越权参数后端返回 403）。切到单院区时，预约/病历/院内地点按该院区算，
 * 而用户与公告仍是全院口径 —— 这两类数据没有院区归属，界面上必须写出来。
 *
 * ============ 配色 ============
 *
 * 颜色全部从 CSS 变量读取（浅色/深色各有一套值），并在主题切换时按
 * resolvedTheme 重算图表 option。主色用 --brand-700，次要图形用
 * --brand-500，点缀用 --accent，网格与文字用 --gray-200/400/500。
 * 饼图最多四类颜色（品牌深 + 品牌浅 + 暖赭 + 灰），同时配直接标注、
 * 图例文字与明细表，不靠颜色单独传达类别。
 * ------------------------------------------------------------------ */

import { useEffect, useMemo, useState } from 'react';
import * as echarts from 'echarts';
import type { EChartsOption } from 'echarts';
import { AdminShell, adminFieldClass } from '../../components/admin/AdminShell';
import { Chart } from '../../components/admin/Chart';
import { useUiPrefs } from '../../hooks/ui-prefs';
import { Callout } from '../../components/ui/Callout';
import { Card } from '../../components/ui/Card';
import { SectionTitle } from '../../components/ui/SectionTitle';
import { Stat } from '../../components/ui/Stat';
import {
  failureMessage,
  getAdminOverview,
  getBookingTrend,
  getDepartmentStats,
  getRoleStats,
  listAdminHospitals,
  roleLabel,
  type AdminHospital,
  type AdminStatsOverview,
  type StatPoint,
  type TrendPoint,
} from '../../lib/api';
import { getMedicineStats, type MedicineStats } from '../../lib/api-admin';

type Rgb = [number, number, number];

interface ChartPalette {
  brand700: string;
  brand500: string;
  gray200: string;
  gray400: string;
  gray500: string;
  gray700: string;
  surface: string;
  /** 饼图固定四类颜色：品牌深、品牌浅、暖赭、灰 */
  roleSeries: string[];
  /** 趋势面积渐变要加透明度，单独保留三元组 */
  brand700Rgb: Rgb;
}

/**
 * 读 CSS 变量。index.css 里变量是 "R G B" 三元组（如 `15 91 84`），
 * 也兼容未来写成 rgb(...) 的情况。无 DOM 时退回给定值。
 */
function readCssRgb(name: string, fallback: Rgb): Rgb {
  if (typeof document === 'undefined') return fallback;
  const raw = getComputedStyle(document.documentElement).getPropertyValue(name).trim();
  const parts = raw.match(/\d+(?:\.\d+)?/g);
  if (!parts || parts.length < 3) return fallback;
  const [r, g, b] = parts.slice(0, 3).map(Number);
  if (r === undefined || g === undefined || b === undefined) return fallback;
  if (![r, g, b].every(Number.isFinite)) return fallback;
  return [r, g, b];
}

function cssRgb([r, g, b]: Rgb, alpha?: number): string {
  return alpha === undefined ? `rgb(${r}, ${g}, ${b})` : `rgba(${r}, ${g}, ${b}, ${alpha})`;
}

function readChartPalette(theme: 'light' | 'dark'): ChartPalette {
  const dark = theme === 'dark';
  const brand700 = readCssRgb('--brand-700', dark ? [94, 234, 212] : [15, 91, 84]);
  const brand500 = readCssRgb('--brand-500', dark ? [45, 212, 191] : [26, 154, 142]);
  const accent = readCssRgb('--accent', dark ? [224, 138, 95] : [176, 81, 46]);
  const gray200 = readCssRgb('--gray-200', dark ? [38, 58, 54] : [229, 231, 235]);
  const gray400 = readCssRgb('--gray-400', dark ? [168, 184, 179] : [107, 114, 128]);
  const gray500 = readCssRgb('--gray-500', dark ? [190, 204, 199] : [87, 96, 110]);
  const gray700 = readCssRgb('--gray-700', dark ? [222, 232, 229] : [55, 65, 81]);
  const surface = readCssRgb('--surface', dark ? [22, 38, 35] : [255, 255, 255]);

  return {
    brand700: cssRgb(brand700),
    brand500: cssRgb(brand500),
    gray200: cssRgb(gray200),
    gray400: cssRgb(gray400),
    gray500: cssRgb(gray500),
    gray700: cssRgb(gray700),
    surface: cssRgb(surface),
    roleSeries: [cssRgb(brand700), cssRgb(brand500), cssRgb(accent), cssRgb(gray400)],
    brand700Rgb: brand700,
  };
}

/** '2026-11-08' → '11-08'。x 轴只要日，年份放进 tooltip 反而占地方 */
function shortDate(iso: string): string {
  return iso.length >= 10 ? iso.slice(5, 10) : iso;
}

export default function AdminDashboardPage() {
  const { resolvedTheme } = useUiPrefs();
  const palette = useMemo(() => readChartPalette(resolvedTheme), [resolvedTheme]);

  const [overview, setOverview] = useState<AdminStatsOverview | null>(null);
  const [trend, setTrend] = useState<TrendPoint[]>([]);
  const [departments, setDepartments] = useState<StatPoint[]>([]);
  const [roles, setRoles] = useState<StatPoint[]>([]);
  const [medicineStats, setMedicineStats] = useState<MedicineStats | null>(null);

  const [overviewError, setOverviewError] = useState<string | null>(null);
  const [trendError, setTrendError] = useState<string | null>(null);
  const [departmentError, setDepartmentError] = useState<string | null>(null);
  const [roleError, setRoleError] = useState<string | null>(null);
  const [medicineError, setMedicineError] = useState<string | null>(null);

  const [loading, setLoading] = useState(true);
  /** 切换院区时的"后台刷新"标记：与首次 loading 分开，免得图表先被"载入中"顶掉再画回来 */
  const [refreshing, setRefreshing] = useState(false);

  /**
   * 统计范围。空串 = 全部院区汇总。
   *
   * 院区范围由后端 `sys_admin_hospital` 绑定决定：无绑定的平台管理员看全部，
   * 有绑定的院区管理员只能看自己的院区（越权请求 403）。这个下拉只是
   * 展示口径；真正的边界在后端 Service。
   */
  const [scope, setScope] = useState('');
  const [hospitals, setHospitals] = useState<AdminHospital[]>([]);

  // 院区列表只用来填下拉。失败就静默降级成"只有全部院区一个选项"，
  // 不能因为下拉数据拿不到就让整页统计也出不来。
  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await listAdminHospitals({ size: 50 });
      if (!alive || !r.ok) return;
      setHospitals(r.data.records);
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    // alive 防的是 StrictMode 下卸载后 setState（第二个 mount 会重新发一遍请求）
    let alive = true;
    // 既是首次加载也是切院区：首次才显示"载入中"，之后只显示"更新中"
    setRefreshing(true);

    void (async () => {
      const [ov, tr, dp, ro, md] = await Promise.all([
        getAdminOverview(scope || undefined),
        getBookingTrend(14, scope || undefined),
        getDepartmentStats(scope || undefined),
        getRoleStats(),
        getMedicineStats(scope || undefined),
      ]);
      if (!alive) return;

      // 切院区前先清掉上一轮的错误：否则新数据已经成功，红条还挂在那里
      setOverviewError(null);
      setTrendError(null);
      setDepartmentError(null);
      setRoleError(null);
      setMedicineError(null);

      if (ov.ok) setOverview(ov.data);
      else setOverviewError(failureMessage(ov.failure));

      if (tr.ok) setTrend(tr.data);
      else setTrendError(failureMessage(tr.failure));

      if (dp.ok) setDepartments(dp.data);
      else setDepartmentError(failureMessage(dp.failure));

      if (ro.ok) setRoles(ro.data);
      else setRoleError(failureMessage(ro.failure));

      if (md.ok) setMedicineStats(md.data);
      else setMedicineError(failureMessage(md.failure));

      setLoading(false);
      setRefreshing(false);
    })();

    return () => {
      alive = false;
    };
  }, [scope]);

  const trendOption = useMemo<EChartsOption>(
    () => ({
      grid: { left: 8, right: 12, top: 16, bottom: 4, containLabel: true },
      tooltip: {
        trigger: 'axis',
        backgroundColor: palette.surface,
        borderColor: palette.gray200,
        textStyle: { color: palette.gray700 },
      },
      xAxis: {
        type: 'category',
        data: trend.map((p) => shortDate(p.date)),
        axisLine: { lineStyle: { color: palette.gray200 } },
        axisTick: { show: false },
        axisLabel: { color: palette.gray400, fontSize: 12 },
      },
      yAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: palette.gray200 } },
        axisLabel: { color: palette.gray400, fontSize: 12 },
      },
      series: [
        {
          name: '预约数',
          type: 'line',
          smooth: true,
          symbolSize: 5,
          data: trend.map((p) => p.count),
          lineStyle: { width: 2, color: palette.brand700 },
          itemStyle: { color: palette.brand700 },
          // 渐变而不是平涂：线上方的面积越大，视觉重量越强，
          // 但底部必须透明，否则会和下一条网格线切出一道硬边
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: cssRgb(palette.brand700Rgb, 0.22) },
              { offset: 1, color: cssRgb(palette.brand700Rgb, 0) },
            ]),
          },
        },
      ],
    }),
    [trend, palette],
  );

  const departmentOption = useMemo<EChartsOption>(() => {
    // 只取前 8：更多科室会把条形压到 10px 以下，名字和数字都挤不下
    const top = [...departments].sort((a, b) => b.value - a.value).slice(0, 8);
    return {
      grid: { left: 8, right: 32, top: 8, bottom: 4, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: palette.surface,
        borderColor: palette.gray200,
        textStyle: { color: palette.gray700 },
      },
      xAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: palette.gray200 } },
        axisLabel: { color: palette.gray400, fontSize: 12 },
      },
      yAxis: {
        type: 'category',
        data: top.map((p) => p.name),
        // inverse：ECharts 默认把第一项画在最下面，倒过来才是"最大的在最上面"
        inverse: true,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: palette.gray500, fontSize: 12 },
      },
      series: [
        {
          name: '预约数',
          type: 'bar',
          data: top.map((p) => p.value),
          barMaxWidth: 16,
          itemStyle: { color: palette.brand500, borderRadius: [0, 4, 4, 0] },
          label: { show: true, position: 'right', color: palette.gray500, fontSize: 12 },
        },
      ],
    };
  }, [departments, palette]);

  const roleOption = useMemo<EChartsOption>(
    () => ({
      tooltip: {
        trigger: 'item',
        backgroundColor: palette.surface,
        borderColor: palette.gray200,
        textStyle: { color: palette.gray700 },
      },
      legend: {
        bottom: 0,
        icon: 'circle',
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { color: palette.gray500, fontSize: 12 },
      },
      series: [
        {
          name: '角色',
          type: 'pie',
          radius: ['40%', '62%'],
          center: ['50%', '46%'],
          avoidLabelOverlap: true,
          itemStyle: { borderColor: palette.surface, borderWidth: 2 },
          label: {
            show: true,
            position: 'outside',
            formatter: '{b}',
            color: palette.gray500,
            fontSize: 12,
          },
          labelLine: {
            length: 6,
            length2: 6,
            lineStyle: { color: palette.gray400 },
          },
          data: roles.map((r, i) => ({
            // name 用中文：图例上出现 PATIENT 对答辩观众没有信息量
            name: roleLabel(r.name),
            value: r.value,
            itemStyle: {
              color:
                palette.roleSeries[i % palette.roleSeries.length] ?? palette.gray400,
            },
          })),
        },
      ],
    }),
    [roles, palette],
  );

  const medicineTopOption = useMemo<EChartsOption>(() => {
    const top = medicineStats?.topUsed ?? [];
    return {
      grid: { left: 8, right: 36, top: 8, bottom: 4, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow' },
        backgroundColor: palette.surface,
        borderColor: palette.gray200,
        textStyle: { color: palette.gray700 },
      },
      xAxis: {
        type: 'value',
        minInterval: 1,
        splitLine: { lineStyle: { color: palette.gray200 } },
        axisLabel: { color: palette.gray400, fontSize: 12 },
      },
      yAxis: {
        type: 'category',
        data: top.map((p) => p.name),
        inverse: true,
        axisLine: { show: false },
        axisTick: { show: false },
        axisLabel: { color: palette.gray500, fontSize: 12 },
      },
      series: [
        {
          name: '使用次数',
          type: 'bar',
          data: top.map((p) => p.usageCount),
          barMaxWidth: 16,
          itemStyle: { color: palette.brand500, borderRadius: [0, 4, 4, 0] },
          label: { show: true, position: 'right', color: palette.gray500, fontSize: 12 },
        },
      ],
    };
  }, [medicineStats, palette]);

  const medicineCategoryOption = useMemo<EChartsOption>(() => {
    const categories = medicineStats?.categories ?? [];
    return {
      tooltip: {
        trigger: 'item',
        backgroundColor: palette.surface,
        borderColor: palette.gray200,
        textStyle: { color: palette.gray700 },
      },
      legend: {
        bottom: 0,
        icon: 'circle',
        itemWidth: 10,
        itemHeight: 10,
        textStyle: { color: palette.gray500, fontSize: 12 },
      },
      series: [
        {
          name: '药品分类',
          type: 'pie',
          radius: ['40%', '62%'],
          center: ['50%', '46%'],
          itemStyle: { borderColor: palette.surface, borderWidth: 2 },
          label: { show: false },
          data: categories.map((c, i) => ({
            name: c.name,
            value: c.value,
            itemStyle: {
              color: palette.roleSeries[i % palette.roleSeries.length] ?? palette.gray400,
            },
          })),
        },
      ],
    };
  }, [medicineStats, palette]);

  const trendTotal = useMemo(
    () => trend.reduce((sum, p) => sum + p.count, 0),
    [trend],
  );
  const roleTotal = useMemo(
    () => roles.reduce((sum, r) => sum + r.value, 0),
    [roles],
  );
  const roleRows = useMemo(
    () =>
      roles.map((r, i) => ({
        name: r.name,
        label: roleLabel(r.name),
        value: r.value,
        percent: roleTotal > 0 ? Math.round((r.value / roleTotal) * 1000) / 10 : 0,
        color: palette.roleSeries[i % palette.roleSeries.length] ?? palette.gray400,
      })),
    [roles, roleTotal, palette],
  );

  const scopeName = scope
    ? hospitals.find((h) => h.hospitalCode === scope)?.name ?? scope
    : null;

  /**
   * 用户与公告没有院区归属，筛了单院区它们仍是全院数字。
   * 这里必须当场标出来，否则"这个院区有 5 个患者"会被当成事实读走。
   */
  const patientHint = overview
    ? `患者 ${overview.patientCount} · 医生 ${overview.doctorCount} · 管理员 ${overview.adminCount}${
        scope ? '（全院）' : ''
      }`
    : '按角色拆分';

  return (
    <AdminShell
      title="管理概览"
      subtitle={
        scopeName
          ? `${scopeName} · 单院区视角`
          : '全部院区汇总 · 今天院内有多少预约、大家都在看什么科'
      }
    >
      <Card className="mb-3">
        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="stats-scope" className="text-2xs font-medium text-gray-500">
            统计范围
          </label>
          <select
            id="stats-scope"
            value={scope}
            onChange={(e) => setScope(e.target.value)}
            className={`${adminFieldClass} max-w-[240px]`}
          >
            <option value="">全部院区（汇总）</option>
            {hospitals.map((h) => (
              <option key={h.hospitalCode} value={h.hospitalCode}>
                {h.name} · {h.hospitalCode}
              </option>
            ))}
          </select>
          {refreshing && !loading ? (
            <span className="text-2xs text-gray-400">更新中…</span>
          ) : null}
        </div>
        <p className="mt-2 text-2xs leading-relaxed text-gray-400">
          {scope
            ? '预约、病历、院内地点按该院区统计；用户与公告没有院区归属，仍为全院口径。'
            : '当前是全院汇总，下面每个数字都是各院区相加的结果。'}
        </p>
      </Card>

      {overviewError ? (
        <Callout tone="alert" dense title="统计数字没取到" className="mb-3">
          {overviewError}
        </Callout>
      ) : null}

      <div className="grid grid-cols-2 gap-2 md:grid-cols-4 md:gap-3">
        <Stat label="用户总数" value={overview ? overview.userCount : '—'} hint={patientHint} />
        <Stat
          label="院区数"
          value={overview ? overview.hospitalCount : '—'}
          hint={overview ? `院内地点 ${overview.placeCount} 个` : '已接入的院区'}
        />
        <Stat
          label="预约总数"
          value={overview ? overview.bookingCount : '—'}
          hint={overview ? `今日新增 ${overview.todayBookingCount}` : '历史累计'}
        />
        <Stat
          label="病历总数"
          value={overview ? overview.recordCount : '—'}
          hint={overview ? `公告 ${overview.noticeCount} 条` : '患者上传与院内同步'}
        />
      </div>

      {/*
        桌面两列、手机单列。
        趋势图和科室分布是"同一层的两个问题"，并排才能一眼对上——
        哪一天预约多、那天主要看的什么科。竖着排要来回滚，等于逼人记数字。
      */}
      <div className="mt-3 grid gap-3 md:grid-cols-2">
        <Card>
          <SectionTitle count={trend.length ? `${trend.length} 天` : undefined}>
            近 14 天预约趋势
          </SectionTitle>
          {trendError ? (
            <Callout tone="neutral" dense>
              {trendError}
            </Callout>
          ) : loading ? (
            <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
          ) : trend.length === 0 ? (
            <div className="py-12 text-center text-xs text-gray-400">这 14 天还没有预约记录</div>
          ) : (
            <Chart
              option={trendOption}
              height={220}
              ariaLabel={`近 ${trend.length} 天预约趋势折线图，共 ${trendTotal} 次预约`}
            />
          )}
        </Card>

        <Card>
          <SectionTitle count={departments.length ? `共 ${departments.length} 个科室` : undefined}>
            科室分布 Top8
          </SectionTitle>
          {departmentError ? (
            <Callout tone="neutral" dense>
              {departmentError}
            </Callout>
          ) : loading ? (
            <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
          ) : departments.length === 0 ? (
            <div className="py-12 text-center text-xs text-gray-400">还没有科室维度的预约数据</div>
          ) : (
            <Chart
              option={departmentOption}
              height={Math.max(160, Math.min(8, departments.length) * 32 + 24)}
              ariaLabel={`科室预约量前 ${Math.min(8, departments.length)} 名条形图`}
            />
          )}
        </Card>
      </div>

      <Card className="mt-3">
        <SectionTitle
          count={
            medicineStats
              ? `共 ${medicineStats.totalKinds} 种 · 库存 ${medicineStats.totalStock} · 使用 ${medicineStats.totalUsage}`
              : undefined
          }
        >
          药品数据
        </SectionTitle>
        {scope ? (
          <p className="mb-1 text-2xs text-gray-400">
            药品统计按上方所选院区筛选，切换院区会同步更新
          </p>
        ) : null}
        {medicineError ? (
          <Callout tone="neutral" dense title="药品统计没取到">
            {medicineError}
          </Callout>
        ) : loading ? (
          <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
        ) : !medicineStats ||
          (medicineStats.topUsed.length === 0 && medicineStats.categories.length === 0) ? (
          <div className="py-12 text-center text-xs text-gray-400">
            还没有药品数据，可在「药品数据」页维护
          </div>
        ) : (
          <div className="grid gap-4 md:grid-cols-2">
            <div>
              <SectionTitle as="h3" emphasis={false}>
                药品使用 Top5
              </SectionTitle>
              {medicineStats.topUsed.length === 0 ? (
                <div className="py-10 text-center text-xs text-gray-400">还没有药品使用记录</div>
              ) : (
                <Chart
                  option={medicineTopOption}
                  height={220}
                  ariaLabel={`药品使用 Top ${medicineStats.topUsed.length} 条形图`}
                />
              )}
            </div>
            <div>
              <SectionTitle as="h3" emphasis={false}>
                药品分类分布
              </SectionTitle>
              {medicineStats.categories.length === 0 ? (
                <div className="py-10 text-center text-xs text-gray-400">还没有药品分类数据</div>
              ) : (
                <Chart option={medicineCategoryOption} height={220} ariaLabel="药品分类分布环形图" />
              )}
            </div>
          </div>
        )}
      </Card>

      <Card className="mt-3">
        <SectionTitle>用户角色分布</SectionTitle>
        {scope ? (
          <p className="mb-1 text-2xs text-gray-400">
            用户不归属院区，此图为全院口径，不随上方筛选变化
          </p>
        ) : null}
        {roleError ? (
          <Callout tone="neutral" dense>
            {roleError}
          </Callout>
        ) : loading ? (
          <div className="py-12 text-center text-xs text-gray-400">载入中…</div>
        ) : roles.length === 0 ? (
          <div className="py-12 text-center text-xs text-gray-400">还没有用户数据</div>
        ) : (
          /*
            宽屏时饼图靠左、明细表和口径说明靠右：一张环形图独占 1152px
            会显得很空，而右边正好放得下"每个角色多少人、占多少"以及
            "这些数字是怎么算的"。窄屏保持上下排。
          */
          <div className="md:flex md:items-start md:gap-8">
            <div className="md:w-80 md:shrink-0">
              <Chart
                option={roleOption}
                height={260}
                ariaLabel={`用户角色分布环形图，共 ${roleTotal} 人：${roleRows
                  .map((r) => `${r.label} ${r.value} 人（${r.percent}%）`)
                  .join('，')}`}
              />
              <p className="mt-1 text-center text-2xs text-gray-400">
                图例色：深青绿、浅青绿、暖赭、灰，仅用于区分角色类别
              </p>
            </div>
            <div className="mt-3 md:mt-0 md:flex-1">
              <table className="w-full text-xs">
                <caption className="sr-only">用户角色分布明细</caption>
                <thead>
                  <tr className="border-b border-gray-200 text-left text-2xs text-gray-500">
                    <th scope="col" className="pb-1 font-medium">
                      角色
                    </th>
                    <th scope="col" className="pb-1 text-right font-medium">
                      人数
                    </th>
                    <th scope="col" className="pb-1 text-right font-medium">
                      占比
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {roleRows.map((row) => (
                    <tr key={row.name} className="border-b border-gray-100 last:border-b-0">
                      <td className="py-1.5">
                        <span className="flex items-center gap-2 text-gray-700">
                          <span
                            aria-hidden="true"
                            className="inline-block h-2.5 w-2.5 shrink-0 rounded-full"
                            style={{ backgroundColor: row.color }}
                          />
                          {row.label}
                        </span>
                      </td>
                      <td className="py-1.5 text-right tabular-nums text-gray-700">
                        {row.value}
                      </td>
                      <td className="py-1.5 text-right tabular-nums text-gray-500">
                        {row.percent}%
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="mt-3 space-y-1.5 text-2xs leading-relaxed text-gray-400">
                <p>
                  角色数字来自 <span className="text-gray-500">sys_user</span> 全表计数，
                  已排除逻辑删除的账号。
                </p>
                <p>医生与管理员目前是平台级角色，没有归属院区，因此不受院区筛选影响。</p>
                <p>患者数只统计 role=PATIENT，不含已禁用账号之外的其它状态。</p>
              </div>
            </div>
          </div>
        )}
      </Card>
    </AdminShell>
  );
}
