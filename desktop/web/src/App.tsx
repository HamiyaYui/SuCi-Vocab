import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { hostBridge } from './bridge/hostBridge';
import { HomeView } from './components/HomeView';
import { ImportView } from './components/ImportView';
import { MatchView } from './components/MatchView';
import { MistakesView } from './components/MistakesView';
import { PhotoScanView } from './components/PhotoScanView';
import { ProfileModal } from './components/ProfileModal';
import { SettingsView } from './components/SettingsView';
import { Sidebar } from './components/Sidebar';
import { StudyView } from './components/StudyView';
import { WordbookView } from './components/WordbookView';
import { ImportedWordCandidate } from './domain/importer';
import { evaluateNewLearn, evaluateReview } from './domain/spacedRepetition';
import {
  commitImportIntoState,
  commitPhotoScanIntoState,
  computeProfileSummaries,
  computeWordbookSummaries,
  createProfileInState,
  deleteProfileInState,
  deleteWordFromState,
  deleteWordbookFromState,
  getActiveProfile,
  getActiveProgressMap,
  incrementTodayLogForActiveProfile,
  resetProfileProgressInState,
  setActiveProfileWordbookInState,
  switchProfileInState,
  updateProfileInState,
  upsertActiveProgressInState,
} from './domain/store';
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

type OverlayState =
  | { kind: 'STUDY'; req: StudyLaunchRequest }
  | { kind: 'IMPORT' }
  | { kind: 'PHOTO_SCAN' }
  | null;

