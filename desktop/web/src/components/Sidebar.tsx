import { BookOpen, ChevronsUpDown, CircleAlert, Home, Puzzle, Settings } from 'lucide-react';
import { AppMetadata, MainTab, UserProfileRecord } from '../domain/types';

interface SidebarProps {
  currentTab: MainTab;
  mistakeCount: number;
  activeProfile: UserProfileRecord;
  profileCount: number;
  onSelect: (tab: MainTab) => void;
  onOpenProfiles: () => void;
}

const NAV_ITEMS: { id: MainTab; label: string; icon: typeof Home }[] = [
  { id: 'HOME', label: '学习', icon: Home },
  { id: 'MATCH', label: '连连看', icon: Puzzle },
  { id: 'WORDBOOK', label: '词库', icon: BookOpen },
  { id: 'MISTAKES', label: '错题', icon: CircleAlert },
  { id: 'SETTINGS', label: '设置', icon: Settings },
];

export function Sidebar({
  currentTab,
  mistakeCount,
  activeProfile,
  profileCount,
  onSelect,
  onOpenProfiles,
}: SidebarProps) {
  const initial = activeProfile.name.trim().charAt(0) || '学';
  return (
    <aside className="sidebar">
      <div className="brand">
        <div className="brand-mark">素</div>
        <div className="brand-text">
          <h1>{AppMetadata.APP_NAME}</h1>
          <span>PC 便携版</span>
        </div>
      </div>

      <button className="sidebar-profile-btn" onClick={onOpenProfiles} title={`当前学生：${activeProfile.name}（点击切换）`}>
        <div className="profile-avatar active sm">{initial}</div>
        <div className="sidebar-profile-meta">
          <div className="sidebar-profile-name">{activeProfile.name}</div>
          <div className="sidebar-profile-sub">
            {activeProfile.note || `共 ${profileCount} 位学生`}
          </div>
        </div>
        <ChevronsUpDown size={14} className="sidebar-profile-icon" color="var(--text-secondary)" />
      </button>

      <nav className="nav-list">
        {NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = currentTab === item.id;
          return (
            <button
              key={item.id}
              className={`nav-item ${active ? 'active' : ''}`}
              onClick={() => onSelect(item.id)}
              title={item.label}
            >
              <Icon size={18} strokeWidth={active ? 2.2 : 1.8} />
              <span className="nav-label">{item.label}</span>
              {item.id === 'MISTAKES' && mistakeCount > 0 && (
                <span className="nav-badge">{mistakeCount > 99 ? '99+' : mistakeCount}</span>
              )}
            </button>
          );
        })}
      </nav>

      <div className="sidebar-footer">
        <div>v{AppMetadata.APP_VERSION}</div>
        <div style={{ marginTop: 2 }}>{AppMetadata.DEVELOPER_BILIBILI_NAME}</div>
      </div>
    </aside>
  );
}
