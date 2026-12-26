import {
  AppDatabaseState,
  DuplicateStrategy,
  ProfileSummary,
  SessionType,
  StudyLogRecord,
  UserProfileRecord,
  WordProgressRecord,
  WordRecord,
  WordWithProgress,
  WordbookCategory,
  WordbookSummary,
  defaultProgress,
  defaultSettings,
  todayDateKey,
} from './types';
import { ImportedWordCandidate } from './importer';
import { shuffleArray } from './funStudyHelpers';

// ----- State normalization & v1 -> v2 migration -----

export function createEmptyAppState(now = Date.now()): AppDatabaseState {
  return {
    version: 2,
    nextWordbookId: 1,
    nextWordId: 1,
    nextProfileId: 2,
    activeProfileId: 1,
    profiles: [
      {
        id: 1,
        name: '默认用户',
        note: '',
        activeWordbookId: -1,
        createdAt: now,
      },
    ],
    wordbooks: [],
    words: [],
    progressByProfile: { 1: {} },
    studyLogsByProfile: { 1: {} },
    settings: defaultSettings(),
  };
}

export function normalizeAppState(raw: unknown): AppDatabaseState {
  if (!raw || typeof raw !== 'object') {
    return createEmptyAppState();
  }
  const obj = raw as Record<string, unknown>;
  const settings = {
    ...defaultSettings(),
    ...(obj.settings && typeof obj.settings === 'object' ? (obj.settings as Record<string, unknown>) : {}),
  };

  const wordbooks = Array.isArray(obj.wordbooks) ? (obj.wordbooks as AppDatabaseState['wordbooks']) : [];
  const words = Array.isArray(obj.words) ? (obj.words as AppDatabaseState['words']) : [];

  let profiles: UserProfileRecord[] = Array.isArray(obj.profiles)
    ? (obj.profiles as UserProfileRecord[]).filter((p) => p && typeof p === 'object')
    : [];

  if (profiles.length === 0) {
    profiles = [
      {
        id: 1,
        name: '默认用户',
        note: '',
        activeWordbookId: typeof settings.activeWordbookId === 'number' ? settings.activeWordbookId : -1,
        createdAt: Date.now(),
      },
    ];
  } else {
    profiles = profiles.map((p, idx) => ({
      id: Number(p.id) > 0 ? Number(p.id) : idx + 1,
      name: typeof p.name === 'string' && p.name.trim() ? p.name.trim() : `学生 ${idx + 1}`,
      note: typeof p.note === 'string' ? p.note : '',
      activeWordbookId: typeof p.activeWordbookId === 'number' ? p.activeWordbookId : -1,
      createdAt: typeof p.createdAt === 'number' ? p.createdAt : Date.now(),
    }));
  }

  const maxProfileId = profiles.reduce((m, p) => Math.max(m, p.id), 0);
  const rawNextProfileId = typeof obj.nextProfileId === 'number' ? obj.nextProfileId : 1;
  const nextProfileId = rawNextProfileId > maxProfileId ? rawNextProfileId : maxProfileId + 1;

  const firstId = profiles[0].id;
  const activeProfileId = profiles.some((p) => p.id === obj.activeProfileId)
    ? Number(obj.activeProfileId)
    : firstId;

  const progressByProfile: Record<number, Record<number, WordProgressRecord>> = {};
  if (obj.progressByProfile && typeof obj.progressByProfile === 'object') {
    for (const [k, v] of Object.entries(obj.progressByProfile as Record<string, unknown>)) {
      const pid = Number(k);
      if (Number.isFinite(pid) && v && typeof v === 'object') {
        progressByProfile[pid] = { ...(v as Record<number, WordProgressRecord>) };
      }
    }
  } else if (obj.progress && typeof obj.progress === 'object') {
    progressByProfile[firstId] = { ...(obj.progress as Record<number, WordProgressRecord>) };
  }

  const studyLogsByProfile: Record<number, Record<string, StudyLogRecord>> = {};
  if (obj.studyLogsByProfile && typeof obj.studyLogsByProfile === 'object') {
    for (const [k, v] of Object.entries(obj.studyLogsByProfile as Record<string, unknown>)) {
      const pid = Number(k);
      if (Number.isFinite(pid) && v && typeof v === 'object') {
        studyLogsByProfile[pid] = { ...(v as Record<string, StudyLogRecord>) };
      }
    }
  } else if (obj.studyLogs && typeof obj.studyLogs === 'object') {
    studyLogsByProfile[firstId] = { ...(obj.studyLogs as Record<string, StudyLogRecord>) };
  }

  for (const p of profiles) {
    if (!progressByProfile[p.id]) progressByProfile[p.id] = {};
    if (!studyLogsByProfile[p.id]) studyLogsByProfile[p.id] = {};
  }

  return {
    version: 2,
    nextWordbookId: typeof obj.nextWordbookId === 'number' ? obj.nextWordbookId : 1,
    nextWordId: typeof obj.nextWordId === 'number' ? obj.nextWordId : 1,
    nextProfileId,
    activeProfileId,
    profiles,
    wordbooks,
    words,
    progressByProfile,
    studyLogsByProfile,
    settings,
  };
}

