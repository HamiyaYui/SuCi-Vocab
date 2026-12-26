import { CheckCircle2, ChevronDown, Edit3, Lightbulb, Volume2, X } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createScrambledTiles, extractTargetLetters, pickMixedExerciseMode } from '../domain/funStudyHelpers';
import { getActiveProfile, getDistractorMeanings, getSessionWords } from '../domain/store';
import {
  ALL_STUDY_MODES,
  AppDatabaseState,
  RecallRating,
  STUDY_MODE_LABELS,
  StudyLaunchRequest,
  StudyMode,
  WordWithProgress,
} from '../domain/types';

interface StudyViewProps {
  state: AppDatabaseState;
  request: StudyLaunchRequest;
  onExit: () => void;
  onLaunchMixedReview: () => void;
  onPronounce: (word: string, silent?: boolean) => void;
  onRecordNewLearn: (card: WordWithProgress, markAsDifficult: boolean) => void;
  onRecordReview: (
    card: WordWithProgress,
    rating: RecallRating,
    isMistakeDrill: boolean,
  ) => { requeueInSession: boolean; requeueDelay: number; graduatedFromMistakeBook: boolean; updatedProgress: WordWithProgress['progress'] };
  onUpdateNote: (wordId: number, note: string) => void;
  onToast: (msg: string) => void;
}

interface SessionCard {
  data: WordWithProgress;
  isRequeued?: boolean;
}

