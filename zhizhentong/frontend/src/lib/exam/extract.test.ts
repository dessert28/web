/* ------------------------------------------------------------------
 * 上传草稿抽取的测试
 *
 * 这里测的是「患者看到的草稿」：它必须来自脱敏文本、必须压缩空白、
 * 必须如实反映"抽到了什么/没抽到什么"。
 *
 * 不测医学准确性 —— 这是规则匹配，不是医学 NLP。
 * 测的是**边界是否诚实**：抽不到就返回空，而不是编一条给患者。
 * ------------------------------------------------------------------ */

import { describe, expect, it } from 'vitest';
import { BRIEF_LIMIT, detectUploadMetaConflict, extractDraft } from './extract';
import type { HospitalCatalogEntry } from '../api';

const RAW = `患者：张伟，身份证 110101199003071234，手机 13812345678。
主诉：血糖控制不佳三个月。
空腹血糖 8.4 mmol/L。`;

describe('extractDraft：摘要', () => {
  it('摘要来自脱敏文本，不带证件号与手机号', () => {
    const d = extractDraft(RAW);

    expect(d.diagnosisBrief).toContain('血糖');
    expect(d.diagnosisBrief, '身份证泄漏').not.toContain('110101199003071234');
    expect(d.diagnosisBrief, '手机号泄漏').not.toContain('13812345678');
  });

  it('换行与连续空白被压成单个空格', () => {
    const d = extractDraft('主诉：\n\n血糖\n控制不佳');
    expect(d.diagnosisBrief).toBe('主诉： 血糖 控制不佳');
    expect(d.diagnosisBrief).not.toContain('\n');
  });

  it('超长文本截到上限，不会把整份病历塞进摘要', () => {
    const d = extractDraft('糖'.repeat(500));
    expect(d.diagnosisBrief).toHaveLength(BRIEF_LIMIT);
  });

  it('空文本返回空摘要，不编造内容', () => {
    const d = extractDraft('   ');
    expect(d.diagnosisBrief).toBe('');
  });

  it('调用方传入已脱敏文本时直接复用，保证与提交文本同源', () => {
    const d = extractDraft('一段没被用到的原文', {
      redactedText: '主诉：复查血糖',
    });
    expect(d.diagnosisBrief).toBe('主诉：复查血糖');
  });
});

describe('extractDraft：检查项目', () => {
  it('检查单复用 parseExamOrder 的词典结果', () => {
    const d = extractDraft('检查项目：\n胸部 CT 平扫\n血常规', { kind: 'examOrder' });

    const names = d.examItems.map((i) => i.name);
    // 词典命中后返回标准名（原文保留在 evidence 里）——归一化对展示是有意的收窄
    expect(names).toContain('胸部CT');
    expect(names).toContain('血常规');

    // 归站正确：影像 → EXAM，抽血 → LAB
    expect(d.examItems.find((i) => i.name === '胸部CT')?.placeType).toBe('EXAM');
    expect(d.examItems.find((i) => i.name === '血常规')?.placeType).toBe('LAB');
  });

  it('既往病历不解析检查项目：化验结果是"发生过的事"，不是"要去做的事"', () => {
    const d = extractDraft('空腹血糖 8.4 mmol/L', { kind: 'record' });

    expect(d.examItems).toEqual([]);
    // 摘要照常抽：这次就诊的医疗内容仍然要展示
    expect(d.diagnosisBrief).toContain('血糖');
  });

  it('抽不到时返回空数组，不假装解析成功', () => {
    const d = extractDraft('遵医嘱复查，不适随诊', { kind: 'examOrder' });

    expect(d.examItems).toEqual([]);
    expect(d.diagnosisBrief).toContain('遵医嘱');
  });

  it('默认类型是 record，不需要调用方每次都传', () => {
    const d = extractDraft('血常规');
    expect(d.kind).toBe('record');
    expect(d.examItems).toEqual([]);
  });
});

const HOSPITALS: HospitalCatalogEntry[] = [
  {
    code: 'Z2-JFL',
    name: '浙江大学医学院附属第二医院（解放路院区）（演示）',
    departments: ['内分泌科', '心血管内科', '临床心理科'],
  },
  {
    code: 'Z2-BJ',
    name: '浙江大学医学院附属第二医院（滨江院区）（演示）',
    departments: ['内分泌科', '呼吸内科'],
  },
];