export function App() {
  const [state, setState] = useState<AppDatabaseState | null>(null);
  const [currentTab, setCurrentTab] = useState<MainTab>('HOME');
  const [overlay, setOverlay] = useState<OverlayState>(null);
  const [preselectBookId, setPreselectBookId] = useState<number | null>(null);
  const [showProfileModal, setShowProfileModal] = useState(false);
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

  const activeProfile = useMemo(() => (state ? getActiveProfile(state) : null), [state]);
  const profileSummaries = useMemo(() => (state ? computeProfileSummaries(state) : []), [state]);
  const wordbooks = useMemo(() => (state ? computeWordbookSummaries(state) : []), [state]);
  const activeBook = useMemo(() => {
    if (!state || !activeProfile || wordbooks.length === 0) return null;
    const preferredId = activeProfile.activeWordbookId > 0 ? activeProfile.activeWordbookId : state.settings.activeWordbookId;
    return wordbooks.find((b) => b.id === preferredId) ?? wordbooks[0];
  }, [state, activeProfile, wordbooks]);
  const totalMistakes = useMemo(
    () =>
      state
        ? Object.values(getActiveProgressMap(state)).filter((p) => p.isInMistakeBook).length
        : 0,
    [state],
  );

  const handleRecordNewLearn = useCallback(
    (card: WordWithProgress, markAsDifficult: boolean) => {
      commitState((prev) => {
        const cur = getActiveProgressMap(prev)[card.word.id] ?? defaultProgress(card.word.id);
        const outcome = evaluateNewLearn(cur, markAsDifficult);
        const updated = upsertActiveProgressInState(prev, card.word.id, outcome.updatedProgress);
        return {
          ...updated,
          studyLogsByProfile: outcome.wasNewWord
            ? incrementTodayLogForActiveProfile(prev, 'new')
            : prev.studyLogsByProfile,
        };
      });
    },
    [commitState],
  );

  const handleRecordReview = useCallback(
    (card: WordWithProgress, rating: RecallRating, isMistakeDrill: boolean) => {
      const cur = state ? getActiveProgressMap(state)[card.word.id] ?? card.progress : card.progress;
      const outcome = evaluateReview(cur, rating, isMistakeDrill, state?.settings.mistakeGraduationStreak ?? 3);
      commitState((prev) => {
        const latest = getActiveProgressMap(prev)[card.word.id] ?? defaultProgress(card.word.id);
        const o = evaluateReview(latest, rating, isMistakeDrill, prev.settings.mistakeGraduationStreak);
        const updated = upsertActiveProgressInState(prev, card.word.id, o.updatedProgress);
        return {
          ...updated,
          studyLogsByProfile: incrementTodayLogForActiveProfile(
            prev,
            isMistakeDrill ? 'mistake' : o.wasNewWord ? 'new' : 'review',
          ),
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

  const handleSelectActiveBook = useCallback(
    (bookId: number) => {
      commitState((prev) => setActiveProfileWordbookInState(prev, bookId));
    },
    [commitState],
  );

  const handleSwitchProfile = useCallback(
    (profileId: number) => {
      const targetName = state?.profiles.find((p) => p.id === profileId)?.name;
      commitState((prev) => switchProfileInState(prev, profileId));
      if (targetName) showToast(`已切换至「${targetName}」`);
    },
    [commitState, state, showToast],
  );

  const handleCreateProfile = useCallback(
    (name: string, note: string) => {
      commitState((prev) => createProfileInState(prev, name, note, true).nextState);
      showToast(`已创建并切换至「${name.trim()}」`);
    },
    [commitState, showToast],
  );

  const handleUpdateProfile = useCallback(
    (profileId: number, name: string, note: string) => {
      commitState((prev) => updateProfileInState(prev, profileId, name, note));
      showToast(`已更新档案「${name.trim()}」`);
    },
    [commitState, showToast],
  );

  const handleResetProfile = useCallback(
    (profileId: number) => {
      const targetName = state?.profiles.find((p) => p.id === profileId)?.name ?? '';
      commitState((prev) => resetProfileProgressInState(prev, profileId));
      showToast(targetName ? `已清空「${targetName}」的学习进度与错题本` : '已清空学习进度');
    },
    [commitState, state, showToast],
  );

  const handleDeleteProfile = useCallback(
    (profileId: number) => {
      const targetName = state?.profiles.find((p) => p.id === profileId)?.name ?? '';
      let ok = false;
      commitState((prev) => {
        const res = deleteProfileInState(prev, profileId);
        ok = res.deleted;
        return res.nextState;
      });
      showToast(ok ? (targetName ? `已删除档案「${targetName}」` : '已删除档案') : '至少需要保留一个学生档案');
    },
    [commitState, state, showToast],
  );

  if (!state || !activeProfile) {
    return (
      <div style={{ display: 'grid', placeItems: 'center', height: '100%', color: 'var(--text-secondary)' }}>
        正在准备核心词库…
      </div>
    );
  }

  return (
    <div className="app-shell">
      {!overlay && (
        <Sidebar
          currentTab={currentTab}
          mistakeCount={totalMistakes}
          activeProfile={activeProfile}
          profileCount={profileSummaries.length}
          onSelect={setCurrentTab}
          onOpenProfiles={() => setShowProfileModal(true)}
        />
      )}
      <main className="main-pane">
        {overlay?.kind === 'STUDY' ? (
          <StudyView
            key={`${state.activeProfileId}:${overlay.req.sessionType}:${overlay.req.wordbookId}:${overlay.req.initialMode}`}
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
        ) : overlay?.kind === 'PHOTO_SCAN' ? (
          <PhotoScanView
            state={state}
            wordbooks={wordbooks}
            onBack={() => setOverlay(null)}
            onOpenProfiles={() => setShowProfileModal(true)}
            onUpdateSettings={handleUpdateSettings}
            onPronounce={(w) => pronounce(w)}
            onCommit={(items, newBookName, category, mergeBookId, smartMatchExistingCards, addToMistakeBook) => {
              let resultSummary = '';
              commitState((prev) => {
                const res = commitPhotoScanIntoState(
                  prev,
                  items,
                  newBookName,
                  category,
                  mergeBookId,
                  smartMatchExistingCards,
                  addToMistakeBook,
                );
                const stu = getActiveProfile(prev).name;
                const details: string[] = [];
                if (res.matchedExisting > 0) details.push(`关联已有 ${res.matchedExisting} 张词卡`);
                if (res.added > 0) details.push(`新增 ${res.added} 词`);
                resultSummary = `已导入 ${items.length} 词${details.length ? `（${details.join('、')}）` : ''}${addToMistakeBook ? `，已加入「${stu}」错题本` : ''}`;
                return res.nextState;
              });
              setOverlay(null);
              setCurrentTab('MISTAKES');
              if (resultSummary) showToast(resultSummary);
            }}
            onToast={showToast}
          />
        ) : currentTab === 'HOME' ? (
          <HomeView
            state={state}
            wordbooks={wordbooks}
            activeBook={activeBook}
            totalMistakes={totalMistakes}
            onSelectActiveBook={handleSelectActiveBook}
            onStartStudy={(req) => setOverlay({ kind: 'STUDY', req })}
            onOpenImport={() => setOverlay({ kind: 'IMPORT' })}
            onOpenPhotoScan={() => setOverlay({ kind: 'PHOTO_SCAN' })}
            onOpenWordbooks={() => setCurrentTab('WORDBOOK')}
            onOpenProfiles={() => setShowProfileModal(true)}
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
              handleSelectActiveBook(id);
              showToast('已设为当前学习词库');
            }}
            onDeleteBook={(id) => {
              commitState((prev) => deleteWordbookFromState(prev, id));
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
                };
              });
              showToast(`已添加「${word.trim()}」`);
            }}
            onDeleteWord={(wordId) => {
              commitState((prev) => deleteWordFromState(prev, wordId));
              showToast('已删除单词');
            }}
            onToggleMistake={(wordId, add) => {
              commitState((prev) => {
                const cur = getActiveProgressMap(prev)[wordId] ?? defaultProgress(wordId);
                return upsertActiveProgressInState(
                  prev,
                  wordId,
                  add
                    ? { ...cur, isInMistakeBook: true, mistakeCount: Math.max(1, cur.mistakeCount + 1), consecutiveCorrectInMistake: 0, lastMistakeAt: Date.now() }
                    : { ...cur, isInMistakeBook: false, consecutiveCorrectInMistake: 0 },
                );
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
                const cur = getActiveProgressMap(prev)[wordId] ?? defaultProgress(wordId);
                return upsertActiveProgressInState(prev, wordId, {
                  ...cur,
                  isInMistakeBook: false,
                  consecutiveCorrectInMistake: 0,
                });
              });
              showToast('已标记掌握并移出错题本');
            }}
            onPronounce={(w) => pronounce(w)}
            onOpenProfiles={() => setShowProfileModal(true)}
            onOpenPhotoScan={() => setOverlay({ kind: 'PHOTO_SCAN' })}
            onToast={showToast}
          />
        ) : (
          <SettingsView
            settings={state.settings}
            profiles={profileSummaries}
            activeProfileId={activeProfile.id}
            onSwitchProfile={handleSwitchProfile}
            onOpenProfiles={() => setShowProfileModal(true)}
            onUpdateSettings={handleUpdateSettings}
            onPronounce={(w) => pronounce(w)}
            onToast={showToast}
          />
        )}
      </main>
      {showProfileModal && (
        <ProfileModal
          profiles={profileSummaries}
          activeProfileId={activeProfile.id}
          onClose={() => setShowProfileModal(false)}
          onSwitch={handleSwitchProfile}
          onCreate={handleCreateProfile}
          onUpdate={handleUpdateProfile}
          onReset={handleResetProfile}
          onDelete={handleDeleteProfile}
        />
      )}
      {toastMsg && <div className="toast">{toastMsg}</div>}
    </div>
  );
}
