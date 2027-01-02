/* ------------------------------------------------------------------
 * 隐私边界徽标 —— 把产品最重要的一条承诺放到患者看得见的地方
 *
 * README 里写了「病历原文不出设备、发送前脱敏、不做诊断」，
 * 但患者不会读 README。这三句话做成一条轻量徽标带，
 * 不抢今天待办的注意力，又在首次打开时就建立信任。
 * ------------------------------------------------------------------ */

import { LockIcon, SheetIcon, ChatIcon } from '../ui/icons';

const ITEMS = [
  { Icon: LockIcon, text: '文本病历原文留在本机' },
  { Icon: ChatIcon, text: '发送前先脱敏' },
  { Icon: SheetIcon, text: '只提示，不下诊断' },
] as const;

export function TrustStrip() {
  return (
    <section
      aria-label="隐私与安全边界"
      className="flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-xl border border-dashed border-brand-200 bg-brand-50/40 px-3 py-2"
    >
      <span className="flex items-center gap-1.5 text-2xs font-bold uppercase tracking-[0.14em] text-brand-700">
        <LockIcon size={13} />
        隐私边界
      </span>
      {ITEMS.map(({ Icon, text }, i) => (
        <span key={text} className="flex items-center gap-1.5 text-2xs text-gray-600 sm:text-xs">
          {i > 0 ? <span aria-hidden="true" className="h-1 w-1 rounded-full bg-brand-300" /> : null}
          <Icon size={12} className="shrink-0 text-brand-700" />
          {text}
        </span>
      ))}
      <details className="relative ml-auto text-2xs text-gray-600">
        <summary
          aria-label="隐私边界说明"
          className="flex h-7 w-7 cursor-pointer list-none items-center justify-center rounded-full border border-brand-200 bg-surface font-bold text-brand-700 marker:content-none"
        >
          ?
        </summary>
        <p className="absolute right-0 top-8 z-10 w-72 rounded-xl border border-gray-200 bg-surface p-3 text-xs leading-relaxed text-gray-700 shadow-lift">
          文本病历原文默认留在本机；拍照识别与语音识别会把必要内容发给模型服务，
          操作前会单独提示并先脱敏。我们不做诊断，也不替你决定停药或用药。
        </p>
      </details>
    </section>
  );
}

export default TrustStrip;