export function StudyView({
  state,
  request,
  onExit,
  onLaunchMixedReview,
  onPronounce,
  onRecordNewLearn,
  onRecordReview,
  onUpdateNote,
  onToast,
}: StudyViewProps) {
  const isNewLearn = request.sessionType === 'NEW_LEARN';
  const isMistakeDrill = request.sessionType === 'MISTAKE_DRILL';

  const initialCards = useMemo<SessionCard[]>(() => {
    return getSessionWords(
      state,
      request.sessionType,
      request.wordbookId,
      !!request.onlyHighFrequencyMistakes,
    ).map((data) => ({ data }));
    // Only snapshot at session launch
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [request]);

  const [queue, setQueue] = useState<SessionCard[]>(initialCards);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [currentMode, setCurrentMode] = useState<StudyMode>(request.initialMode);
  const [menuOpen, setMenuOpen] = useState(false);

  const attemptsRef = useRef<Record<number, number>>({});
  const lastModeRef = useRef<Record<number, StudyMode>>({});
  const resolvedByIndexRef = useRef<Record<number, StudyMode>>({});

  const [revealed, setRevealed] = useState(false);
  const [quizOptions, setQuizOptions] = useState<string[]>([]);
  const [selectedQuiz, setSelectedQuiz] = useState<string | null>(null);
  const [spellingInput, setSpellingInput] = useState('');
  const [spellingChecked, setSpellingChecked] = useState(false);
  const [spellingCorrect, setSpellingCorrect] = useState(false);
  const [hintLength, setHintLength] = useState(0);

  const [scrambleIds, setScrambleIds] = useState<number[]>([]);
  const [scrambleChecked, setScrambleChecked] = useState(false);
  const [scrambleCorrect, setScrambleCorrect] = useState(false);

  const [totalAnswers, setTotalAnswers] = useState(0);
  const [correctAnswers, setCorrectAnswers] = useState(0);
  const [requeuedCount, setRequeuedCount] = useState(0);
  const [graduatedCount, setGraduatedCount] = useState(0);
  const [noteDraft, setNoteDraft] = useState('');

  const currentCard = queue[currentIndex] ?? null;
  const isCompleted = initialCards.length > 0 && currentCard === null;

  const effectiveMode: StudyMode = useMemo(() => {
    if (isNewLearn) return 'FLASHCARD';
    if (currentMode !== 'MIXED') return currentMode;
    if (!currentCard) return 'QUIZ';
    const existing = resolvedByIndexRef.current[currentIndex];
    if (existing) return existing;
    const wid = currentCard.data.word.id;
    const att = attemptsRef.current[wid] ?? 0;
    const prev = lastModeRef.current[wid];
    const picked = pickMixedExerciseMode(wid, currentCard.data.progress.repetitions, att, prev);
    resolvedByIndexRef.current[currentIndex] = picked;
    attemptsRef.current[wid] = att + 1;
    lastModeRef.current[wid] = picked;
    return picked;
  }, [currentCard, currentIndex, currentMode, isNewLearn]);

  const scrambleTarget = useMemo(
    () => (currentCard ? extractTargetLetters(currentCard.data.word.word) : []),
    [currentCard],
  );
  const scramblePool = useMemo(
    () => (currentCard ? createScrambledTiles(currentCard.data.word.word) : []),
    [currentCard],
  );
  const scrambleMap = useMemo(() => new Map(scramblePool.map((t) => [t.id, t.char])), [scramblePool]);

  useEffect(() => {
    setRevealed(false);
    setSelectedQuiz(null);
    setSpellingInput('');
    setSpellingChecked(false);
    setSpellingCorrect(false);
    setHintLength(0);
    setScrambleIds([]);
    setScrambleChecked(false);
    setScrambleCorrect(false);
    setNoteDraft(currentCard?.data.word.note ?? '');

    if (!currentCard) return;
    if (state.settings.autoPronounce && (isNewLearn || (effectiveMode !== 'SPELLING' && effectiveMode !== 'SCRAMBLE'))) {
      onPronounce(currentCard.data.word.word, true);
    }
    if (!isNewLearn && effectiveMode === 'QUIZ') {
      const distractors = getDistractorMeanings(state, currentCard.data.word.id, currentCard.data.word.meaning, 3);
      const correct = currentCard.data.word.meaning.trim() || '暂无释义';
      const opts = Array.from(new Set([...distractors, correct])).sort(() => Math.random() - 0.5);
      setQuizOptions(opts);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentIndex, effectiveMode, isNewLearn]);

  const handleNewLearn = useCallback(
    (difficult: boolean) => {
      if (!currentCard) return;
      onRecordNewLearn(currentCard.data, difficult);
      setTotalAnswers((t) => t + 1);
      if (!difficult) setCorrectAnswers((c) => c + 1);
      else onToast('已标为重点，将在「复习巩固」和错题本中优先出现');
      setCurrentIndex((i) => i + 1);
    },
    [currentCard, onRecordNewLearn, onToast],
  );

  const handleRating = useCallback(
    (rating: RecallRating) => {
      if (!currentCard) return;
      const outcome = onRecordReview(currentCard.data, rating, isMistakeDrill);
      setTotalAnswers((t) => t + 1);
      if (rating === 'KNOWN') setCorrectAnswers((c) => c + 1);
      if (outcome.graduatedFromMistakeBook) {
        setGraduatedCount((g) => g + 1);
        onToast(`已攻克「${currentCard.data.word.word}」，移出错题本`);
      }
      if (outcome.requeueInSession) {
        setQueue((prev) => {
          const copy = [...prev];
          const insertAt = Math.min(copy.length, currentIndex + 1 + outcome.requeueDelay);
          copy.splice(insertAt, 0, {
            data: { ...currentCard.data, progress: outcome.updatedProgress },
            isRequeued: true,
          });
          return copy;
        });
        setRequeuedCount((r) => r + 1);
      }
      setCurrentIndex((i) => i + 1);
    },
    [currentCard, currentIndex, isMistakeDrill, onRecordReview, onToast],
  );

  const checkSpelling = useCallback(() => {
    if (!currentCard || !spellingInput.trim()) return;
    const ok = spellingInput.trim().toLowerCase() === currentCard.data.word.word.trim().toLowerCase();
    setSpellingCorrect(ok);
    setSpellingChecked(true);
    onPronounce(currentCard.data.word.word, true);
  }, [currentCard, spellingInput, onPronounce]);

  const checkScramble = useCallback(() => {
    if (!currentCard || scrambleIds.length !== scrambleTarget.length) return;
    const formed = scrambleIds.map((id) => scrambleMap.get(id) ?? '');
    const ok = formed.every((ch, idx) => ch === scrambleTarget[idx]);
    setScrambleCorrect(ok);
    setScrambleChecked(true);
    onPronounce(currentCard.data.word.word, true);
  }, [currentCard, scrambleIds, scrambleTarget, scrambleMap, onPronounce]);

  // PC Keyboard shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const typing = target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA');

      if (e.key === 'Escape') {
        onExit();
        return;
      }
      if (!currentCard) return;
      if (typing) return;

      if (e.key === 'r' || e.key === 'R') {
        e.preventDefault();
        onPronounce(currentCard.data.word.word);
        return;
      }
      if (isNewLearn) {
        if (e.key === ' ' || e.key === 'Enter') {
          e.preventDefault();
          handleNewLearn(false);
        } else if (e.key === 'h' || e.key === 'H' || e.key === '1') {
          e.preventDefault();
          handleNewLearn(true);
        }
        return;
      }
      if (effectiveMode === 'FLASHCARD') {
        if (!revealed && (e.key === ' ' || e.key === 'Enter')) {
          e.preventDefault();
          setRevealed(true);
        } else if (revealed) {
          if (e.key === '1') handleRating('FORGOT');
          else if (e.key === '2') handleRating('FUZZY');
          else if (e.key === '3' || e.key === ' ' || e.key === 'Enter') {
            e.preventDefault();
            handleRating('KNOWN');
          }
        }
      } else if (effectiveMode === 'QUIZ') {
        if (!selectedQuiz) {
          const idx = ['1', '2', '3', '4'].indexOf(e.key);
          if (idx >= 0 && quizOptions[idx]) {
            setSelectedQuiz(quizOptions[idx]);
            onPronounce(currentCard.data.word.word, true);
          }
        } else if (e.key === ' ' || e.key === 'Enter') {
          e.preventDefault();
          const correct = currentCard.data.word.meaning.trim() || '暂无释义';
          handleRating(selectedQuiz === correct ? 'KNOWN' : 'FORGOT');
        }
      } else if (effectiveMode === 'SPELLING' && spellingChecked && (e.key === ' ' || e.key === 'Enter')) {
        e.preventDefault();
        handleRating(spellingCorrect ? 'KNOWN' : 'FORGOT');
      } else if (effectiveMode === 'SCRAMBLE' && scrambleChecked && (e.key === ' ' || e.key === 'Enter')) {
        e.preventDefault();
        handleRating(scrambleCorrect ? 'KNOWN' : 'FORGOT');
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [
    currentCard,
    effectiveMode,
    handleNewLearn,
    handleRating,
    isNewLearn,
    onExit,
    onPronounce,
    quizOptions,
    revealed,
    scrambleChecked,
    scrambleCorrect,
    selectedQuiz,
    spellingChecked,
    spellingCorrect,
  ]);

  const displayDone = Math.min(currentIndex, queue.length);
  const word = currentCard?.data.word;
  const progress = currentCard?.data.progress;

  return (
    <div className="study-shell page-fade">
      {/* Top Bar */}
      <div className="study-topbar">
        <button className="btn-icon" onClick={onExit} title="退出学习 (Esc)">
          <X size={20} />
        </button>

        <div style={{ flex: 1 }}>
          <div style={{ textAlign: 'center', fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>
            {(() => {
              const stu = getActiveProfile(state).name;
              return isCompleted
                ? `${stu} · ${request.title} · 已完成`
                : `${stu} · ${request.title} · ${displayDone} / ${queue.length}`;
            })()}
          </div>
          <div className="progress-track" style={{ height: 5 }}>
            <div className="progress-fill" style={{ width: `${queue.length === 0 ? 0 : (displayDone / queue.length) * 100}%` }} />
          </div>
        </div>

        {isNewLearn ? (
          <span className="tag primary">新学</span>
        ) : (
          <div style={{ position: 'relative' }}>
            <button
              className="chip"
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}
              onClick={() => setMenuOpen((v) => !v)}
            >
              {STUDY_MODE_LABELS[currentMode]}
              <ChevronDown size={14} />
            </button>
            {menuOpen && (
              <div className="card" style={{ position: 'absolute', right: 0, top: 'calc(100% + 6px)', padding: 6, width: 132, zIndex: 40 }}>
                {ALL_STUDY_MODES.map((m) => (
                  <button
                    key={m}
                    className="link-row"
                    style={{
                      padding: '8px 10px',
                      fontWeight: m === currentMode ? 600 : 400,
                      color: m === currentMode ? 'var(--primary)' : undefined,
                    }}
                    onClick={() => {
                      delete resolvedByIndexRef.current[currentIndex];
                      setCurrentMode(m);
                      setMenuOpen(false);
                    }}
                  >
                    {STUDY_MODE_LABELS[m]}
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {/* Body */}
      {initialCards.length === 0 ? (
        <div style={{ textAlign: 'center', padding: '100px 24px', color: 'var(--text-secondary)' }}>
          <CheckCircle2 size={46} color="var(--primary)" style={{ marginBottom: 14, opacity: 0.8 }} />
          <h3 style={{ color: 'var(--text)', fontSize: 18, marginBottom: 8 }}>
            {isMistakeDrill
              ? '当前没有待重练的错题'
              : request.sessionType === 'MIXED_REVIEW'
                ? '还没有已学单词'
                : isNewLearn
                  ? '当前词库已全部学完'
                  : '暂无可学习的单词'}
          </h3>
          <p style={{ fontSize: 13, marginBottom: 20 }}>
            {isMistakeDrill
              ? '巩固时答错或新学时标为重点的词会自动汇集到这里。'
              : request.sessionType === 'MIXED_REVIEW'
                ? '先去「新学模式」认识第一组新词，再来混合复习巩固吧。'
                : '可以切换词库或导入新词表。'}
          </p>
          <button className="btn btn-primary" onClick={onExit}>返回</button>
        </div>
      ) : isCompleted ? (
        <div style={{ display: 'grid', placeItems: 'center', flex: 1 }}>
          <div className="card" style={{ maxWidth: 440, width: '100%', padding: 30, textAlign: 'center' }}>
            <div
              style={{
                width: 60,
                height: 60,
                borderRadius: '50%',
                background: 'var(--known-bg)',
                color: 'var(--known)',
                display: 'inline-grid',
                placeItems: 'center',
                marginBottom: 14,
              }}
            >
              <CheckCircle2 size={30} />
            </div>
            <h2 style={{ fontSize: 24, fontWeight: 600, marginBottom: 6 }}>
              {isNewLearn ? '新词初学完成' : '本轮巩固完成'}
            </h2>
            <p style={{ fontSize: 13, color: 'var(--text-secondary)', marginBottom: 24 }}>
              {isNewLearn ? '建议趁热打铁，用选义 / 拼词 / 拼写混合巩固一遍' : '静心坚持，又向前迈出扎实一步'}
            </p>
            <div className="metrics-row" style={{ marginBottom: 22 }}>
              <div>
                <div className="metric-value" style={{ fontSize: 26, color: 'var(--primary)' }}>{initialCards.length}</div>
                <div className="metric-label">{isNewLearn ? '新学单词' : '巩固词数'}</div>
              </div>
              {!isNewLearn ? (
                <>
                  <div>
                    <div className="metric-value" style={{ fontSize: 26, color: 'var(--primary)' }}>
                      {totalAnswers === 0 ? 100 : Math.round((correctAnswers * 100) / totalAnswers)}%
                    </div>
                    <div className="metric-label">正确率</div>
                  </div>
                  <div>
                    <div className="metric-value" style={{ fontSize: 26, color: 'var(--primary)' }}>{requeuedCount}</div>
                    <div className="metric-label">换题巩固</div>
                  </div>
                </>
              ) : (
                <div style={{ gridColumn: 'span 2' }}>
                  <div className="metric-value" style={{ fontSize: 26, color: 'var(--fuzzy)' }}>
                    {Math.max(0, totalAnswers - correctAnswers)}
                  </div>
                  <div className="metric-label">标为重点</div>
                </div>
              )}
            </div>
            {graduatedCount > 0 && (
              <div style={{ marginBottom: 16 }}>
                <span className="tag known">本轮已攻克 {graduatedCount} 个错题</span>
              </div>
            )}
            {isNewLearn ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <button className="btn btn-primary" style={{ height: 48 }} onClick={onLaunchMixedReview}>
                  立即进入混合复习巩固
                </button>
                <button className="btn btn-outline" style={{ height: 44 }} onClick={onExit}>
                  先返回首页
                </button>
              </div>
            ) : (
              <button className="btn btn-primary" style={{ width: '100%', height: 46 }} onClick={onExit}>
                返回
              </button>
            )}
          </div>
        </div>
      ) : (
        currentCard && word && progress && (
          <div className="study-grid">
            {/* Left main interactive card */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              {!isNewLearn && (currentMode === 'MIXED' || currentCard.isRequeued || progress.isInMistakeBook) && (
                <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                  {currentMode === 'MIXED' && (
                    <span className="tag primary">混合巩固 · {STUDY_MODE_LABELS[effectiveMode]}</span>
                  )}
                  {currentCard.isRequeued && <span className="tag fuzzy">换题型巩固</span>}
                  {progress.isInMistakeBook && (
                    <>
                      <span className="tag mistake">错 {progress.mistakeCount} 次</span>
                      <div className="dots" style={{ marginLeft: 'auto' }}>
                        {Array.from({ length: state.settings.mistakeGraduationStreak }).map((_, i) => (
                          <span key={i} className={`dot ${i < progress.consecutiveCorrectInMistake ? 'filled' : ''}`} />
                        ))}
                      </div>
                    </>
                  )}
                </div>
              )}

              {/* NEW LEARN */}
              {isNewLearn ? (
                <>
                  <div className="card" style={{ padding: 34 }}>
                    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
                      <span className="tag primary" style={{ marginBottom: 14 }}>先认识这个词</span>
                      <div className="study-word">{word.word}</div>
                      {word.phonetic && <div className="study-phonetic">{word.phonetic}</div>}
                      <button
                        className="btn btn-soft"
                        style={{ marginTop: 14, borderRadius: 99, padding: '8px 16px' }}
                        onClick={() => onPronounce(word.word)}
                      >
                        <Volume2 size={16} />
                        发音 (R)
                      </button>
                    </div>
                    <div className="divider" style={{ margin: '24px 0' }} />
                    <MeaningBlock word={word} />
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '0.42fr 0.58fr', gap: 12 }}>
                    <button className="btn btn-outline" style={{ height: 52, color: 'var(--fuzzy)' }} onClick={() => handleNewLearn(true)}>
                      有点难，加重点 (H)
                    </button>
                    <button className="btn btn-primary" style={{ height: 52, fontSize: 15 }} onClick={() => handleNewLearn(false)}>
                      记住了，下一个 (Space)
                    </button>
                  </div>
                </>
              ) : effectiveMode === 'FLASHCARD' ? (
                <>
                  <div
                    className="card clickable"
                    style={{ padding: 34 }}
                    onClick={() => !revealed && setRevealed(true)}
                  >
                    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center' }}>
                      <div className="study-word">{word.word}</div>
                      {(state.settings.showPhoneticOnFront || revealed) && word.phonetic && (
                        <div className="study-phonetic">{word.phonetic}</div>
                      )}
                      <button
                        className="btn btn-soft"
                        style={{ marginTop: 14, borderRadius: 99, padding: '8px 16px' }}
                        onClick={(e) => {
                          e.stopPropagation();
                          onPronounce(word.word);
                        }}
                      >
                        <Volume2 size={16} />
                        发音 (R)
                      </button>
                    </div>
                    {revealed ? (
                      <>
                        <div className="divider" style={{ margin: '24px 0' }} />
                        <MeaningBlock word={word} />
                      </>
                    ) : (
                      <div style={{ textAlign: 'center', marginTop: 44, fontSize: 12, color: 'var(--text-muted)' }}>
                        回想意思后点击卡片或按 Space 显示释义
                      </div>
                    )}
                  </div>
                  {!revealed ? (
                    <button className="btn btn-primary" style={{ height: 50 }} onClick={() => setRevealed(true)}>
                      显示释义 (Space)
                    </button>
                  ) : (
                    <div className="rating-bar">
                      <button className="rating-btn forgot" onClick={() => handleRating('FORGOT')}>不认识 (1)</button>
                      <button className="rating-btn fuzzy" onClick={() => handleRating('FUZZY')}>模糊 (2)</button>
                      <button className="rating-btn known" onClick={() => handleRating('KNOWN')}>认识 (3)</button>
                    </div>
                  )}
                </>
              ) : effectiveMode === 'QUIZ' ? (
                <>
                  <div className="card" style={{ padding: 28, textAlign: 'center' }}>
                    <div className="study-word">{word.word}</div>
                    {word.phonetic && <div className="study-phonetic">{word.phonetic}</div>}
                    <button className="btn-icon" style={{ marginTop: 10 }} onClick={() => onPronounce(word.word)}>
                      <Volume2 size={18} color="var(--primary)" />
                    </button>
                  </div>
                  <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                    {quizOptions.map((opt, idx) => {
                      const correctMeaning = word.meaning.trim() || '暂无释义';
                      const isCorrect = opt === correctMeaning;
                      const isPicked = selectedQuiz === opt;
                      const cls =
                        selectedQuiz === null ? '' : isCorrect ? 'correct' : isPicked ? 'wrong' : '';
                      return (
                        <button
                          key={opt}
                          className={`quiz-option ${cls}`}
                          disabled={selectedQuiz !== null}
                          onClick={() => {
                            setSelectedQuiz(opt);
                            onPronounce(word.word, true);
                          }}
                        >
                          <span className="kbd-hint">{idx + 1}</span>
                          <span>{opt}</span>
                        </button>
                      );
                    })}
                  </div>
                  {selectedQuiz && (
                    <>
                      {word.exampleEn && (
                        <div className="card" style={{ padding: 16 }}>
                          <div style={{ fontSize: 14 }}>{word.exampleEn}</div>
                          {word.exampleZh && (
                            <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 4 }}>{word.exampleZh}</div>
                          )}
                        </div>
                      )}
                      {(() => {
                        const ok = selectedQuiz === (word.meaning.trim() || '暂无释义');
                        return (
                          <button
                            className={`btn ${ok ? 'btn-known' : 'btn-mistake'}`}
                            style={{ height: 50 }}
                            onClick={() => handleRating(ok ? 'KNOWN' : 'FORGOT')}
                          >
                            {ok ? '答对了，下一个 (Space)' : '加入错题，换题型巩固 (Space)'}
                          </button>
                        );
                      })()}
                    </>
                  )}
                </>
              ) : effectiveMode === 'SPELLING' ? (
                <>
                  <div className="card" style={{ padding: 28 }}>
                    {word.partOfSpeech && <span className="tag primary" style={{ marginBottom: 10 }}>{word.partOfSpeech}</span>}
                    <div style={{ fontSize: 22, fontWeight: 600, marginBottom: 6 }}>
                      {word.meaning || '请根据发音拼写单词'}
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 18 }}>
                      {word.phonetic && <span style={{ color: 'var(--text-secondary)' }}>{word.phonetic}</span>}
                      <button className="btn-icon" onClick={() => onPronounce(word.word)} title="发音">
                        <Volume2 size={17} color="var(--primary)" />
                      </button>
                    </div>
                    <input
                      className="input"
                      autoFocus
                      disabled={spellingChecked}
                      value={spellingInput}
                      onChange={(e) => setSpellingInput(e.target.value)}
                      placeholder="输入英文拼写，按回车核对…"
                      style={{ fontSize: 18, padding: '12px 14px' }}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter' && !spellingChecked && spellingInput.trim()) {
                          e.preventDefault();
                          checkSpelling();
                        }
                      }}
                    />
                    {spellingChecked && (
                      <div
                        style={{
                          marginTop: 16,
                          padding: 14,
                          borderRadius: 12,
                          background: spellingCorrect ? 'var(--known-bg)' : 'var(--mistake-bg)',
                          color: spellingCorrect ? 'var(--known)' : 'var(--mistake)',
                        }}
                      >
                        <div style={{ fontWeight: 600, fontSize: 15 }}>
                          {spellingCorrect ? '拼写正确' : `正确拼写：${word.word}`}
                        </div>
                        {word.exampleEn && (
                          <div style={{ fontSize: 13, color: 'var(--text)', marginTop: 6 }}>{word.exampleEn}</div>
                        )}
                        {word.exampleZh && (
                          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>{word.exampleZh}</div>
                        )}
                      </div>
                    )}
                  </div>
                  {!spellingChecked ? (
                    <div style={{ display: 'grid', gridTemplateColumns: '0.38fr 0.62fr', gap: 12 }}>
                      <button
                        className="btn btn-outline"
                        style={{ height: 50 }}
                        onClick={() => {
                          if (hintLength < word.word.length) {
                            const next = hintLength + 1;
                            setHintLength(next);
                            setSpellingInput(word.word.slice(0, next));
                          }
                        }}
                      >
                        <Lightbulb size={16} />
                        提示 ({hintLength}/{word.word.length})
                      </button>
                      <button className="btn btn-primary" style={{ height: 50 }} disabled={!spellingInput.trim()} onClick={checkSpelling}>
                        核对拼写 (Enter)
                      </button>
                    </div>
                  ) : (
                    <button
                      className={`btn ${spellingCorrect ? 'btn-known' : 'btn-mistake'}`}
                      style={{ height: 50 }}
                      onClick={() => handleRating(spellingCorrect ? 'KNOWN' : 'FORGOT')}
                    >
                      {spellingCorrect ? '掌握了，下一个 (Space)' : '加入错题，换题型巩固 (Space)'}
                    </button>
                  )}
                </>
              ) : (
                /* SCRAMBLE */
                <>
                  <div className="card" style={{ padding: 28 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
                      <div style={{ display: 'flex', gap: 8 }}>
                        <span className="tag primary">字母重组</span>
                        {word.partOfSpeech && <span className="tag">{word.partOfSpeech}</span>}
                      </div>
                      <button className="btn-icon" onClick={() => onPronounce(word.word)}>
                        <Volume2 size={17} color="var(--primary)" />
                      </button>
                    </div>
                    <div style={{ fontSize: 21, fontWeight: 600 }}>{word.meaning || '请根据发音拼出单词'}</div>
                    {word.phonetic && (
                      <div style={{ fontSize: 14, color: 'var(--text-secondary)', marginTop: 4 }}>{word.phonetic}</div>
                    )}

                    <div className="tile-row" style={{ marginTop: 22 }}>
                      {scrambleTarget.map((_, slotIdx) => {
                        const placedId = scrambleIds[slotIdx];
                        const ch = placedId !== undefined ? scrambleMap.get(placedId) : '';
                        const cls = scrambleChecked
                          ? scrambleCorrect
                            ? 'correct'
                            : 'wrong'
                          : ch
                            ? 'filled'
                            : '';
                        return (
                          <button
                            key={slotIdx}
                            className={`letter-slot ${cls}`}
                            disabled={scrambleChecked || !ch}
                            onClick={() => setScrambleIds((prev) => prev.filter((id) => id !== placedId))}
                          >
                            {ch}
                          </button>
                        );
                      })}
                    </div>

                    <div className="divider" style={{ margin: '20px 0' }} />

                    <div className="tile-row">
                      {scramblePool.map((tile) => {
                        const used = scrambleIds.includes(tile.id);
                        return (
                          <button
                            key={tile.id}
                            className={`letter-tile ${used ? 'used' : ''}`}
                            disabled={scrambleChecked || used || scrambleIds.length >= scrambleTarget.length}
                            onClick={() => setScrambleIds((prev) => [...prev, tile.id])}
                          >
                            {tile.char}
                          </button>
                        );
                      })}
                    </div>

                    {scrambleChecked && (
                      <div
                        style={{
                          marginTop: 18,
                          padding: 14,
                          borderRadius: 12,
                          background: scrambleCorrect ? 'var(--known-bg)' : 'var(--mistake-bg)',
                          color: scrambleCorrect ? 'var(--known)' : 'var(--mistake)',
                        }}
                      >
                        <div style={{ fontWeight: 600, fontSize: 15 }}>
                          {scrambleCorrect ? '拼词正确' : `正确拼写：${word.word}`}
                        </div>
                        {word.exampleEn && (
                          <div style={{ fontSize: 13, color: 'var(--text)', marginTop: 6 }}>{word.exampleEn}</div>
                        )}
                      </div>
                    )}
                  </div>

                  {!scrambleChecked ? (
                    <div style={{ display: 'grid', gridTemplateColumns: '0.3fr 0.3fr 0.4fr', gap: 10 }}>
                      <button
                        className="btn btn-outline"
                        style={{ height: 48 }}
                        onClick={() => {
                          const slot = scrambleIds.length;
                          if (slot < scrambleTarget.length) {
                            const needed = scrambleTarget[slot];
                            const cand = scramblePool.find((t) => t.char === needed && !scrambleIds.includes(t.id));
                            if (cand) setScrambleIds((prev) => [...prev, cand.id]);
                          }
                        }}
                      >
                        提示
                      </button>
                      <button
                        className="btn btn-outline"
                        style={{ height: 48 }}
                        disabled={scrambleIds.length === 0}
                        onClick={() => setScrambleIds([])}
                      >
                        清空
                      </button>
                      <button
                        className="btn btn-primary"
                        style={{ height: 48 }}
                        disabled={scrambleIds.length !== scrambleTarget.length}
                        onClick={checkScramble}
                      >
                        核对
                      </button>
                    </div>
                  ) : (
                    <button
                      className={`btn ${scrambleCorrect ? 'btn-known' : 'btn-mistake'}`}
                      style={{ height: 50 }}
                      onClick={() => handleRating(scrambleCorrect ? 'KNOWN' : 'FORGOT')}
                    >
                      {scrambleCorrect ? '掌握了，下一个 (Space)' : '加入错题，换题型巩固 (Space)'}
                    </button>
                  )}
                </>
              )}
            </div>

            {/* Right panel: rhythm & personal note */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              <div className="card">
                <h3 style={{ fontSize: 15, fontWeight: 600, marginBottom: 10 }}>
                  {isNewLearn ? '新学进度' : '本轮节奏'}
                </h3>
                <p style={{ fontSize: 13, color: 'var(--text-secondary)' }}>
                  {isNewLearn
                    ? `已认识 ${totalAnswers} / ${initialCards.length} 词，学完后可一键进入混合复习巩固`
                    : `已完成 ${totalAnswers} 次作答 · 正确 ${correctAnswers} 次`}
                </p>
                {!isNewLearn && requeuedCount > 0 && (
                  <p style={{ fontSize: 12, color: 'var(--fuzzy)', marginTop: 6 }}>
                    已换题型重排巩固 {requeuedCount} 次
                  </p>
                )}
              </div>

              <div className="card">
                <div style={{ display: 'flex', alignItems: 'center', gap: 6, marginBottom: 10 }}>
                  <Edit3 size={16} color="var(--primary)" />
                  <h3 style={{ fontSize: 15, fontWeight: 600 }}>个人助记备注</h3>
                </div>
                <textarea
                  className="textarea"
                  value={noteDraft}
                  onChange={(e) => setNoteDraft(e.target.value)}
                  placeholder="写下词根联想或易混词对比…"
                />
                <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 10 }}>
                  <button
                    className="btn btn-primary"
                    style={{ padding: '7px 14px', fontSize: 13 }}
                    onClick={() => {
                      onUpdateNote(word.id, noteDraft.trim());
                      setQueue((prev) =>
                        prev.map((c, idx) =>
                          idx === currentIndex
                            ? { ...c, data: { ...c.data, word: { ...c.data.word, note: noteDraft.trim() } } }
                            : c,
                        ),
                      );
                      onToast('备注已保存');
                    }}
                  >
                    保存备注
                  </button>
                </div>
              </div>
            </div>
          </div>
        )
      )}
    </div>
  );
}

function MeaningBlock({ word }: { word: WordWithProgress['word'] }) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
        {word.partOfSpeech && <span className="tag primary">{word.partOfSpeech}</span>}
        <span style={{ fontSize: 21, fontWeight: 600 }}>{word.meaning || '暂无释义'}</span>
      </div>
      {word.exampleEn && <div style={{ fontSize: 15, lineHeight: 1.55 }}>{word.exampleEn}</div>}
      {word.exampleZh && <div style={{ fontSize: 13, color: 'var(--text-secondary)' }}>{word.exampleZh}</div>}
      {word.note && (
        <div
          style={{
            marginTop: 4,
            padding: '10px 12px',
            borderRadius: 10,
            background: 'var(--surface-variant)',
            fontSize: 12,
            color: 'var(--text-secondary)',
          }}
        >
          备注：{word.note}
        </div>
      )}
    </div>
  );
}
