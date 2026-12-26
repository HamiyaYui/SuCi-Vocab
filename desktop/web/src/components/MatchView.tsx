import { Puzzle, RefreshCw, Volume2 } from 'lucide-react';
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { MatchPairItem, buildMatchRound, formatConciseMeaning, shuffleArray } from '../domain/funStudyHelpers';
import { getActiveProfile, getMistakeWords, getWordsWithProgress } from '../domain/store';
import { AppDatabaseState, RecallRating, WordWithProgress, WordbookSummary } from '../domain/types';

interface MatchViewProps {
  state: AppDatabaseState;
  wordbooks: WordbookSummary[];
  onPronounce: (word: string, silent?: boolean) => void;
  onRecordReview: (card: WordWithProgress, rating: RecallRating, isMistakeDrill: boolean) => void;
}

interface AnchorPoint {
  x: number;
  y: number;
}

export function MatchView({ state, wordbooks, onPronounce, onRecordReview }: MatchViewProps) {
  const activeProfile = getActiveProfile(state);
  const defaultBookId =
    wordbooks.find((b) => b.id === activeProfile.activeWordbookId)?.id ?? wordbooks[0]?.id ?? null;

  const [selectedBookId, setSelectedBookId] = useState<number | null>(defaultBookId);
  const [onlyMistakes, setOnlyMistakes] = useState(false);
  const [pairCount, setPairCount] = useState(5);
  const [roundSeq, setRoundSeq] = useState(0);
  const [completedRounds, setCompletedRounds] = useState(0);
  const [totalMatched, setTotalMatched] = useState(0);
  const [combo, setCombo] = useState(0);

  const [selectedLeft, setSelectedLeft] = useState<number | null>(null);
  const [selectedRight, setSelectedRight] = useState<number | null>(null);
  const [matchedIds, setMatchedIds] = useState<number[]>([]);
  const [missedIds, setMissedIds] = useState<number[]>([]);
  const [wrongPair, setWrongPair] = useState<[number, number] | null>(null);

  const boardRef = useRef<HTMLDivElement | null>(null);
  const leftRefs = useRef<Record<number, HTMLButtonElement | null>>({});
  const rightRefs = useRef<Record<number, HTMLButtonElement | null>>({});
  const [anchors, setAnchors] = useState<{ left: Record<number, AnchorPoint>; right: Record<number, AnchorPoint> }>({
    left: {},
    right: {},
  });

  useEffect(() => {
    if (selectedBookId === null && defaultBookId !== null) setSelectedBookId(defaultBookId);
  }, [defaultBookId, selectedBookId]);

  useEffect(() => {
    setMatchedIds([]);
    setMissedIds([]);
    setSelectedLeft(null);
    setSelectedRight(null);
    setWrongPair(null);
    setCombo(0);
    setRoundSeq((s) => s + 1);
  }, [state.activeProfileId]);

  const pool = useMemo(() => {
    const source = onlyMistakes
      ? getMistakeWords(state, selectedBookId, 1)
      : getWordsWithProgress(state, selectedBookId);
    return shuffleArray(source);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [onlyMistakes, selectedBookId, roundSeq, state.words.length, state.activeProfileId]);

  const roundWords = useMemo(() => pool.slice(0, Math.min(pairCount, pool.length)), [pool, pairCount]);
  const cardById = useMemo(() => new Map(roundWords.map((w) => [w.word.id, w])), [roundWords]);

  const matchRound = useMemo(() => {
    const items: MatchPairItem[] = roundWords.map((c) => ({
      wordId: c.word.id,
      word: c.word.word,
      phonetic: c.word.phonetic,
      partOfSpeech: c.word.partOfSpeech,
      meaning: c.word.meaning,
    }));
    return buildMatchRound(items);
  }, [roundWords]);

  const measureAnchors = useCallback(() => {
    const board = boardRef.current;
    if (!board) return;
    const br = board.getBoundingClientRect();
    const left: Record<number, AnchorPoint> = {};
    const right: Record<number, AnchorPoint> = {};
    for (const item of matchRound.leftItems) {
      const el = leftRefs.current[item.wordId];
      if (el) {
        const r = el.getBoundingClientRect();
        left[item.wordId] = { x: r.right - br.left, y: r.top + r.height / 2 - br.top };
      }
    }
    for (const item of matchRound.rightItems) {
      const el = rightRefs.current[item.wordId];
      if (el) {
        const r = el.getBoundingClientRect();
        right[item.wordId] = { x: r.left - br.left, y: r.top + r.height / 2 - br.top };
      }
    }
    setAnchors({ left, right });
  }, [matchRound]);

  useLayoutEffect(() => {
    measureAnchors();
    window.addEventListener('resize', measureAnchors);
    return () => window.removeEventListener('resize', measureAnchors);
  }, [measureAnchors, matchedIds.length, wrongPair]);

  const startNextRound = useCallback(() => {
    setMatchedIds([]);
    setMissedIds([]);
    setSelectedLeft(null);
    setSelectedRight(null);
    setWrongPair(null);
    setRoundSeq((s) => s + 1);
  }, []);

  useEffect(() => {
    if (!wrongPair) return;
    const t = setTimeout(() => {
      setWrongPair(null);
      setSelectedLeft(null);
      setSelectedRight(null);
    }, 500);
    return () => clearTimeout(t);
  }, [wrongPair]);

  useEffect(() => {
    if (matchRound.leftItems.length > 0 && matchedIds.length >= matchRound.leftItems.length) {
      const t = setTimeout(() => {
        setCompletedRounds((c) => c + 1);
        startNextRound();
      }, 520);
      return () => clearTimeout(t);
    }
  }, [matchedIds.length, matchRound.leftItems.length, startNextRound]);

  const tryMatch = (leftId: number, rightId: number) => {
    if (wrongPair) return;
    const card = cardById.get(leftId);
    if (leftId === rightId) {
      if (!matchedIds.includes(leftId)) {
        setMatchedIds((prev) => [...prev, leftId]);
        setTotalMatched((m) => m + 1);
        setCombo((c) => c + 1);
        if (card && !missedIds.includes(leftId)) {
          onRecordReview(card, 'KNOWN', onlyMistakes);
        }
      }
      setSelectedLeft(null);
      setSelectedRight(null);
    } else {
      setCombo(0);
      setWrongPair([leftId, rightId]);
      if (card && !missedIds.includes(leftId)) {
        setMissedIds((prev) => [...prev, leftId]);
        onRecordReview(card, 'FORGOT', onlyMistakes);
      }
    }
  };

  const renderCurve = (s: AnchorPoint | undefined, e: AnchorPoint | undefined, color: string, key: string) => {
    if (!s || !e) return null;
    const midX = (s.x + e.x) / 2;
    const d = `M ${s.x} ${s.y} C ${midX} ${s.y}, ${midX} ${e.y}, ${e.x} ${e.y}`;
    return (
      <g key={key}>
        <path d={d} stroke={color} strokeWidth={3} strokeLinecap="round" fill="none" />
        <circle cx={s.x} cy={s.y} r={4} fill={color} />
        <circle cx={e.x} cy={e.y} r={4} fill={color} />
      </g>
    );
  };

  return (
    <div className="split-layout page-fade">
      <div className="split-left">
        <div>
          <h2 className="page-title" style={{ fontSize: 24 }}>连连看</h2>
          <p className="page-subtitle">左侧英文与右侧释义点选配对</p>
        </div>

        <div className="card" style={{ padding: 18 }}>
          <div className="metrics-row" style={{ marginBottom: 14 }}>
            <div>
              <div className="metric-value" style={{ fontSize: 24, color: 'var(--primary)' }}>{completedRounds}</div>
              <div className="metric-label">完成局数</div>
            </div>
            <div>
              <div className="metric-value" style={{ fontSize: 24, color: 'var(--known)' }}>{totalMatched}</div>
              <div className="metric-label">连对词数</div>
            </div>
            <div>
              <div className="metric-value" style={{ fontSize: 24, color: 'var(--fuzzy)' }}>{combo}</div>
              <div className="metric-label">当前连击</div>
            </div>
          </div>
          <button className="btn btn-primary" style={{ width: '100%' }} onClick={startNextRound} disabled={roundWords.length === 0}>
            <RefreshCw size={16} />
            换一组新词
          </button>
        </div>

        <div className="card" style={{ padding: 18 }}>
          <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>每组词数</div>
          <div className="chip-row" style={{ marginBottom: 16 }}>
            {[4, 5, 6].map((n) => (
              <button
                key={n}
                className={`chip ${pairCount === n ? 'selected' : ''}`}
                onClick={() => {
                  setPairCount(n);
                  setMatchedIds([]);
                  setMissedIds([]);
                  setSelectedLeft(null);
                  setSelectedRight(null);
                }}
              >
                {n} 词
              </button>
            ))}
          </div>

          <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>词源范围</div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
            <button
              className={`chip mistake ${onlyMistakes ? 'selected' : ''}`}
              style={{ textAlign: 'left' }}
              onClick={() => {
                setOnlyMistakes((v) => !v);
                setMatchedIds([]);
                setMissedIds([]);
              }}
            >
              仅练错题本中的词
            </button>
            {wordbooks.map((wb) => (
              <button
                key={wb.id}
                className={`chip ${!onlyMistakes && selectedBookId === wb.id ? 'selected' : ''}`}
                style={{ textAlign: 'left' }}
                onClick={() => {
                  setSelectedBookId(wb.id);
                  setOnlyMistakes(false);
                  setMatchedIds([]);
                  setMissedIds([]);
                }}
              >
                {wb.name}
              </button>
            ))}
          </div>
        </div>
      </div>

      <div className="split-right">
        {roundWords.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '90px 24px', color: 'var(--text-secondary)' }}>
            <Puzzle size={42} color="var(--primary)" style={{ marginBottom: 12, opacity: 0.7 }} />
            <h3 style={{ color: 'var(--text)', marginBottom: 6 }}>
              {onlyMistakes ? '错题本目前是空的' : '暂无可供连线的词条'}
            </h3>
            <p style={{ fontSize: 13, marginBottom: 16 }}>
              {onlyMistakes ? '先切换到普通词库玩几局，连错的词会自动出现在这里。' : '请先在词库中导入或选择一本词库。'}
            </p>
            {onlyMistakes && (
              <button className="btn btn-primary" onClick={() => setOnlyMistakes(false)}>
                切换为词库练习
              </button>
            )}
          </div>
        ) : (
          <div className="match-board-wrap">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
              <span style={{ fontSize: 14, color: 'var(--text-secondary)', fontWeight: 500 }}>
                本组进度 {matchedIds.length} / {matchRound.leftItems.length}
              </span>
              <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>连错词自动收录错题本</span>
            </div>

            <div ref={boardRef} style={{ position: 'relative' }}>
              <svg className="match-svg">
                {matchedIds.map((id) =>
                  renderCurve(anchors.left[id], anchors.right[id], 'var(--known)', `m_${id}`),
                )}
                {wrongPair &&
                  renderCurve(anchors.left[wrongPair[0]], anchors.right[wrongPair[1]], 'var(--mistake)', 'wrong')}
              </svg>

              <div className="match-columns">
                <div className="match-col">
                  {matchRound.leftItems.map((item) => {
                    const isMatched = matchedIds.includes(item.wordId);
                    const isSelected = selectedLeft === item.wordId;
                    const isWrong = wrongPair?.[0] === item.wordId;
                    return (
                      <button
                        key={item.wordId}
                        ref={(el) => {
                          leftRefs.current[item.wordId] = el;
                        }}
                        className={`match-card ${isMatched ? 'matched' : isWrong ? 'wrong' : isSelected ? 'selected' : ''}`}
                        onClick={() => {
                          if (isMatched || wrongPair) return;
                          if (state.settings.autoPronounce) onPronounce(item.word, true);
                          if (selectedRight !== null) tryMatch(item.wordId, selectedRight);
                          else setSelectedLeft(isSelected ? null : item.wordId);
                        }}
                      >
                        <div style={{ minWidth: 0 }}>
                          <div style={{ fontSize: 16, fontWeight: 600 }}>{item.word}</div>
                          {item.phonetic && (
                            <div style={{ fontSize: 11, opacity: 0.72, marginTop: 1 }}>{item.phonetic}</div>
                          )}
                        </div>
                        <span
                          className="btn-icon"
                          onClick={(e) => {
                            e.stopPropagation();
                            onPronounce(item.word);
                          }}
                          title="发音"
                        >
                          <Volume2 size={15} />
                        </span>
                      </button>
                    );
                  })}
                </div>

                <div />

                <div className="match-col">
                  {matchRound.rightItems.map((item) => {
                    const isMatched = matchedIds.includes(item.wordId);
                    const isSelected = selectedRight === item.wordId;
                    const isWrong = wrongPair?.[1] === item.wordId;
                    return (
                      <button
                        key={item.wordId}
                        ref={(el) => {
                          rightRefs.current[item.wordId] = el;
                        }}
                        className={`match-card ${isMatched ? 'matched' : isWrong ? 'wrong' : isSelected ? 'selected' : ''}`}
                        style={{ minHeight: 62 }}
                        onClick={() => {
                          if (isMatched || wrongPair) return;
                          if (selectedLeft !== null) tryMatch(selectedLeft, item.wordId);
                          else setSelectedRight(isSelected ? null : item.wordId);
                        }}
                      >
                        <span style={{ fontSize: 14, lineHeight: 1.45 }}>
                          {formatConciseMeaning(item.partOfSpeech, item.meaning)}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>

            <div style={{ textAlign: 'center', fontSize: 12, color: 'var(--text-muted)', marginTop: 18 }}>
              完成一组后自动切换下一组 · 也可随时点击左侧「换一组新词」
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