// ----- Profile Helpers & Mutators -----

export function getActiveProfile(state: AppDatabaseState): UserProfileRecord {
  return state.profiles.find((p) => p.id === state.activeProfileId) ?? state.profiles[0];
}

export function getActiveProgressMap(
  state: AppDatabaseState,
  profileId?: number,
): Record<number, WordProgressRecord> {
  const pid = profileId ?? getActiveProfile(state).id;
  return state.progressByProfile[pid] ?? {};
}

export function getActiveStudyLogs(
  state: AppDatabaseState,
  profileId?: number,
): Record<string, StudyLogRecord> {
  const pid = profileId ?? getActiveProfile(state).id;
  return state.studyLogsByProfile[pid] ?? {};
}

export function computeProfileSummaries(state: AppDatabaseState): ProfileSummary[] {
  const existingWordIds = new Set(state.words.map((w) => w.id));
  return [...state.profiles]
    .sort((a, b) => a.createdAt - b.createdAt || a.id - b.id)
    .map((p) => {
      const pMap = state.progressByProfile[p.id] ?? {};
      let learnedWords = 0;
      let masteredWords = 0;
      let mistakeWords = 0;
      for (const rec of Object.values(pMap)) {
        if (!existingWordIds.has(rec.wordId)) continue;
        if (rec.status !== 'NEW') learnedWords++;
        if (rec.status === 'MASTERED') masteredWords++;
        if (rec.isInMistakeBook) mistakeWords++;
      }
      return {
        ...p,
        learnedWords,
        masteredWords,
        mistakeWords,
      };
    });
}

export function createProfileInState(
  state: AppDatabaseState,
  name: string,
  note = '',
  switchImmediately = true,
): { nextState: AppDatabaseState; created: UserProfileRecord } {
  const currentBookId = getActiveProfile(state).activeWordbookId;
  const id = state.nextProfileId;
  const created: UserProfileRecord = {
    id,
    name: name.trim() || '新学生',
    note: note.trim(),
    activeWordbookId: currentBookId,
    createdAt: Date.now(),
  };
  return {
    created,
    nextState: {
      ...state,
      nextProfileId: id + 1,
      activeProfileId: switchImmediately ? id : state.activeProfileId,
      profiles: [...state.profiles, created],
      progressByProfile: { ...state.progressByProfile, [id]: {} },
      studyLogsByProfile: { ...state.studyLogsByProfile, [id]: {} },
      settings: switchImmediately ? { ...state.settings, activeWordbookId: created.activeWordbookId } : state.settings,
    },
  };
}

