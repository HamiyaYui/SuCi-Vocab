import { BookOpen, Download, Play, Plus, Search, Trash2, Upload, Volume2 } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { hostBridge } from '../bridge/hostBridge';
import { buildCsvExport } from '../domain/importer';
import { getWordsWithProgress } from '../domain/store';
import {
  ALL_CATEGORIES,
  AppDatabaseState,
  CATEGORY_LABELS,
  MASTERY_LABELS,
  MasteryStatus,
  StudyLaunchRequest,
  WordbookCategory,
  WordbookSummary,
} from '../domain/types';

interface WordbookViewProps {
  state: AppDatabaseState;
  wordbooks: WordbookSummary[];
  preselectedBookId: number | null;
  onClearPreselect: () => void;
  onSetActiveBook: (bookId: number) => void;
  onDeleteBook: (bookId: number) => void;
  onAddWord: (bookId: number, word: string, phonetic: string, pos: string, meaning: string, exampleEn: string, exampleZh: string) => void;
  onDeleteWord: (wordId: number) => void;
  onToggleMistake: (wordId: number, add: boolean) => void;
  onStartStudy: (req: StudyLaunchRequest) => void;
  onOpenImport: () => void;
  onPronounce: (word: string) => void;
  onToast: (msg: string) => void;
}

type WordFilter = 'ALL' | 'NEW' | 'LEARNING' | 'MASTERED' | 'MISTAKE';

const FILTER_LABELS: Record<WordFilter, string> = {
  ALL: '全部',
  NEW: '未学',
  LEARNING: '学习中',
  MASTERED: '已掌握',
  MISTAKE: '错题',
};

function badgeClass(status: MasteryStatus): string {
  if (status === 'MASTERED') return 'known';
  if (status === 'LEARNING') return 'fuzzy';
  if (status === 'REVIEW') return 'primary';
  return '';
}

