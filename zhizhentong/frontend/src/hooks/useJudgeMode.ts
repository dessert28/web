/* ------------------------------------------------------------------
 * 评审模式判定 —— 患者界面默认收起评审/开发工具
 *
 * 演示导览、模型设置、自检分数、匹配百分比对日常患者是噪音；
 * 评审现场需要它们作为证据。统一约定：URL 带 `?judge=1`
 * （或 `?judge=true`）进入评审模式，不在患者界面上显式暴露开关。
 * ------------------------------------------------------------------ */

import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';

const INTRO_SEEN_KEY = 'zhidao:intro-seen';

export function isJudgeSearch(search: string): boolean {
  const value = new URLSearchParams(search).get('judge');
  return value === '1' || value === 'true';
}

export function useJudgeMode(): boolean {
  const { search } = useLocation();
  return isJudgeSearch(search);
}

/**
 * 首次访问展示完整叙事（隐私边界 + 三段旅程），之后日常模式收起。
 * 评审模式（?judge=1）始终展开。
 */
export function useIntroVisibility(): { show: boolean; markSeen: () => void } {
  const judge = useJudgeMode();
  // 首帧决定是否展示；写入 localStorage 放在 effect，且不改变本次会话的展示状态，
  // 这样 StrictMode 重复执行 effect 也不会把首次访问的叙事闪掉。
  const [wasSeen] = useState(() => {
    try {
      return localStorage.getItem(INTRO_SEEN_KEY) === '1';
    } catch {
      return false;
    }
  });
  const [dismissed, setDismissed] = useState(false);

  useEffect(() => {
    if (judge || wasSeen) return;
    try {
      localStorage.setItem(INTRO_SEEN_KEY, '1');
    } catch {
      // 隐私模式读不到/写不了：按首次访问处理，不阻塞页面
    }
  }, [judge, wasSeen]);

  return {
    show: judge || (!wasSeen && !dismissed),
    markSeen: () => setDismissed(true),
  };
}