export function switchProfileInState(state: AppDatabaseState, profileId: number): AppDatabaseState {
  const target = state.profiles.find((p) => p.id === profileId);
  if (!target) return state;
  return {
    ...state,
    activeProfileId: target.id,
    progressByProfile: state.progressByProfile[target.id]
      ? state.progressByProfile
      : { ...state.progressByProfile, [target.id]: {} },
    studyLogsByProfile: state.studyLogsByProfile[target.id]
      ? state.studyLogsByProfile
      : { ...state.studyLogsByProfile, [target.id]: {} },
    settings: { ...state.settings, activeWordbookId: target.activeWordbookId },
  };
}

export function updateProfileInState(
  state: AppDatabaseState,
  profileId: number,
  name: string,
  note: string,
): AppDatabaseState {
  const cleanName = name.trim();
  return {
    ...state,
    profiles: state.profiles.map((p) =>
      p.id === profileId
        ? { ...p, name: cleanName || p.name, note: note.trim() }
        : p,
    ),
  };
}

export function resetProfileProgressInState(state: AppDatabaseState, profileId: number): AppDatabaseState {
  return {
    ...state,
    progressByProfile: { ...state.progressByProfile, [profileId]: {} },
    studyLogsByProfile: { ...state.studyLogsByProfile, [profileId]: {} },
  };
}

export function deleteProfileInState(
  state: AppDatabaseState,
  profileId: number,
): { nextState: AppDatabaseState; deleted: boolean } {
  if (state.profiles.length <= 1) {
    return { nextState: state, deleted: false };
  }
  const remaining = state.profiles.filter((p) => p.id !== profileId);
  if (remaining.length === state.profiles.length) {
    return { nextState: state, deleted: false };
  }
  const nextProgressByProfile = { ...state.progressByProfile };
  delete nextProgressByProfile[profileId];
  const nextLogsByProfile = { ...state.studyLogsByProfile };
  delete nextLogsByProfile[profileId];

  const needSwitch = state.activeProfileId === profileId;
  const fallback = remaining[0];
  return {
    deleted: true,
    nextState: {
      ...state,
      profiles: remaining,
      activeProfileId: needSwitch ? fallback.id : state.activeProfileId,
      progressByProfile: nextProgressByProfile,
      studyLogsByProfile: nextLogsByProfile,
      settings: needSwitch ? { ...state.settings, activeWordbookId: fallback.activeWordbookId } : state.settings,
    },
  };
}

export function setActiveProfileWordbookInState(state: AppDatabaseState, wordbookId: number): AppDatabaseState {
  const pid = getActiveProfile(state).id;
  return {
    ...state,
    profiles: state.profiles.map((p) =>
      p.id === pid ? { ...p, activeWordbookId: wordbookId } : p,
    ),
    settings: { ...state.settings, activeWordbookId: wordbookId },
  };
}

export function upsertActiveProgressInState(
  state: AppDatabaseState,
  wordId: number,
  progress: WordProgressRecord,
): AppDatabaseState {
  const pid = getActiveProfile(state).id;
  const prevMap = state.progressByProfile[pid] ?? {};
  return {
    ...state,
    progressByProfile: {
      ...state.progressByProfile,
      [pid]: { ...prevMap, [wordId]: progress },
    },
  };
}

export function deleteWordbookFromState(state: AppDatabaseState, wordbookId: number): AppDatabaseState {
  const removedWordIds = new Set(state.words.filter((w) => w.wordbookId === wordbookId).map((w) => w.id));
  const nextProgressByProfile: Record<number, Record<number, WordProgressRecord>> = {};
  for (const [pidStr, pMap] of Object.entries(state.progressByProfile)) {
    const cleaned: Record<number, WordProgressRecord> = {};
    for (const [widStr, rec] of Object.entries(pMap)) {
      if (!removedWordIds.has(Number(widStr))) {
        cleaned[Number(widStr)] = rec;
      }
    }
    nextProgressByProfile[Number(pidStr)] = cleaned;
  }
  return {
    ...state,
    wordbooks: state.wordbooks.filter((b) => b.id !== wordbookId),
    words: state.words.filter((w) => w.wordbookId !== wordbookId),
    profiles: state.profiles.map((p) =>
      p.activeWordbookId === wordbookId ? { ...p, activeWordbookId: -1 } : p,
    ),
    progressByProfile: nextProgressByProfile,
    settings: state.settings.activeWordbookId === wordbookId ? { ...state.settings, activeWordbookId: -1 } : state.settings,
  };
}

