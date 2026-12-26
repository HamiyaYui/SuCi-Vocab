import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { hostBridge } from './bridge/hostBridge';
import { HomeView } from './components/HomeView';
import { ImportView } from './components/ImportView';
import { MatchView } from './components/MatchView';
import { MistakesView } from './components/MistakesView';
import { SettingsView } from './components/SettingsView';
import { Sidebar } from './components/Sidebar';
import { StudyView } from './components/StudyView';
import { WordbookView } from './components/WordbookView';
import { ImportedWordCandidate } from './domain/importer';
import { evaluateNewLearn, evaluateReview } from './domain/spacedRepetition';
import { commitImportIntoState, computeWordbookSummaries, incrementTodayLog } from './domain/store';
import {
  AppDatabaseState,
  DuplicateStrategy,
  MainTab,
  RecallRating,
  StudyLaunchRequest,
  UserSettings,
  WordWithProgress,
  WordbookCategory,
  defaultProgress,
} from './domain/types';

type OverlayState = { kind: 'STUDY'; req: StudyLaunchRequest } | { kind: 'IMPORT' } | null;

export function App() {
  const [state, setState] = useState<AppDatabaseState | null>(null);
  const [currentTab, setCurrentTab] = useState<MainTab>('HOME');
  const [overlay, setOverlay] = useState<OverlayState>(null);
  const [preselectBookId, setPreselectBookId] = useState<number | null>(null);
  const [toastMsg, setToastMsg] = useState<string | null>(null);
  const toastTimerRef = useRef<number | null>(null);

  const showToast = useCallback((msg: string) => {
    setToastMsg(msg);
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToastMsg(null), 2800);
  }, []);

  useEffect(() => {
    hostBridge.loadAppState().then((loaded) => {
      setState(loaded);
    });
  }, []);

  const commitState = useCallback((updater: (prev: AppDatabaseState) => AppDatabaseState) => {
    setState((prev) => {
      if (!prev) return prev;
      const next = updater(prev);
      hostBridge.saveAppState(next).catch(() => {});
      return next;
    });
  }, []);

  // Theme sync with native Windows title bar
  useEffect(() => {
    const mode = state?.settings.themeMode ?? 'SYSTEM';
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => {
      const dark = mode === 'DARK' || (mode === 'SYSTEM' && media.matches);
      document.documentElement.setAttribute('data-theme', dark ? 'dark' : 'light');
      hostBridge.setWindowTheme(dark).catch(() => {});
    };
    apply();
    media.addEventListener('change', apply);
    return () => media.removeEventListener('change', apply);
  }, [state?.settings.themeMode]);

  const pronounce = useCallback(
    (word: string, silent = false) => {
      if (!state) return;
      hostBridge.playPronunciation(word, state.settings.ttsAccent, state.settings.preferOnlineAudio).catch((err) => {
        if (!silent) showToast(err instanceof Error ? err.message : '未能播放发音');
      });
    },
    [state, showToast],
  );

  const wordbooks = useMemo(() => (state ? computeWordbookSummaries(state) : []), [state]);
  const activeBook = useMemo(() => {
    if (!state || wordbooks.length === 0) return null;
    return wordbooks.find((b) => b.id === state.settings.activeWordbookId) ?? wordbooks[0];
  }, [state, wordbooks]);
  const totalMistakes = useMemo(
    () => (state ? Object.values(state.progress).filter((p) => p.isInMistakeBook).length : 0),
    [state],
  );

  const handleRecordNewLearn = useCallback(
    (card: WordWithProgress, markAsDifficult: boolean) => {
      commitState((prev) => {
        const cur = prev.progress[card.word.id] ?? defaultProgress(card.word.id);
        const outcome = evaluateNewLearn(cur, markAsDifficult);
        return {
          ...prev,
          progress: { ...prev.progress, [card.word.id]: outcome.updatedProgress },
          studyLogs: outcome.wasNewWord ? incrementTodayLog(prev, 'new') : prev.studyLogs,
        };
      });
    },
    [commitState],
  );

  const handleRecordReview = useCallback(
    (card: WordWithProgress, rating: RecallRating, isMistakeDrill: boolean) => {
      const cur = state?.progress[card.word.id] ?? card.progress;
      const outcome = evaluateReview(cur, rating, isMistakeDrill, state?.settings.mistakeGraduationStreak ?? 3);
      commitState((prev) => {
        const latest = prev.progress[card.word.id] ?? defaultProgress(card.word.id);
        const o = evaluateReview(latest, rating, isMistakeDrill, prev.settings.mistakeGraduationStreak);
        return {
          ...prev,
          progress: { ...prev.progress, [card.word.id]: o.updatedProgress },
          studyLogs: incrementTodayLog(prev, isMistakeDrill ? 'mistake' : o.wasNewWord ? 'new' : 'review'),
        };
      });
      return outcome;
    },
    [commitState, state],
  );

  const handleUpdateSettings = useCallback(
    (patch: Partial<UserSettings>) => {
      commitState((prev) => ({ ...prev, settings: { ...prev.settings, ...patch } }));
    },
    [commitState],
  );

  if (!state) {
    return (
      <div style={{ display: 'grid', placeItems: 'center', height: '100%', color: 'var(--text-secondary)' }}>
        正在准备核心词库…
      </div>
    );
  }

  return (
    <div className="app-shell">
      {!overlay && (
        <Sidebar currentTab={currentTab} mistakeCount={totalMistakes} onSelect={setCurrentTab} />
      )}
      <main className="main-pane">
        {overlay?.kind === 'STUDY' ? (
          <StudyView
            key={`${overlay.req.sessionType}:${overlay.req.wordbookId}:${overlay.req.initialMode}`}
            state={state}
            request={overlay.req}
            onExit={() => setOverlay(null)}
            onLaunchMixedReview={() =>
              setOverlay({
                kind: 'STUDY',
                req: {
                  sessionType: 'MIXED_REVIEW',
                  wordbookId: overlay.req.wordbookId,
                  initialMode: 'MIXED',
                  title: '混合复习巩固',
                },
              })
            }
            onPronounce={pronounce}
            onRecordNewLearn={handleRecordNewLearn}
            onRecordReview={handleRecordReview}
            onUpdateNote={(wordId, note) =>
              commitState((prev) => ({
                ...prev,
                words: prev.words.map((w) => (w.id === wordId ? { ...w, note } : w)),
              }))
            }
            onToast={showToast}
          />
        ) : overlay?.kind === 'IMPORT' ? (
          <ImportView
            wordbooks={wordbooks}
            onBack={() => setOverlay(null)}
            onCommit={(
              candidates: ImportedWordCandidate[],
              newBookName: string,
              category: WordbookCategory,
              mergeBookId: number | null,
              strategy: DuplicateStrategy,
            ) => {
              let resultSummary = '';
              let targetId: number | null = null;
              commitState((prev) => {
                const res = commitImportIntoState(prev, candidates, newBookName, category, mergeBookId, strategy);
                resultSummary = `导入完成：新增 ${res.added} 词，更新 ${res.updated} 词，跳过 ${res.skipped} 词`;
                targetId = res.targetBookId;
                return res.nextState;
              });
              setOverlay(null);
              if (targetId !== null) setPreselectBookId(targetId);
              setCurrentTab('WORDBOOK');
              if (resultSummary) showToast(resultSummary);
            }}
          />
        ) : currentTab === 'HOME' ? (
          <HomeView
            state={state}
            wordbooks={wordbooks}
            activeBook={activeBook}
            totalMistakes={totalMistakes}
            onSelectActiveBook={(id) => handleUpdateSettings({ activeWordbookId: id })}
            onStartStudy={(req) => setOverlay({ kind: 'STUDY', req })}
            onOpenImport={() => setOverlay({ kind: 'IMPORT' })}
            onOpenWordbooks={() => setCurrentTab('WORDBOOK')}
          />
        ) : currentTab === 'MATCH' ? (
          <MatchView
            state={state}
            wordbooks={wordbooks}
            onPronounce={pronounce}
            onRecordReview={(card, rating, isMistake) => {
              handleRecordReview(card, rating, isMistake);
            }}
          />
        ) : currentTab === 'WORDBOOK' ? (
          <WordbookView
            state={state}
            wordbooks={wordbooks}
            preselectedBookId={preselectBookId}
            onClearPreselect={() => setPreselectBookId(null)}
            onSetActiveBook={(id) => {
              handleUpdateSettings({ activeWordbookId: id });
              showToast('已设为当前学习词库');
            }}
            onDeleteBook={(id) => {
              commitState((prev) => {
                const removedWordIds = new Set(prev.words.filter((w) => w.wordbookId === id).map((w) => w.id));
                const nextProgress = { ...prev.progress };
                for (const wid of removedWordIds) delete nextProgress[wid];
                return {
                  ...prev,
                  wordbooks: prev.wordbooks.filter((b) => b.id !== id),
                  words: prev.words.filter((w) => w.wordbookId !== id),
                  progress: nextProgress,
                  settings: prev.settings.activeWordbookId === id ? { ...prev.settings, activeWordbookId: -1 } : prev.settings,
                };
              });
              showToast('已删除词库');
            }}
            onAddWord={(bookId, word, phonetic, pos, meaning, exampleEn, exampleZh) => {
              commitState((prev) => {
                const id = prev.nextWordId;
                return {
                  ...prev,
                  nextWordId: id + 1,
                  words: [
                    ...prev.words,
                    {
                      id,
                      wordbookId: bookId,
                      word: word.trim(),
                      phonetic: phonetic.trim(),
                      partOfSpeech: pos.trim(),
                      meaning: meaning.trim(),
                      exampleEn: exampleEn.trim(),
                      exampleZh: exampleZh.trim(),
                      note: '',
                      createdAt: Date.now(),
                    },
                  ],
                  progress: { ...prev.progress, [id]: defaultProgress(id) },
                };
              });
              showToast(`已添加「${word.trim()}」`);
            }}
            onDeleteWord={(wordId) => {
              commitState((prev) => {
                const nextProgress = { ...prev.progress };
                delete nextProgress[wordId];
                return { ...prev, words: prev.words.filter((w) => w.id !== wordId), progress: nextProgress };
              });
              showToast('已删除单词');
            }}
            onToggleMistake={(wordId, add) => {
              commitState((prev) => {
                const cur = prev.progress[wordId] ?? defaultProgress(wordId);
                return {
                  ...prev,
                  progress: {
                    ...prev.progress,
                    [wordId]: add
                      ? { ...cur, isInMistakeBook: true, mistakeCount: Math.max(1, cur.mistakeCount + 1), consecutiveCorrectInMistake: 0, lastMistakeAt: Date.now() }
                      : { ...cur, isInMistakeBook: false, consecutiveCorrectInMistake: 0 },
                  },
                };
              });
              showToast(add ? '已加入错题本' : '已移出错题本');
            }}
            onStartStudy={(req) => setOverlay({ kind: 'STUDY', req })}
            onOpenImport={() => setOverlay({ kind: 'IMPORT' })}
            onPronounce={(w) => pronounce(w)}
            onToast={showToast}
          />
        ) : currentTab === 'MISTAKES' ? (
          <MistakesView
            state={state}
            wordbooks={wordbooks}
            onStartStudy={(req) => setOverlay({ kind: 'STUDY', req })}
            onMarkGraduated={(wordId) => {
              commitState((prev) => {
                const cur = prev.progress[wordId] ?? defaultProgress(wordId);
                return {
                  ...prev,
                  progress: { ...prev.progress, [wordId]: { ...cur, isInMistakeBook: false, consecutiveCorrectInMistake: 0 } },
                };
              });
              showToast('已标记掌握并移出错题本');
            }}
            onPronounce={(w) => pronounce(w)}
            onToast={showToast}
          />
        ) : (
          <SettingsView
            settings={state.settings}
            onUpdateSettings={handleUpdateSettings}
            onPronounce={(w) => pronounce(w)}
            onToast={showToast}
          />
        )}
      </main>
      {toastMsg && <div className="toast">{toastMsg}</div>}
    </div>
  );
}
