import { useEffect, useState } from 'react';
import { getFamilyMembers, getSelectedMemberId, setSelectedMemberId, type FamilyMember } from '../lib/api';

/**
 * 顶栏成员切换：只有除本人外还有家庭成员时才显示。
 * 切换后整页重载，保证所有页面按新成员重新拉取档案/记录/预约/提醒。
 */
export default function MemberSwitcher() {
  const [members, setMembers] = useState<FamilyMember[]>([]);
  const [value, setValue] = useState(getSelectedMemberId());

  useEffect(() => {
    let alive = true;
    void (async () => {
      const r = await getFamilyMembers();
      if (!alive || !r.ok) return;
      setMembers(r.data);
      if (!r.data.some((m) => String(m.id) === getSelectedMemberId())) {
        setSelectedMemberId('0');
        setValue('0');
      }
    })();
    return () => {
      alive = false;
    };
  }, []);

  if (members.length <= 1) return null;

  return (
    <select
      aria-label="切换家庭成员"
      value={value}
      onChange={(e) => {
        const id = e.target.value;
        setSelectedMemberId(id);
        setValue(id);
        window.location.reload();
      }}
      className="h-10 max-w-[96px] shrink-0 rounded-lg border border-gray-200 bg-surface px-1.5 text-2xs text-gray-700 outline-none focus:border-brand-700"
      title="切换家庭成员"
    >
      {members.map((m) => (
        <option key={m.id} value={String(m.id)}>
          {m.self ? '本人' : m.name}
        </option>
      ))}
    </select>
  );
}
