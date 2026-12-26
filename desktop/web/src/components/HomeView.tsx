import { ArrowRight, Book, Camera, ChevronDown, RefreshCw, Upload, User } from 'lucide-react';
import { useState } from 'react';
import { getActiveProfile, getActiveStudyLogs } from '../domain/store';
import {
  AppDatabaseState,
  CATEGORY_LABELS,
  STUDY_MODE_LABELS,
  StudyLaunchRequest,
  WordbookSummary,
  todayDateKey,
} from '../domain/types';

interface HomeViewProps {
  state: AppDatabaseState;
  wordbooks: WordbookSummary[];
  activeBook: WordbookSummary | null;
  totalMistakes: number;
  onSelectActiveBook: (bookId: number) => void;
  onStartStudy: (req: StudyLaunchRequest) => void;
  onOpenImport: () => void;
  onOpenPhotoScan: () => void;
  onOpenWordbooks: () => void;
  onOpenProfiles: () => void;
}

function todayGreeting(): string {
  const h = new Date().getHours();
  if (h < 11) return '晨光正好，安静记几个词';
  if (h < 14) return '午间小憩，轻松巩固记忆';
  if (h < 19) return '午后专注，稳步积累词汇';
  return '晚间静心，复习今天的错题';
}

export function HomeView({
  state,
  wordbooks,
  activeBook,
  totalMistakes,
  onSelectActiveBook,
  onStartStudy,
  onOpenImport,
  onOpenPhotoScan,
  onOpenWordbooks,
  onOpenProfiles,
}: HomeViewProps) {
  const [menuOpen, setMenuOpen] = useState(false);

  const activeProfile = getActiveProfile(state);
  const studyLogs = getActiveStudyLogs(state);
  const todayLog = studyLogs[todayDateKey()];
  const learnedNewToday = todayLog?.newWordsCount ?? 0;
  const reviewedToday = (todayLog?.reviewedWordsCount ?? 0) + (todayLog?.mistakeReviewedCount ?? 0);
  const remainingNew = Math.min(
    activeBook?.newWords ?? 0,
    Math.max(0, state.settings.dailyNewTarget - learnedNewToday),
  );
  const dueCount = activeBook?.dueWords ?? 0;
  const learnedTotalInBook = (activeBook?.masteredWords ?? 0) + (activeBook?.learningWords ?? 0);
  const defaultMode = state.settings.defaultStudyMode;

  const days = Array.from({ length: 7 }, (_, i) => {
    const d = new Date();
    d.setDate(d.getDate() - (6 - i));
    const key = todayDateKey(d);
    const entry = studyLogs[key];
    const total =
      (entry?.newWordsCount ?? 0) +
      (entry?.reviewedWordsCount ?? 0) +
      (entry?.mistakeReviewedCount ?? 0);
    const label = i === 6 ? '今' : ['日', '一', '二', '三', '四', '五', '六'][d.getDay()];
    return { key, label, total, isToday: i === 6 };
  });
  const maxTotal = Math.max(10, ...days.map((d) => d.total));
  const weeklySum = days.reduce((s, d) => s + d.total, 0);

  return (
    <div className="page-container page-fade">
      <div className="page-header">
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <h2 className="page-title">素词</h2>
            <button className="profile-pill" onClick={onOpenProfiles} title="切换或管理学生档案">
              <User size={13} />
              <span>{activeProfile.name}</span>
              <ChevronDown size={13} />
            </button>
          </div>
          <p className="page-subtitle">{todayGreeting()}</p>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button className="btn btn-outline" onClick={onOpenPhotoScan}>
            <Camera size={16} />
            识图提词
          </button>
          <button className="btn btn-outline" onClick={onOpenImport}>
            <Upload size={16} />
            导入词库
          </button>
        </div>
      </div>

      <div className="home-grid">
        <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
          {/* Active Wordbook Switcher */}
          <div style={{ position: 'relative' }}>
            <div className="card clickable" style={{ padding: 16 }} onClick={() => wordbooks.length > 0 && setMenuOpen((v) => !v)}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                <div
                  style={{
                    width: 40,
                    height: 40,
                    borderRadius: 12,
                    background: 'var(--primary-container)',
                    color: 'var(--primary)',
                    display: 'grid',
                    placeItems: 'center',
                    flexShrink: 0,
                  }}
                >
                  <Book size={20} />
                </div>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                    <span style={{ fontWeight: 600, fontSize: 16 }}>{activeBook?.name ?? '暂无词库'}</span>
                    {activeBook && <span className="tag">{CATEGORY_LABELS[activeBook.category]}</span>}
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
                    {activeBook ? `共 ${activeBook.totalWords} 词 · 已掌握 ${activeBook.masteredWords} 词` : '点击导入词库'}
                  </div>
                </div>
                <ChevronDown size={18} color="var(--text-secondary)" />
              </div>
            </div>
            {menuOpen && (
              <div
                className="card"
                style={{
                  position: 'absolute',
                  top: 'calc(100% + 6px)',
                  left: 0,
                  right: 0,
                  zIndex: 50,
                  padding: 8,
                  maxHeight: 280,
                  overflowY: 'auto',
                }}
              >
                {wordbooks.map((book) => (
                  <button
                    key={book.id}
                    className="link-row"
                    onClick={() => {
                      onSelectActiveBook(book.id);
                      setMenuOpen(false);
                    }}
                    style={{
                      fontWeight: book.id === activeBook?.id ? 600 : 400,
                      background: book.id === activeBook?.id ? 'var(--primary-container)' : undefined,
                    }}
                  >
                    <span style={{ flex: 1 }}>{book.name}</span>
                    <span className="tag">{book.totalWords}词</span>
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* Today Plan Card */}
          <div className="card" style={{ padding: 24 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 20 }}>
              <h3 style={{ fontSize: 20, fontWeight: 600 }}>今日计划</h3>
              <span className="tag primary">今日已学 {learnedNewToday + reviewedToday} 词</span>
            </div>

            <div className="metrics-row" style={{ marginBottom: 22 }}>
              <div>
                <div className="metric-value">{remainingNew}</div>
                <div className="metric-label">今日待新学</div>
              </div>
              <div>
                <div className="metric-value">{dueCount}</div>
                <div className="metric-label">待复习巩固</div>
              </div>
              <div>
                <div className="metric-value" style={{ color: totalMistakes > 0 ? 'var(--mistake)' : undefined }}>
                  {totalMistakes}
                </div>
                <div className="metric-label">错题待练</div>
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 12, marginBottom: 7 }}>
              <span style={{ color: 'var(--text-secondary)' }}>词库掌握度</span>
              <span style={{ color: 'var(--primary)', fontWeight: 600 }}>
                {Math.round((activeBook?.masteryFraction ?? 0) * 100)}%
              </span>
            </div>
            <div className="progress-track" style={{ marginBottom: 22 }}>
              <div className="progress-fill" style={{ width: `${(activeBook?.masteryFraction ?? 0) * 100}%` }} />
            </div>

            {/* Stage 1: New Learn */}
            <button
              className="btn btn-primary"
              style={{ width: '100%', height: 52, fontSize: 15 }}
              disabled={!activeBook || activeBook.newWords === 0}
              onClick={() =>
                activeBook &&
                onStartStudy({
                  sessionType: 'NEW_LEARN',
                  wordbookId: activeBook.id,
                  initialMode: 'FLASHCARD',
                  title: `${activeBook.name} · 新学`,
                })
              }
            >
              <span>{remainingNew > 0 ? `新学模式 · 认识新词 (${remainingNew})` : '新学模式 · 再学一组'}</span>
              <ArrowRight size={17} />
            </button>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 6, marginBottom: 14 }}>
              卡片直接展示释义与双语例句，先建立初印象
            </div>

            {/* Stage 2: Mixed Review */}
            <button
              className="card clickable"
              style={{
                width: '100%',
                textAlign: 'left',
                padding: '14px 18px',
                background: learnedTotalInBook > 0 ? 'var(--primary-container)' : 'var(--surface-variant)',
                borderColor: 'transparent',
                opacity: learnedTotalInBook > 0 ? 1 : 0.65,
                cursor: learnedTotalInBook > 0 ? 'pointer' : 'not-allowed',
              }}
              disabled={!activeBook || learnedTotalInBook === 0}
              onClick={() =>
                activeBook &&
                onStartStudy({
                  sessionType: 'MIXED_REVIEW',
                  wordbookId: activeBook.id,
                  initialMode: defaultMode,
                  title: '混合复习巩固',
                })
              }
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span
                  style={{
                    fontSize: 15,
                    fontWeight: 600,
                    color: learnedTotalInBook > 0 ? 'var(--on-primary-container)' : 'var(--text-secondary)',
                  }}
                >
                  {dueCount > 0
                    ? `复习巩固 · ${STUDY_MODE_LABELS[defaultMode]} (${dueCount})`
                    : `复习巩固 · ${STUDY_MODE_LABELS[defaultMode]}`}
                </span>
                <ArrowRight size={17} color={learnedTotalInBook > 0 ? 'var(--primary)' : 'var(--text-muted)'} />
              </div>
              <div
                style={{
                  fontSize: 12,
                  marginTop: 4,
                  color: learnedTotalInBook > 0 ? 'var(--on-primary-container)' : 'var(--text-secondary)',
                  opacity: learnedTotalInBook > 0 ? 0.8 : 1,
                }}
              >
                {learnedTotalInBook > 0
                  ? '刚学新词 + 到期旧词 · 选义 / 拼词 / 拼写 / 卡片混合强化'
                  : '先在「新学模式」认识第一组新词，即可开启混合巩固'}
              </div>
            </button>

            {totalMistakes > 0 && (
              <button
                className="btn btn-danger-outline"
                style={{ width: '100%', height: 46, marginTop: 12 }}
                onClick={() =>
                  onStartStudy({
                    sessionType: 'MISTAKE_DRILL',
                    wordbookId: null,
                    initialMode: 'MIXED',
                    title: '错题重练',
                  })
                }
              >
                <RefreshCw size={16} />
                错题重练（{totalMistakes} 词待攻克）
              </button>
            )}
          </div>
        </div>

        {/* Right column */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
          <div className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
              <h3 style={{ fontSize: 16, fontWeight: 600 }}>七日节奏</h3>
              <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>共 {weeklySum} 词次</span>
            </div>
            <div className="bar-chart">
              {days.map((d) => {
                const h = d.total === 0 ? 6 : Math.round(14 + Math.min(1, d.total / maxTotal) * 58);
                return (
                  <div key={d.key} className="bar-col">
                    {d.total > 0 && (
                      <span style={{ fontSize: 11, color: d.isToday ? 'var(--primary)' : 'var(--text-secondary)' }}>
                        {d.total}
                      </span>
                    )}
                    <div className={`bar-rect ${d.total === 0 ? '' : d.isToday ? 'today' : 'past'}`} style={{ height: h }} />
                    <span
                      style={{
                        fontSize: 11,
                        fontWeight: d.isToday ? 600 : 400,
                        color: d.isToday ? 'var(--primary)' : 'var(--text-secondary)',
                      }}
                    >
                      {d.label}
                    </span>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
              <h3 style={{ fontSize: 16, fontWeight: 600 }}>快速切换词库</h3>
              <button className="btn btn-ghost" style={{ fontSize: 12 }} onClick={onOpenWordbooks}>
                全部管理
              </button>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, 1fr)', gap: 10 }}>
              {wordbooks.map((book) => {
                const active = book.id === activeBook?.id;
                return (
                  <button
                    key={book.id}
                    onClick={() => onSelectActiveBook(book.id)}
                    style={{
                      textAlign: 'left',
                      border: `1px solid ${active ? 'var(--primary)' : 'var(--border)'}`,
                      background: active ? 'var(--primary-container)' : 'var(--surface-variant)',
                      borderRadius: 12,
                      padding: '11px 13px',
                      cursor: 'pointer',
                      fontFamily: 'inherit',
                      color: active ? 'var(--on-primary-container)' : 'var(--text)',
                    }}
                  >
                    <div style={{ fontSize: 13, fontWeight: 600 }}>{CATEGORY_LABELS[book.category]}</div>
                    <div style={{ fontSize: 11, color: 'var(--text-secondary)', marginTop: 2 }}>
                      {book.masteredWords} / {book.totalWords}
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="card" style={{ padding: 16 }}>
            <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 6 }}>PC 快捷键</div>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', display: 'flex', flexDirection: 'column', gap: 4 }}>
              <div>
                <span className="kbd-hint">Space</span> / <span className="kbd-hint">Enter</span> 显示释义或进入下一词
              </div>
              <div>
                <span className="kbd-hint">1</span> <span className="kbd-hint">2</span> <span className="kbd-hint">3</span> <span className="kbd-hint">4</span> 快捷选择选项 / 熟悉度评分
              </div>
              <div>
                <span className="kbd-hint">R</span> 朗读当前单词 · <span className="kbd-hint">Esc</span> 返回
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