export function deleteWordFromState(state: AppDatabaseState, wordId: number): AppDatabaseState {
  const nextProgressByProfile: Record<number, Record<number, WordProgressRecord>> = {};
  for (const [pidStr, pMap] of Object.entries(state.progressByProfile)) {
    const nextMap = { ...pMap };
    delete nextMap[wordId];
    nextProgressByProfile[Number(pidStr)] = nextMap;
  }
  return {
    ...state,
    words: state.words.filter((w) => w.id !== wordId),
    progressByProfile: nextProgressByProfile,
  };
}

// ----- Scoped Queries -----

export function computeWordbookSummaries(
  state: AppDatabaseState,
  nowMillis = Date.now(),
): WordbookSummary[] {
  const progressMap = getActiveProgressMap(state);
  const byBook = new Map<number, WordRecord[]>();
  for (const w of state.words) {
    const arr = byBook.get(w.wordbookId);
    if (arr) arr.push(w);
    else byBook.set(w.wordbookId, [w]);
  }
  const sorted = [...state.wordbooks].sort((a, b) => {
    if (a.isBuiltIn !== b.isBuiltIn) return a.isBuiltIn ? -1 : 1;
    return a.createdAt - b.createdAt;
  });
  return sorted.map((wb) => {
    const list = byBook.get(wb.id) ?? [];
    let mastered = 0;
    let learning = 0;
    let due = 0;
    let mistakes = 0;
    for (const w of list) {
      const p = progressMap[w.id];
      const status = p?.status ?? 'NEW';
      if (status === 'MASTERED') mastered++;
      else if (status === 'LEARNING' || status === 'REVIEW') learning++;
      if (status !== 'NEW' && (p?.nextReviewAt ?? 0) <= nowMillis) due++;
      if (p?.isInMistakeBook) mistakes++;
    }
    const total = list.length;
    return {
      ...wb,
      totalWords: total,
      masteredWords: mastered,
      learningWords: learning,
      dueWords: due,
      mistakeWords: mistakes,
      newWords: Math.max(0, total - mastered - learning),
      masteryFraction: total <= 0 ? 0 : mastered / total,
    };
  });
}

export function getWordsWithProgress(
  state: AppDatabaseState,
  wordbookId?: number | null,
): WordWithProgress[] {
  const progressMap = getActiveProgressMap(state);
  const bookMap = new Map(state.wordbooks.map((b) => [b.id, b.name]));
  return state.words
    .filter((w) => wordbookId == null || w.wordbookId === wordbookId)
    .map((w) => ({
      word: w,
      progress: progressMap[w.id] ?? defaultProgress(w.id),
      wordbookName: bookMap.get(w.wordbookId) ?? '',
    }));
}

export function getMistakeWords(
  state: AppDatabaseState,
  wordbookId?: number | null,
  minMistakes = 1,
): WordWithProgress[] {
  return getWordsWithProgress(state, wordbookId)
    .filter((item) => item.progress.isInMistakeBook && item.progress.mistakeCount >= minMistakes)
    .sort((a, b) => {
      if (b.progress.mistakeCount !== a.progress.mistakeCount) {
        return b.progress.mistakeCount - a.progress.mistakeCount;
      }
      return (b.progress.lastMistakeAt ?? 0) - (a.progress.lastMistakeAt ?? 0);
    });
}

