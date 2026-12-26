import { RecallRating, WordProgressRecord } from './types';

export const DAY_MILLIS = 24 * 60 * 60 * 1000;

export interface ReviewOutcome {
  updatedProgress: WordProgressRecord;
  requeueInSession: boolean;
  requeueDelay: number;
  wasNewWord: boolean;
  graduatedFromMistakeBook: boolean;
}

export function evaluateNewLearn(
  current: WordProgressRecord,
  markAsDifficult = false,
  nowMillis = Date.now(),
): ReviewOutcome {
  const wasNew = current.status === 'NEW';
  const updated: WordProgressRecord = {
    ...current,
    status: 'LEARNING',
    intervalDays: 0,
    repetitions: 0,
    nextReviewAt: 0,
    lastReviewedAt: nowMillis,
    mistakeCount: markAsDifficult ? current.mistakeCount + 1 : current.mistakeCount,
    consecutiveCorrectInMistake: markAsDifficult ? 0 : current.consecutiveCorrectInMistake,
    isInMistakeBook: markAsDifficult ? true : current.isInMistakeBook,
    lastMistakeAt: markAsDifficult ? nowMillis : current.lastMistakeAt,
  };
  return {
    updatedProgress: updated,
    requeueInSession: false,
    requeueDelay: 0,
    wasNewWord: wasNew,
    graduatedFromMistakeBook: false,
  };
}

export function evaluateReview(
  current: WordProgressRecord,
  rating: RecallRating,
  isMistakeDrill = false,
  graduationStreak = 3,
  nowMillis = Date.now(),
): ReviewOutcome {
  const safeGraduation = Math.min(10, Math.max(1, graduationStreak));
  const wasNew = current.status === 'NEW';

  if (rating === 'FORGOT') {
    return {
      updatedProgress: {
        ...current,
        status: 'LEARNING',
        easeFactor: Math.max(1.3, current.easeFactor - 0.2),
        intervalDays: 0,
        repetitions: 0,
        nextReviewAt: 0,
        lastReviewedAt: nowMillis,
        mistakeCount: current.mistakeCount + 1,
        consecutiveCorrectInMistake: 0,
        isInMistakeBook: true,
        lastMistakeAt: nowMillis,
      },
      requeueInSession: true,
      requeueDelay: 2,
      wasNewWord: wasNew,
      graduatedFromMistakeBook: false,
    };
  }

  if (rating === 'FUZZY') {
    return {
      updatedProgress: {
        ...current,
        status: 'LEARNING',
        easeFactor: Math.max(1.3, current.easeFactor - 0.15),
        intervalDays: 1,
        repetitions: Math.max(1, current.repetitions),
        nextReviewAt: nowMillis + DAY_MILLIS,
        lastReviewedAt: nowMillis,
        mistakeCount: current.mistakeCount + 1,
        consecutiveCorrectInMistake: 0,
        isInMistakeBook: true,
        lastMistakeAt: nowMillis,
      },
      requeueInSession: true,
      requeueDelay: 4,
      wasNewWord: wasNew,
      graduatedFromMistakeBook: false,
    };
  }

  let nextInterval: number;
  if (current.repetitions === 0) nextInterval = 1;
  else if (current.repetitions === 1) nextInterval = 3;
  else if (current.repetitions === 2) nextInterval = 7;
  else nextInterval = Math.min(180, Math.max(1, Math.round(current.intervalDays * current.easeFactor)));

  const nextReps = current.repetitions + 1;
  const nextEase = Math.min(2.8, current.easeFactor + 0.05);
  const nextStatus = nextInterval >= 14 && nextReps >= 4 ? 'MASTERED' : 'REVIEW';

  let stillInMistakeBook = current.isInMistakeBook;
  let nextStreak = current.consecutiveCorrectInMistake;
  let graduated = false;

  if (current.isInMistakeBook) {
    nextStreak += 1;
    if (nextStreak >= safeGraduation) {
      stillInMistakeBook = false;
      nextStreak = 0;
      graduated = true;
    }
  } else if (isMistakeDrill) {
    nextStreak = 0;
  }

  return {
    updatedProgress: {
      ...current,
      status: nextStatus,
      easeFactor: nextEase,
      intervalDays: nextInterval,
      repetitions: nextReps,
      nextReviewAt: nowMillis + nextInterval * DAY_MILLIS,
      lastReviewedAt: nowMillis,
      consecutiveCorrectInMistake: nextStreak,
      isInMistakeBook: stillInMistakeBook,
    },
    requeueInSession: false,
    requeueDelay: 0,
    wasNewWord: wasNew,
    graduatedFromMistakeBook: graduated,
  };
}
