/* ------------------------------------------------------------------
 * 演示数据集提示条 —— 统一说明，替代每条医院/医生名后面重复的「（演示）」
 * ------------------------------------------------------------------ */

export function DemoDataBanner() {
  return (
    <div
      role="note"
      className="no-print border-b border-alert-line bg-alert-soft px-4 py-1.5 text-center text-2xs leading-relaxed text-alert"
    >
      当前为演示数据集，医院 / 医生 / 记录均为模拟，不会上传真实信息。
    </div>
  );
}

export default DemoDataBanner;
