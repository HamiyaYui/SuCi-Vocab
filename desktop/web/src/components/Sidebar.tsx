import { BookOpen, CircleAlert, Home, Puzzle, Settings } from 'lucide-react';
import { AppMetadata, MainTab } from '../domain/types';

interface SidebarProps {
  currentTab: MainTab;
  mistakeCount: number;
  onSelect: (tab: MainTab) => void;
}

const NAV_ITEMS: { id: MainTab; label: string; icon: typeof Home }[] = [
  { id: 'HOME', label: '学习', icon: Home },
  { id: 'MATCH', label: '连连看', icon: Puzzle },
  { id: 'WORDBOOK', label: '词库', icon: BookOpen },
  { id: 'MISTAKES', label: '错题', icon: CircleAlert },
  { id: 'SETTINGS', label: '设置', icon: Settings },
];

export function Sidebar({ currentTab, mistakeCount, onSelect }: SidebarProps) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <div className="brand-mark">素</div>
        <div className="brand-text">
          <h1>{AppMetadata.APP_NAME}</h1>
          <span>PC 便携版</span>
        </div>
      </div>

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
