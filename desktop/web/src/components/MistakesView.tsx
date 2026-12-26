import { Camera, CheckCircle2, ChevronDown, Download, RefreshCw, User, Volume2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { hostBridge } from '../bridge/hostBridge';
import { buildCsvExport } from '../domain/importer';
import { getActiveProfile, getMistakeWords } from '../domain/store';
import {
  ALL_STUDY_MODES,
  AppDatabaseState,
  STUDY_MODE_LABELS,
  StudyLaunchRequest,
  StudyMode,
  WordbookSummary,
} from '../domain/types';

interface MistakesViewProps {
  state: AppDatabaseState;
  wordbooks: WordbookSummary[];
  onStartStudy: (req: StudyLaunchRequest) => void;
  onMarkGraduated: (wordId: number) => void;
  onPronounce: (word: string) => void;
  onOpenProfiles: () => void;
  onOpenPhotoScan: () => void;
  onToast: (msg: string) => void;
}

export function MistakesView({
  state,
  wordbooks,
  onStartStudy,
  onMarkGraduated,
  onPronounce,
  onOpenProfiles,
  onOpenPhotoScan,
  onToast,
}: MistakesViewProps) {
  const activeProfile = getActiveProfile(state);
  const [selectedBookId, setSelectedBookId] = useState<number | null>(null);
  const [onlyHighFreq, setOnlyHighFreq] = useState(false);
  const [sortBy, setSortBy] = useState<'FREQ' | 'RECENT'>('FREQ');
  const [drillMode, setDrillMode] = useState<StudyMode>(state.settings.defaultStudyMode);
  const [expandedId, setExpandedId] = useState<number | null>(null);

  const allMistakes = useMemo(() => getMistakeWords(state, null, 1), [state]);
  const stubbornCount = useMemo(() => allMistakes.filter((i) => i.progress.mistakeCount >= 3).length, [allMistakes]);

  const filtered = useMemo(() => {
    return allMistakes
      .filter((i) => (selectedBookId === null || i.word.wordbookId === selectedBookId) && (!onlyHighFreq || i.progress.mistakeCount >= 3))
      .sort((a, b) =>
        sortBy === 'FREQ'
          ? b.progress.mistakeCount - a.progress.mistakeCount || (b.progress.lastMistakeAt ?? 0) - (a.progress.lastMistakeAt ?? 0)
          : (b.progress.lastMistakeAt ?? 0) - (a.progress.lastMistakeAt ?? 0),
      );
  }, [allMistakes, selectedBookId, onlyHighFreq, sortBy]);

  const exportCsv = async () => {
    const safeName = activeProfile.name.replace(/[\\/:*?"<>|]/g, '_');
    const ok = await hostBridge.saveCsvFile(`素词错题本-${safeName}.csv`, buildCsvExport(allMistakes, true));
    if (ok) onToast('错题本已导出为 CSV');
  };

  return (
    <div className="split-layout page-fade">
      <div className="split-left">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
            <h2 className="page-title" style={{ fontSize: 24 }}>错题本</h2>
            <button className="profile-pill" onClick={onOpenProfiles} title="切换或管理学生档案">
              <User size={13} />
              <span>{activeProfile.name}</span>
              <ChevronDown size={13} />
            </button>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
            <button className="btn btn-ghost" style={{ fontSize: 12 }} onClick={onOpenPhotoScan}>
              <Camera size={15} />
              识图
            </button>
            {allMistakes.length > 0 && (
              <button className="btn btn-ghost" style={{ fontSize: 12 }} onClick={exportCsv}>
                <Download size={15} />
                导出
              </button>
            )}
          </div>
        </div>

        <div className="card" style={{ padding: 18 }}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, marginBottom: 10 }}>
            <div>
              <div className="metric-value" style={{ fontSize: 28, color: allMistakes.length > 0 ? 'var(--mistake)' : undefined }}>
                {allMistakes.length}
              </div>
              <div className="metric-label">待攻克错题</div>
            </div>
            <div>
              <div className="metric-value" style={{ fontSize: 28, color: stubbornCount > 0 ? 'var(--fuzzy)' : undefined }}>
                {stubbornCount}
              </div>
              <div className="metric-label">高频错题 (≥3次)</div>
            </div>
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 12 }}>
            连续答对 {state.settings.mistakeGraduationStreak} 次自动移出错题本，答错会换题型重排巩固。
          </div>
          <div className="chip-row" style={{ marginBottom: 12 }}>
            {ALL_STUDY_MODES.map((m) => (
              <button key={m} className={`chip ${drillMode === m ? 'selected' : ''}`} style={{ padding: '5px 10px', fontSize: 12 }} onClick={() => setDrillMode(m)}>
                {STUDY_MODE_LABELS[m]}
              </button>
            ))}
          </div>
          <button
            className="btn btn-primary"
            style={{ width: '100%' }}
            disabled={filtered.length === 0}
            onClick={() =>
              onStartStudy({
                sessionType: 'MISTAKE_DRILL',
                wordbookId: selectedBookId,
                initialMode: drillMode,
                onlyHighFrequencyMistakes: onlyHighFreq,
                title: onlyHighFreq ? '高频错题重练' : '错题重练',
              })
            }
          >
            <RefreshCw size={16} />
            开始错题重练（{filtered.length} 词）
          </button>
        </div>

        <div className="chip-row">
          <button className={`chip fuzzy ${onlyHighFreq ? 'selected' : ''}`} onClick={() => setOnlyHighFreq((v) => !v)}>
            仅看高频 (≥3次)
          </button>
          <button className={`chip ${sortBy === 'FREQ' ? 'selected' : ''}`} onClick={() => setSortBy('FREQ')}>
            错次最多
          </button>
          <button className={`chip ${sortBy === 'RECENT' ? 'selected' : ''}`} onClick={() => setSortBy('RECENT')}>
            最近出错
          </button>
        </div>

        <div className="chip-row">
          <button className={`chip ${selectedBookId === null ? 'selected' : ''}`} onClick={() => setSelectedBookId(null)}>
            全部词库
          </button>
          {wordbooks.map((b) => (
            <button
              key={b.id}
              className={`chip ${selectedBookId === b.id ? 'selected' : ''}`}
              onClick={() => setSelectedBookId(selectedBookId === b.id ? null : b.id)}
            >
              {b.name}
            </button>
          ))}
        </div>
      </div>

      <div className="split-right">
        {filtered.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '100px 24px', color: 'var(--text-secondary)' }}>
            <CheckCircle2 size={44} color="var(--known)" style={{ marginBottom: 12, opacity: 0.75 }} />
            <h3 style={{ color: 'var(--text)', marginBottom: 6 }}>错题本干干净净</h3>
            <p style={{ fontSize: 13 }}>学习过程中标记「不认识」「模糊」或答错的单词会自动收录到这里。</p>
          </div>
        ) : (
          <div style={{ maxWidth: 780, display: 'flex', flexDirection: 'column', gap: 10 }}>
            {filtered.map((item) => {
              const expanded = expandedId === item.word.id;
              return (
                <div
                  key={item.word.id}
                  className="card clickable"
                  style={{ padding: 15 }}
                  onClick={() => setExpandedId(expanded ? null : item.word.id)}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                    <div style={{ flex: 1 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <span style={{ fontSize: 16, fontWeight: 600 }}>{item.word.word}</span>
                        <span className="tag mistake">错 {item.progress.mistakeCount} 次</span>
                      </div>
                      <div style={{ fontSize: 13, color: 'var(--text-secondary)', marginTop: 2 }}>
                        {item.word.partOfSpeech ? `${item.word.partOfSpeech} ` : ''}
                        {item.word.meaning}
                      </div>
                    </div>
                    <button
                      className="btn-icon"
                      onClick={(e) => {
                        e.stopPropagation();
                        onPronounce(item.word.word);
                      }}
                    >
                      <Volume2 size={17} color="var(--primary)" />
                    </button>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 10 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, color: 'var(--text-secondary)' }}>
                      <span>攻克进度</span>
                      <div className="dots">
                        {Array.from({ length: state.settings.mistakeGraduationStreak }).map((_, i) => (
                          <span key={i} className={`dot ${i < item.progress.consecutiveCorrectInMistake ? 'filled' : ''}`} />
                        ))}
                      </div>
                    </div>
                    <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>{item.wordbookName}</span>
                  </div>
                  {expanded && (
                    <div style={{ marginTop: 10, paddingTop: 10, borderTop: '1px solid var(--border)' }}>
                      {item.word.exampleEn && <div style={{ fontSize: 13 }}>{item.word.exampleEn}</div>}
                      {item.word.exampleZh && (
                        <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>{item.word.exampleZh}</div>
                      )}
                      <button
                        className="btn btn-ghost"
                        style={{ marginTop: 8, fontSize: 12, color: 'var(--known)' }}
                        onClick={(e) => {
                          e.stopPropagation();
                          onMarkGraduated(item.word.id);
                        }}
                      >
                        标记已掌握并移出
                      </button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