export function WordbookView({
  state,
  wordbooks,
  preselectedBookId,
  onClearPreselect,
  onSetActiveBook,
  onDeleteBook,
  onAddWord,
  onDeleteWord,
  onToggleMistake,
  onStartStudy,
  onOpenImport,
  onPronounce,
  onToast,
}: WordbookViewProps) {
  const [catFilter, setCatFilter] = useState<WordbookCategory | null>(null);
  const [selectedBookId, setSelectedBookId] = useState<number | null>(
    wordbooks.find((b) => b.id === state.settings.activeWordbookId)?.id ?? wordbooks[0]?.id ?? null,
  );
  const [search, setSearch] = useState('');
  const [wordFilter, setWordFilter] = useState<WordFilter>('ALL');
  const [expandedWordId, setExpandedWordId] = useState<number | null>(null);
  const [showAddModal, setShowAddModal] = useState(false);

  const [newWord, setNewWord] = useState('');
  const [newMeaning, setNewMeaning] = useState('');
  const [newPos, setNewPos] = useState('');
  const [newPhonetic, setNewPhonetic] = useState('');
  const [newExEn, setNewExEn] = useState('');
  const [newExZh, setNewExZh] = useState('');

  useEffect(() => {
    if (preselectedBookId !== null && wordbooks.some((b) => b.id === preselectedBookId)) {
      setSelectedBookId(preselectedBookId);
      onClearPreselect();
    } else if (selectedBookId === null && wordbooks.length > 0) {
      setSelectedBookId(wordbooks[0].id);
    }
  }, [preselectedBookId, wordbooks, selectedBookId, onClearPreselect]);

  const filteredBooks = useMemo(
    () => (catFilter ? wordbooks.filter((b) => b.category === catFilter) : wordbooks),
    [wordbooks, catFilter],
  );

  const activeBook = wordbooks.find((b) => b.id === selectedBookId) ?? null;

  const words = useMemo(() => {
    if (!activeBook) return [];
    const q = search.trim().toLowerCase();
    return getWordsWithProgress(state, activeBook.id)
      .filter((item) => {
        const matchF =
          wordFilter === 'ALL'
            ? true
            : wordFilter === 'NEW'
              ? item.progress.status === 'NEW'
              : wordFilter === 'LEARNING'
                ? item.progress.status === 'LEARNING' || item.progress.status === 'REVIEW'
                : wordFilter === 'MASTERED'
                  ? item.progress.status === 'MASTERED'
                  : item.progress.isInMistakeBook;
        const matchQ =
          !q || item.word.word.toLowerCase().includes(q) || item.word.meaning.toLowerCase().includes(q);
        return matchF && matchQ;
      })
      .sort((a, b) => a.word.word.localeCompare(b.word.word));
  }, [state, activeBook, search, wordFilter]);

  const exportBook = async (book: WordbookSummary) => {
    const items = getWordsWithProgress(state, book.id);
    const saved = await hostBridge.saveCsvFile(`${book.name}.csv`, buildCsvExport(items));
    if (saved) onToast(`已导出「${book.name}」为 CSV`);
  };

  return (
    <div className="split-layout page-fade">
      {/* Left wordbook list */}
      <div className="split-left">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <h2 className="page-title" style={{ fontSize: 24 }}>词库</h2>
          <button className="btn btn-primary" style={{ padding: '7px 12px', fontSize: 13 }} onClick={onOpenImport}>
            <Upload size={15} />
            导入词库
          </button>
        </div>

        <div className="chip-row">
          <button className={`chip ${catFilter === null ? 'selected' : ''}`} onClick={() => setCatFilter(null)}>
            全部
          </button>
          {ALL_CATEGORIES.map((c) => (
            <button
              key={c}
              className={`chip ${catFilter === c ? 'selected' : ''}`}
              onClick={() => setCatFilter(catFilter === c ? null : c)}
            >
              {CATEGORY_LABELS[c]}
            </button>
          ))}
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          {filteredBooks.map((book) => {
            const isSel = book.id === selectedBookId;
            const isActive = book.id === state.settings.activeWordbookId;
            return (
              <div
                key={book.id}
                className="card clickable"
                style={{
                  padding: 15,
                  borderColor: isSel ? 'var(--primary)' : undefined,
                }}
                onClick={() => setSelectedBookId(book.id)}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 8 }}>
                  <span className="tag primary">{CATEGORY_LABELS[book.category]}</span>
                  {isActive && <span className="tag known">当前在学</span>}
                  <span style={{ marginLeft: 'auto', fontSize: 11, color: 'var(--text-secondary)' }}>
                    {book.totalWords} 词
                  </span>
                </div>
                <div style={{ fontWeight: 600, fontSize: 15 }}>{book.name}</div>
                {book.description && (
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 3 }}>{book.description}</div>
                )}
                <div className="progress-track" style={{ height: 5, marginTop: 10, marginBottom: 8 }}>
                  <div className="progress-fill" style={{ width: `${book.masteryFraction * 100}%` }} />
                </div>
                <div style={{ display: 'flex', alignItems: 'center', fontSize: 12, color: 'var(--text-secondary)' }}>
                  <span>掌握 {book.masteredWords} · 错题 {book.mistakeWords}</span>
                  <div style={{ marginLeft: 'auto', display: 'flex', gap: 2 }}>
                    <button
                      className="btn-icon"
                      title="导出 CSV"
                      onClick={(e) => {
                        e.stopPropagation();
                        exportBook(book);
                      }}
                    >
                      <Download size={15} />
                    </button>
                    {!book.isBuiltIn && (
                      <button
                        className="btn-icon"
                        title="删除词库"
                        style={{ color: 'var(--mistake)' }}
                        onClick={(e) => {
                          e.stopPropagation();
                          if (confirm(`确定删除自定义词库「${book.name}」吗？`)) {
                            onDeleteBook(book.id);
                            if (selectedBookId === book.id) setSelectedBookId(null);
                          }
                        }}
                      >
                        <Trash2 size={15} />
                      </button>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      </div>

      {/* Right wordbook detail */}
      <div className="split-right">
        {!activeBook ? (
          <div style={{ textAlign: 'center', padding: '100px 24px', color: 'var(--text-secondary)' }}>
            <BookOpen size={42} color="var(--primary)" style={{ marginBottom: 12, opacity: 0.7 }} />
            <h3 style={{ color: 'var(--text)' }}>请选择左侧词库</h3>
          </div>
        ) : (
          <div style={{ maxWidth: 780 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14, gap: 12 }}>
              <div>
                <h2 style={{ fontSize: 22, fontWeight: 600 }}>{activeBook.name}</h2>
                <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
                  共 {activeBook.totalWords} 词 · 已掌握 {activeBook.masteredWords} 词
                </p>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                {activeBook.id !== state.settings.activeWordbookId && (
                  <button className="btn btn-outline" onClick={() => onSetActiveBook(activeBook.id)}>
                    设为在学
                  </button>
                )}
                <button
                  className="btn btn-outline"
                  onClick={() => {
                    setNewWord('');
                    setNewMeaning('');
                    setNewPos('');
                    setNewPhonetic('');
                    setNewExEn('');
                    setNewExZh('');
                    setShowAddModal(true);
                  }}
                >
                  <Plus size={16} />
                  添词
                </button>
                <button
                  className="btn btn-primary"
                  disabled={activeBook.totalWords === 0}
                  onClick={() =>
                    onStartStudy({
                      sessionType: 'WORDBOOK_PRACTICE',
                      wordbookId: activeBook.id,
                      initialMode: state.settings.defaultStudyMode,
                      title: activeBook.name,
                    })
                  }
                >
                  <Play size={15} />
                  练习
                </button>
              </div>
            </div>

            <div style={{ position: 'relative', marginBottom: 12 }}>
              <Search size={16} style={{ position: 'absolute', left: 13, top: 12, color: 'var(--text-muted)' }} />
              <input
                className="input"
                style={{ paddingLeft: 38 }}
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="搜索英文单词或中文释义…"
              />
            </div>

            <div className="chip-row" style={{ marginBottom: 14 }}>
              {(['ALL', 'NEW', 'LEARNING', 'MASTERED', 'MISTAKE'] as WordFilter[]).map((f) => (
                <button key={f} className={`chip ${wordFilter === f ? 'selected' : ''}`} onClick={() => setWordFilter(f)}>
                  {FILTER_LABELS[f]}
                </button>
              ))}
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              {words.map((item) => {
                const expanded = expandedWordId === item.word.id;
                return (
                  <div
                    key={item.word.id}
                    className="card clickable"
                    style={{ padding: '13px 16px' }}
                    onClick={() => setExpandedWordId(expanded ? null : item.word.id)}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                          <span style={{ fontSize: 16, fontWeight: 600 }}>{item.word.word}</span>
                          {item.word.phonetic && (
                            <span style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{item.word.phonetic}</span>
                          )}
                        </div>
                        <div style={{ fontSize: 13, color: 'var(--text-secondary)', marginTop: 2 }}>
                          {item.word.partOfSpeech ? `${item.word.partOfSpeech} ` : ''}
                          {item.word.meaning || '暂无释义'}
                        </div>
                      </div>
                      <span className={`tag ${badgeClass(item.progress.status)}`}>{MASTERY_LABELS[item.progress.status]}</span>
                      <button
                        className="btn-icon"
                        onClick={(e) => {
                          e.stopPropagation();
                          onPronounce(item.word.word);
                        }}
                        title="发音"
                      >
                        <Volume2 size={16} color="var(--primary)" />
                      </button>
                    </div>
                    {expanded && (
                      <div style={{ marginTop: 10, paddingTop: 10, borderTop: '1px solid var(--border)' }}>
                        {item.word.exampleEn && <div style={{ fontSize: 13 }}>{item.word.exampleEn}</div>}
                        {item.word.exampleZh && (
                          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>{item.word.exampleZh}</div>
                        )}
                        <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
                          <button
                            className="btn btn-ghost"
                            style={{
                              fontSize: 12,
                              color: item.progress.isInMistakeBook ? 'var(--known)' : 'var(--mistake)',
                            }}
                            onClick={(e) => {
                              e.stopPropagation();
                              onToggleMistake(item.word.id, !item.progress.isInMistakeBook);
                            }}
                          >
                            {item.progress.isInMistakeBook ? '移出错题本' : '加入错题本'}
                          </button>
                          {!activeBook.isBuiltIn && (
                            <button
                              className="btn btn-ghost"
                              style={{ fontSize: 12, color: 'var(--mistake)' }}
                              onClick={(e) => {
                                e.stopPropagation();
                                onDeleteWord(item.word.id);
                              }}
                            >
                              删除词条
                            </button>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                );
              })}
              {words.length === 0 && (
                <div style={{ textAlign: 'center', padding: 48, color: 'var(--text-muted)' }}>未找到匹配的单词</div>
              )}
            </div>
          </div>
        )}
      </div>

      {showAddModal && activeBook && (
        <div className="modal-backdrop" onClick={() => setShowAddModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h3 style={{ fontSize: 18, fontWeight: 600, marginBottom: 14 }}>手动添加单词</h3>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <input className="input" placeholder="单词 *" value={newWord} onChange={(e) => setNewWord(e.target.value)} />
              <input className="input" placeholder="中文释义 *" value={newMeaning} onChange={(e) => setNewMeaning(e.target.value)} />
              <div style={{ display: 'grid', gridTemplateColumns: '0.4fr 0.6fr', gap: 8 }}>
                <input className="input" placeholder="词性 (如 n.)" value={newPos} onChange={(e) => setNewPos(e.target.value)} />
                <input className="input" placeholder="音标 (可选)" value={newPhonetic} onChange={(e) => setNewPhonetic(e.target.value)} />
              </div>
              <input className="input" placeholder="英文例句 (可选)" value={newExEn} onChange={(e) => setNewExEn(e.target.value)} />
              <input className="input" placeholder="例句翻译 (可选)" value={newExZh} onChange={(e) => setNewExZh(e.target.value)} />
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 18 }}>
              <button className="btn btn-outline" onClick={() => setShowAddModal(false)}>取消</button>
              <button
                className="btn btn-primary"
                disabled={!newWord.trim() || !newMeaning.trim()}
                onClick={() => {
                  onAddWord(activeBook.id, newWord, newPhonetic, newPos, newMeaning, newExEn, newExZh);
                  setShowAddModal(false);
                }}
              >
                保存
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