describe('extractDraft & detectUploadMetaConflict：院区与科室核对', () => {
  it('从脱敏文本的显式「医院：」「科室：」标签抽取院区和科室', () => {
    const d = extractDraft('医院：浙大二院（滨江院区） 科室：内分泌科\n主诉：复查血糖');
    expect(d.detectedHospital).toBe('浙大二院（滨江院区）');
    expect(d.detectedDepartment).toBe('内分泌科');
  });

  it('支持分开写的「医院：」与「院区：」标签，且只读 redactedText', () => {
    const d = extractDraft('医院：未脱敏医院 科室：心内科', {
      redactedText: '医院：浙江大学医学院附属第二医院  院区：滨江院区\n科室：内分泌科',
    });
    expect(d.detectedHospital).toBe('浙江大学医学院附属第二医院（滨江院区）');
    expect(d.detectedDepartment).toBe('内分泌科');
  });

  it('标签后为空值或只有下一个标签时返回 null', () => {
    const d = extractDraft('医院：\n科室：   ');
    expect(d.detectedHospital).toBeNull();
    expect(d.detectedDepartment).toBeNull();

    const d2 = extractDraft('医院： 科室：内分泌科');
    expect(d2.detectedHospital).toBeNull();
    expect(d2.detectedDepartment).toBe('内分泌科');
  });

  it('正文院区与科室均与当前选择冲突时返回两项修正建议', () => {
    const d = extractDraft('医院：浙大二院（滨江院区） 科室：内分泌科\n空腹血糖 7.8 mmol/L');
    const conflict = detectUploadMetaConflict(
      d,
      { hospitalCode: 'Z2-JFL', department: '临床心理科' },
      HOSPITALS,
    );
    expect(conflict).toEqual({
      suggestedHospitalCode: 'Z2-BJ',
      suggestedHospitalName: '浙江大学医学院附属第二医院（滨江院区）（演示）',
      suggestedDepartment: '内分泌科',
      detectedHospital: '浙大二院（滨江院区）',
      detectedDepartment: '内分泌科',
    });
  });

  it('支持仅凭院区关键词（如 滨江 / 解放路）或全名子串匹配目录', () => {
    const bj = extractDraft('院区：滨江\n科室：内分泌科');
    expect(
      detectUploadMetaConflict(bj, { hospitalCode: 'Z2-JFL', department: '内分泌科' }, HOSPITALS),
    ).toMatchObject({
      suggestedHospitalCode: 'Z2-BJ',
      suggestedDepartment: null,
    });

    const jfl = extractDraft('医院：浙江大学医学院附属第二医院（解放路院区）\n科室：内分泌科');
    expect(
      detectUploadMetaConflict(jfl, { hospitalCode: 'Z2-BJ', department: '内分泌科' }, HOSPITALS),
    ).toMatchObject({
      suggestedHospitalCode: 'Z2-JFL',
      suggestedDepartment: null,
    });
  });

  it('院区一致、仅科室不同（含未填写科室）时仅提示科室', () => {
    const d = extractDraft('医院：浙大二院（滨江院区） 科室：内分泌科');
    expect(
      detectUploadMetaConflict(d, { hospitalCode: 'Z2-BJ', department: '' }, HOSPITALS),
    ).toEqual({
      suggestedHospitalCode: null,
      suggestedHospitalName: null,
      suggestedDepartment: '内分泌科',
      detectedHospital: '浙大二院（滨江院区）',
      detectedDepartment: '内分泌科',
    });
  });

  it('院区与科室均一致时返回 null', () => {
    const d = extractDraft('医院：浙大二院（滨江院区） 科室：内分泌科');
    expect(
      detectUploadMetaConflict(d, { hospitalCode: 'Z2-BJ', department: '内分泌科' }, HOSPITALS),
    ).toBeNull();
  });

  it('院区无法唯一区分或不在目录中时不误报院区冲突', () => {
    const ambiguous = extractDraft('医院：浙江大学医学院附属第二医院\n科室：内分泌科');
    expect(
      detectUploadMetaConflict(ambiguous, { hospitalCode: 'Z2-JFL', department: '内分泌科' }, HOSPITALS),
    ).toBeNull();

    const unknown = extractDraft('医院：某社区卫生服务中心\n科室：全科');
    expect(
      detectUploadMetaConflict(unknown, { hospitalCode: 'Z2-JFL', department: '全科' }, HOSPITALS),
    ).toBeNull();
  });
});