export function getSessionWords(
  state: AppDatabaseState,
  sessionType: SessionType,
  wordbookId: number | null,
  onlyHighFrequencyMistakes = false,
  nowMillis = Date.now(),
): WordWithProgress[] {
  const logs = getActiveStudyLogs(state);
  const today = logs[todayDateKey()];
  const learnedToday = today?.newWordsCount ?? 0;
  const remainingNew = Math.max(0, state.settings.dailyNewTarget - learnedToday);

  if (sessionType === 'NEW_LEARN') {
    if (wordbookId == null) return [];
    const limit = remainingNew > 0 ? remainingNew : state.settings.dailyNewTarget;
    return getWordsWithProgress(state, wordbookId)
      .filter((item) => item.progress.status === 'NEW')
      .slice(0, limit);
  }

  if (sessionType === 'MIXED_REVIEW') {
    if (wordbookId == null) return [];
    const all = getWordsWithProgress(state, wordbookId);
    const due = all
      .filter((item) => item.progress.status !== 'NEW' && item.progress.nextReviewAt <= nowMillis)
      .sort((a, b) => {
        if (a.progress.isInMistakeBook !== b.progress.isInMistakeBook) {
          return a.progress.isInMistakeBook ? -1 : 1;
        }
        return a.progress.nextReviewAt - b.progress.nextReviewAt;
      })
      .slice(0, state.settings.dailyReviewLimit);
    if (due.length > 0) return shuffleArray(due);
    const fallback = all
      .filter((item) => item.progress.status !== 'NEW')
      .sort((a, b) => (a.progress.lastReviewedAt ?? 0) - (b.progress.lastReviewedAt ?? 0))
      .slice(0, state.settings.dailyNewTarget);
    return shuffleArray(fallback);
  }

  if (sessionType === 'MISTAKE_DRILL') {
    return shuffleArray(getMistakeWords(state, wordbookId, onlyHighFrequencyMistakes ? 3 : 1));
  }

  if (wordbookId == null) return [];
  return shuffleArray(getWordsWithProgress(state, wordbookId));
}

export function getDistractorMeanings(
  state: AppDatabaseState,
  excludeWordId: number,
  excludeMeaning: string,
  count = 3,
): string[] {
  const pool = Array.from(
    new Set(
      state.words
        .filter((w) => w.id !== excludeWordId && w.meaning.trim() && w.meaning.trim() !== excludeMeaning.trim())
        .map((w) => w.meaning.trim()),
    ),
  );
  return shuffleArray(pool).slice(0, count);
}

export function incrementTodayLogForActiveProfile(
  state: AppDatabaseState,
  kind: 'new' | 'review' | 'mistake',
): Record<number, Record<string, StudyLogRecord>> {
  const pid = getActiveProfile(state).id;
  const logs = state.studyLogsByProfile[pid] ?? {};
  const key = todayDateKey();
  const existing = logs[key] ?? {
    dateKey: key,
    newWordsCount: 0,
    reviewedWordsCount: 0,
    mistakeReviewedCount: 0,
  };
  const updated: StudyLogRecord = {
    ...existing,
    newWordsCount: existing.newWordsCount + (kind === 'new' ? 1 : 0),
    reviewedWordsCount: existing.reviewedWordsCount + (kind === 'review' ? 1 : 0),
    mistakeReviewedCount: existing.mistakeReviewedCount + (kind === 'mistake' ? 1 : 0),
  };
  return {
    ...state.studyLogsByProfile,
    [pid]: { ...logs, [key]: updated },
  };
}

