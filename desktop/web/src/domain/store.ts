import {
  AppDatabaseState,
  DuplicateStrategy,
  SessionType,
  StudyLogRecord,
  WordRecord,
  WordWithProgress,
  WordbookCategory,
  WordbookSummary,
  defaultProgress,
  todayDateKey,
} from './types';
import { ImportedWordCandidate } from './importer';
import { shuffleArray } from './funStudyHelpers';

export function computeWordbookSummaries(
  state: AppDatabaseState,
  nowMillis = Date.now(),
): WordbookSummary[] {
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
      const p = state.progress[w.id];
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
  const bookMap = new Map(state.wordbooks.map((b) => [b.id, b.name]));
  return state.words
    .filter((w) => wordbookId == null || w.wordbookId === wordbookId)
    .map((w) => ({
      word: w,
      progress: state.progress[w.id] ?? defaultProgress(w.id),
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
  const today = state.studyLogs[todayDateKey()];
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

export function incrementTodayLog(
  state: AppDatabaseState,
  kind: 'new' | 'review' | 'mistake',
): Record<string, StudyLogRecord> {
  const key = todayDateKey();
  const existing = state.studyLogs[key] ?? {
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
  return { ...state.studyLogs, [key]: updated };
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
  const progress = { ...state.progress };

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
      progress[id] = defaultProgress(id);
      added++;
    }
  }

  return {
    nextState: { ...state, nextWordbookId, nextWordId, wordbooks, words, progress },
    targetBookId,
    added,
    updated,
    skipped,
  };
}