export function commitImportIntoState(
  state: AppDatabaseState,
  candidates: ImportedWordCandidate[],
  newBookName: string,
  category: WordbookCategory,
  mergeBookId: number | null,
  strategy: DuplicateStrategy,
): { nextState: AppDatabaseState; targetBookId: number; added: number; updated: number; skipped: number } {
  const cleaned = candidates
    .map((c) => ({
      word: c.word.trim(),
      phonetic: c.phonetic.trim(),
      partOfSpeech: c.partOfSpeech.trim(),
      meaning: c.meaning.trim(),
      exampleEn: c.exampleEn.trim(),
      exampleZh: c.exampleZh.trim(),
    }))
    .filter((c) => c.word.length > 0);

  let nextWordbookId = state.nextWordbookId;
  let nextWordId = state.nextWordId;
  const wordbooks = [...state.wordbooks];
  const words = [...state.words];

  let targetBookId = mergeBookId;
  if (targetBookId === null) {
    targetBookId = nextWordbookId++;
    wordbooks.push({
      id: targetBookId,
      builtinKey: null,
      name: newBookName.trim() || '自定义词库',
      category,
      description: `用户导入词库（共 ${cleaned.length} 词）`,
      isBuiltIn: false,
      createdAt: Date.now(),
    });
  }

  const existingByKey = new Map<string, number>();
  words.forEach((w, idx) => {
    if (w.wordbookId === targetBookId) existingByKey.set(w.word.toLowerCase(), idx);
  });

  let added = 0;
  let updated = 0;
  let skipped = 0;
  const seen = new Set<string>();

  for (const item of cleaned) {
    const key = item.word.toLowerCase();
    if (seen.has(key)) {
      skipped++;
      continue;
    }
    seen.add(key);

    const existingIdx = existingByKey.get(key);
    if (existingIdx !== undefined) {
      if (strategy === 'OVERWRITE') {
        const old = words[existingIdx];
        words[existingIdx] = {
          ...old,
          phonetic: item.phonetic || old.phonetic,
          partOfSpeech: item.partOfSpeech || old.partOfSpeech,
          meaning: item.meaning || old.meaning,
          exampleEn: item.exampleEn || old.exampleEn,
          exampleZh: item.exampleZh || old.exampleZh,
        };
        updated++;
      } else {
        skipped++;
      }
    } else {
      const id = nextWordId++;
      words.push({
        id,
        wordbookId: targetBookId,
        word: item.word,
        phonetic: item.phonetic,
        partOfSpeech: item.partOfSpeech,
        meaning: item.meaning,
        exampleEn: item.exampleEn,
        exampleZh: item.exampleZh,
        note: '',
        createdAt: Date.now(),
      });
      added++;
    }
  }

  return {
    nextState: { ...state, nextWordbookId, nextWordId, wordbooks, words },
    targetBookId,
    added,
    updated,
    skipped,
  };
}

export interface PhotoScanCommitItem {
  candidate: ImportedWordCandidate;
  matchedWordId?: number | null;
}

export function commitPhotoScanIntoState(
  state: AppDatabaseState,
  items: PhotoScanCommitItem[],
  newBookName: string,
  category: WordbookCategory,
  mergeBookId: number | null,
  smartMatchExistingCards: boolean,
  addToMistakeBook: boolean,
): {
  nextState: AppDatabaseState;
  targetBookId: number | null;
  matchedExisting: number;
  added: number;
  updated: number;
  skipped: number;
} {
  const cleaned = items
    .map((entry) => ({
      matchedWordId: entry.matchedWordId ?? null,
      candidate: {
        word: entry.candidate.word.trim(),
        phonetic: entry.candidate.phonetic.trim(),
        partOfSpeech: entry.candidate.partOfSpeech.trim(),
        meaning: entry.candidate.meaning.trim(),
        exampleEn: entry.candidate.exampleEn.trim(),
        exampleZh: entry.candidate.exampleZh.trim(),
      },
    }))
    .filter((entry) => entry.candidate.word.length > 0);

  let nextWordbookId = state.nextWordbookId;
  let nextWordId = state.nextWordId;
  const wordbooks = [...state.wordbooks];
  const words = [...state.words];
  const now = Date.now();

  const allIdxById = new Map<number, number>();
  const allIdxByLower = new Map<string, number>();
  if (smartMatchExistingCards) {
    words.forEach((w, idx) => {
      allIdxById.set(w.id, idx);
      const lk = w.word.trim().toLowerCase();
      if (lk && !allIdxByLower.has(lk)) allIdxByLower.set(lk, idx);
    });
  }

  let targetBookId: number | null = mergeBookId;
  const existingInTarget = new Map<string, number>();
  if (targetBookId !== null) {
    words.forEach((w, idx) => {
      if (w.wordbookId === targetBookId) existingInTarget.set(w.word.toLowerCase(), idx);
    });
  }

  const seen = new Set<string>();
  const affectedWordIds: number[] = [];
  let matchedExisting = 0;
  let added = 0;
  let updated = 0;
  let skipped = 0;

  for (const entry of cleaned) {
    const item = entry.candidate;
    const key = item.word.toLowerCase();
    if (seen.has(key)) {
      skipped++;
      continue;
    }
    seen.add(key);

    if (smartMatchExistingCards) {
      const matchIdx =
        (entry.matchedWordId !== null ? allIdxById.get(entry.matchedWordId) : undefined) ??
        allIdxByLower.get(key);
      if (matchIdx !== undefined) {
        const old = words[matchIdx];
        const hasNew =
          (item.meaning && !old.meaning) ||
          (item.phonetic && !old.phonetic) ||
          (item.partOfSpeech && !old.partOfSpeech) ||
          (item.exampleEn && !old.exampleEn);
        if (hasNew) {
          words[matchIdx] = {
            ...old,
            phonetic: old.phonetic || item.phonetic,
            partOfSpeech: old.partOfSpeech || item.partOfSpeech,
            meaning: old.meaning || item.meaning,
            exampleEn: old.exampleEn || item.exampleEn,
            exampleZh: old.exampleZh || item.exampleZh,
          };
          updated++;
        }
        affectedWordIds.push(old.id);
        matchedExisting++;
        continue;
      }
    }

    if (targetBookId === null) {
      targetBookId = nextWordbookId++;
      wordbooks.push({
        id: targetBookId,
        builtinKey: null,
        name: newBookName.trim() || '拍照提词',
        category,
        description: '拍照识图提取',
        isBuiltIn: false,
        createdAt: now,
      });
    }

    const existingIdx = existingInTarget.get(key);
    if (existingIdx !== undefined) {
      const old = words[existingIdx];
      const hasNew =
        (item.meaning && !old.meaning) ||
        (item.phonetic && !old.phonetic) ||
        (item.partOfSpeech && !old.partOfSpeech) ||
        (item.exampleEn && !old.exampleEn);
      if (hasNew) {
        words[existingIdx] = {
          ...old,
          phonetic: old.phonetic || item.phonetic,
          partOfSpeech: old.partOfSpeech || item.partOfSpeech,
          meaning: old.meaning || item.meaning,
          exampleEn: old.exampleEn || item.exampleEn,
          exampleZh: old.exampleZh || item.exampleZh,
        };
        updated++;
      } else {
        skipped++;
      }
      affectedWordIds.push(old.id);
    } else {
      const id = nextWordId++;
      const newIdx = words.length;
      words.push({
        id,
        wordbookId: targetBookId,
        word: item.word,
        phonetic: item.phonetic,
        partOfSpeech: item.partOfSpeech,
        meaning: item.meaning,
        exampleEn: item.exampleEn,
        exampleZh: item.exampleZh,
        note: '',
        createdAt: now,
      });
      existingInTarget.set(key, newIdx);
      affectedWordIds.push(id);
      added++;
    }
  }

  let nextProgressByProfile = state.progressByProfile;
  const uniqueIds = Array.from(new Set(affectedWordIds));
  if (addToMistakeBook && uniqueIds.length > 0) {
    const pid = getActiveProfile(state).id;
    const prevMap = { ...(state.progressByProfile[pid] ?? {}) };
    for (const wid of uniqueIds) {
      const cur = prevMap[wid] ?? defaultProgress(wid);
      prevMap[wid] = {
        ...cur,
        status: cur.status === 'NEW' ? 'LEARNING' : cur.status,
        nextReviewAt: 0,
        lastReviewedAt: now,
        mistakeCount: Math.max(1, cur.mistakeCount + 1),
        consecutiveCorrectInMistake: 0,
        isInMistakeBook: true,
        lastMistakeAt: now,
      };
    }
    nextProgressByProfile = { ...state.progressByProfile, [pid]: prevMap };
  }

  return {
    nextState: {
      ...state,
      nextWordbookId,
      nextWordId,
      wordbooks,
      words,
      progressByProfile: nextProgressByProfile,
    },
    targetBookId,
    matchedExisting,
    added,
    updated,
    skipped,
  };
}
