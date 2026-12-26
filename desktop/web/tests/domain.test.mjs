import assert from 'node:assert/strict';
import test from 'node:test';
import { evaluateNewLearn, evaluateReview } from './dist-test/spacedRepetition.mjs';
import { buildMatchRound, createScrambledTiles, extractTargetLetters, pickMixedExerciseMode } from './dist-test/funStudyHelpers.mjs';
import { parseImportText } from './dist-test/importer.mjs';
import {
  commitPhotoScanIntoState,
  computeProfileSummaries,
  computeWordbookSummaries,
  createProfileInState,
  deleteProfileInState,
  getMistakeWords,
  getSessionWords,
  incrementTodayLogForActiveProfile,
  normalizeAppState,
  resetProfileProgressInState,
  switchProfileInState,
  upsertActiveProgressInState,
} from './dist-test/store.mjs';
import {
  applyOnlineDictionaryEntries,
  enrichCandidatesWithLocalDictionary,
  isCandidateEnglishWord,
  normalizeSourceCategory,
  parseAiVisionJson,
} from './dist-test/photoScan.mjs';

test('evaluateNewLearn marks word immediately due for mixed consolidation', () => {
  const base = {
    wordId: 1,
    status: 'NEW',
    easeFactor: 2.5,
    intervalDays: 0,
    repetitions: 0,
    nextReviewAt: 0,
    lastReviewedAt: null,
    mistakeCount: 0,
    consecutiveCorrectInMistake: 0,
    isInMistakeBook: false,
    lastMistakeAt: null,
  };
  const normal = evaluateNewLearn(base, false, 1000);
  assert.equal(normal.wasNewWord, true);
  assert.equal(normal.updatedProgress.status, 'LEARNING');
  assert.equal(normal.updatedProgress.nextReviewAt, 0);
  assert.equal(normal.updatedProgress.isInMistakeBook, false);

  const hard = evaluateNewLearn(base, true, 1000);
  assert.equal(hard.updatedProgress.isInMistakeBook, true);
  assert.equal(hard.updatedProgress.mistakeCount, 1);
});

test('evaluateReview handles FORGOT requeue and mistake graduation', () => {
  let p = {
    wordId: 2,
    status: 'LEARNING',
    easeFactor: 2.5,
    intervalDays: 0,
    repetitions: 0,
    nextReviewAt: 0,
    lastReviewedAt: null,
    mistakeCount: 0,
    consecutiveCorrectInMistake: 0,
    isInMistakeBook: false,
    lastMistakeAt: null,
  };
  const miss = evaluateReview(p, 'FORGOT', false, 3, 2000);
  assert.equal(miss.requeueInSession, true);
  assert.equal(miss.updatedProgress.isInMistakeBook, true);
  assert.equal(miss.updatedProgress.nextReviewAt, 0);
  p = miss.updatedProgress;

  for (let i = 0; i < 2; i++) {
    const ok = evaluateReview(p, 'KNOWN', true, 3, 3000 + i);
    assert.equal(ok.updatedProgress.isInMistakeBook, true);
    p = ok.updatedProgress;
  }
  const grad = evaluateReview(p, 'KNOWN', true, 3, 4000);
  assert.equal(grad.graduatedFromMistakeBook, true);
  assert.equal(grad.updatedProgress.isInMistakeBook, false);
});

test('funStudyHelpers match, scramble and mixed rotation work cleanly', () => {
  const items = [
    { wordId: 1, word: 'abandon', phonetic: '', partOfSpeech: 'v.', meaning: '放弃' },
    { wordId: 2, word: 'serene', phonetic: '', partOfSpeech: 'adj.', meaning: '宁静的' },
    { wordId: 3, word: 'retain', phonetic: '', partOfSpeech: 'v.', meaning: '保留' },
  ];
  const round = buildMatchRound(items, () => 0.25);
  assert.notDeepEqual(round.leftItems.map((i) => i.wordId), round.rightItems.map((i) => i.wordId));

  const target = extractTargetLetters('Serene');
  const tiles = createScrambledTiles('Serene', () => 0.42);
  assert.deepEqual(target, ['s', 'e', 'r', 'e', 'n', 'e']);
  assert.deepEqual(tiles.map((t) => t.char).sort(), [...target].sort());
  assert.equal(new Set(tiles.map((t) => t.id)).size, tiles.length);

  const m1 = pickMixedExerciseMode(7, 0, 0, null);
  const m2 = pickMixedExerciseMode(7, 0, 1, m1);
  assert.notEqual(m1, 'MIXED');
  assert.notEqual(m2, 'MIXED');
  assert.notEqual(m1, m2);
});

test('importer handles CSV, TXT heuristics and Kajweb NDJSON', () => {
  const csv = '单词,音标,释义\nabandon,/əˈbændən/,"放弃, 抛弃"\n';
  const r1 = parseImportText(csv, 'test.csv');
  assert.equal(r1.format, 'CSV');
  assert.equal(r1.candidates.length, 1);
  assert.equal(r1.candidates[0].meaning, '放弃, 抛弃');

  const txt = '1. serene /səˈriːn/ adj. 宁静的\n2. retain - 保留';
  const r2 = parseImportText(txt);
  assert.equal(r2.format, 'TXT');
  assert.equal(r2.candidates.length, 2);

  const ndjson = '{"headWord":"abolish","content":{"word":{"content":{"usphone":"əˈbɑːlɪʃ","trans":[{"pos":"v","tranCn":"废除"}]}}}}';
  const r3 = parseImportText(ndjson, 'cet4.txt');
  assert.equal(r3.format, 'NDJSON');
  assert.equal(r3.candidates[0].word, 'abolish');
  assert.equal(r3.candidates[0].meaning, '废除');
});

test('multi-profile v1->v2 migration preserves legacy data under default profile', () => {
  const legacyV1 = {
    version: 1,
    nextWordbookId: 2,
    nextWordId: 2,
    wordbooks: [{ id: 1, builtinKey: 'cet4', name: '四级', category: 'CET4', description: '', isBuiltIn: true, createdAt: 100 }],
    words: [{ id: 1, wordbookId: 1, word: 'retain', phonetic: '', partOfSpeech: 'v.', meaning: '保留', exampleEn: '', exampleZh: '', note: '', createdAt: 100 }],
    progress: {
      1: {
        wordId: 1,
        status: 'LEARNING',
        easeFactor: 2.3,
        intervalDays: 0,
        repetitions: 0,
        nextReviewAt: 0,
        lastReviewedAt: 200,
        mistakeCount: 2,
        consecutiveCorrectInMistake: 0,
        isInMistakeBook: true,
        lastMistakeAt: 200,
      },
    },
    studyLogs: { '2026-12-26': { dateKey: '2026-12-26', newWordsCount: 3, reviewedWordsCount: 1, mistakeReviewedCount: 0 } },
    settings: { activeWordbookId: 1, dailyNewTarget: 20, dailyReviewLimit: 60, mistakeGraduationStreak: 3, defaultStudyMode: 'MIXED', autoPronounce: true, preferOnlineAudio: true, ttsAccent: 'US', themeMode: 'SYSTEM', showPhoneticOnFront: true },
  };

  const migrated = normalizeAppState(legacyV1);
  assert.equal(migrated.version, 2);
  assert.equal(migrated.profiles.length, 1);
  assert.equal(migrated.profiles[0].id, 1);
  assert.equal(migrated.profiles[0].activeWordbookId, 1);
  assert.equal(migrated.progressByProfile[1][1].mistakeCount, 2);
  assert.equal(migrated.studyLogsByProfile[1]['2026-12-26'].newWordsCount, 3);
  assert.equal(getMistakeWords(migrated).length, 1);
});

test('multi-profile isolates progress, mistakes, logs, reset and delete safeguard', () => {
  const base = normalizeAppState({
    version: 2,
    nextWordbookId: 2,
    nextWordId: 3,
    wordbooks: [{ id: 1, name: '共享词库', category: 'CET4', description: '', isBuiltIn: true, createdAt: 100 }],
    words: [
      { id: 1, wordbookId: 1, word: 'abandon', phonetic: '', partOfSpeech: 'v.', meaning: '放弃', exampleEn: '', exampleZh: '', note: '', createdAt: 100 },
      { id: 2, wordbookId: 1, word: 'serene', phonetic: '', partOfSpeech: 'adj.', meaning: '宁静的', exampleEn: '', exampleZh: '', note: '', createdAt: 101 },
    ],
  });

  // Create student A and record a mistake + log
  const resA = createProfileInState(base, '同学 A', '高二 1 班', true);
  let state = resA.nextState;
  const studentAId = resA.created.id;
  state = upsertActiveProgressInState(state, 1, {
    wordId: 1, status: 'LEARNING', easeFactor: 2.3, intervalDays: 0, repetitions: 0,
    nextReviewAt: 0, lastReviewedAt: 1000, mistakeCount: 1, consecutiveCorrectInMistake: 0,
    isInMistakeBook: true, lastMistakeAt: 1000,
  });
  state = { ...state, studyLogsByProfile: incrementTodayLogForActiveProfile(state, 'mistake') };

  // Create student B and mark word 2 mastered
  const resB = createProfileInState(state, '同学 B', '高二 2 班', true);
  state = resB.nextState;
  const studentBId = resB.created.id;
  state = upsertActiveProgressInState(state, 2, {
    wordId: 2, status: 'MASTERED', easeFactor: 2.6, intervalDays: 14, repetitions: 4,
    nextReviewAt: Date.now() + 86400000, lastReviewedAt: 2000, mistakeCount: 0, consecutiveCorrectInMistake: 0,
    isInMistakeBook: false, lastMistakeAt: null,
  });

  // Verify student B sees 0 mistakes and 1 mastered
  assert.equal(getMistakeWords(state).length, 0);
  assert.equal(computeWordbookSummaries(state)[0].masteredWords, 1);
  assert.equal(getSessionWords(state, 'NEW_LEARN', 1).length, 1);

  // Switch back to student A and verify 1 mistake and 0 mastered
  state = switchProfileInState(state, studentAId);
  assert.equal(getMistakeWords(state).length, 1);
  assert.equal(getMistakeWords(state)[0].word.word, 'abandon');
  assert.equal(computeWordbookSummaries(state)[0].masteredWords, 0);

  // Reset student A does not affect student B
  state = resetProfileProgressInState(state, studentAId);
  assert.equal(getMistakeWords(state).length, 0);
  const summaries = computeProfileSummaries(state);
  const sumB = summaries.find((s) => s.id === studentBId);
  assert.equal(sumB.masteredWords, 1);

  // Deleting active profile falls back cleanly
  const delA = deleteProfileInState(state, studentAId);
  assert.equal(delA.deleted, true);
  state = delA.nextState;
  assert.notEqual(state.activeProfileId, studentAId);

  // Delete remaining until 1 left, then deletion must be blocked
  const delB = deleteProfileInState(state, studentBId);
  assert.equal(delB.deleted, true);
  state = delB.nextState;
  assert.equal(state.profiles.length, 1);
  const delLast = deleteProfileInState(state, state.profiles[0].id);
  assert.equal(delLast.deleted, false);
});

test('photoScan separates three categories, smart-matches existing cards and auto-fills meanings', () => {
  const raw = '```json\n{"words":[{"word":"invest","pos":"v.","meaning":"投资","sourceTag":"红笔手写"},{"word":"challenges","sourceTag":"红笔画圈"},{"word":"tension","sourceTag":"红笔下划线"}]}\n```';
  const parsed = parseAiVisionJson(raw);
  assert.equal(parsed.length, 3);
  assert.equal(parsed[0].sourceCategory, 'HANDWRITTEN');
  assert.equal(parsed[1].sourceCategory, 'CIRCLED');
  assert.equal(parsed[2].sourceCategory, 'UNDERLINED');
  assert.equal(normalizeSourceCategory('红笔手写'), 'HANDWRITTEN');
  assert.equal(normalizeSourceCategory('红笔画圈'), 'CIRCLED');
  assert.equal(normalizeSourceCategory('红笔下划线'), 'UNDERLINED');
  assert.equal(isCandidateEnglishWord('shortage'), true);
  assert.equal(isCandidateEnglishWord('the'), false);

  const dict = [{ id: 1, wordbookId: 1, word: 'challenge', phonetic: '/ˈtʃælɪndʒ/', partOfSpeech: 'n.', meaning: '挑战', exampleEn: '', exampleZh: '', note: '', createdAt: 100 }];
  const books = [{ id: 1, name: '核心词' }];
  const enriched = enrichCandidatesWithLocalDictionary(parsed, dict, books);
  assert.equal(enriched[1].matchedWordId, 1);
  assert.equal(enriched[1].matchedWordbookName, '核心词');
  assert.equal(enriched[1].meaning, '挑战');

  const onlineFilled = applyOnlineDictionaryEntries(enriched, {
    tension: { phonetic: '/ˈtenʃn/', partOfSpeech: 'n.', meaning: '紧张', exampleEn: 'High tension.', exampleZh: '高度紧张。' },
  });
  assert.equal(onlineFilled[2].meaning, '紧张');
  assert.equal(onlineFilled[2].autoFilled, true);

  const base = normalizeAppState({
    version: 2,
    nextWordbookId: 2,
    nextWordId: 2,
    wordbooks: [{ id: 1, name: '核心词', category: 'CET4', description: '', isBuiltIn: true, createdAt: 100 }],
    words: dict,
  });
  const resA = createProfileInState(base, '同学 A', '', true);
  const stuAId = resA.created.id;

  // Smart match existing card (challenge id=1) + insert new word (tension)
  const committed = commitPhotoScanIntoState(
    resA.nextState,
    [
      { candidate: { word: 'challenges', phonetic: '', partOfSpeech: 'n.', meaning: '挑战', exampleEn: '', exampleZh: '' }, matchedWordId: 1 },
      { candidate: { word: 'tension', phonetic: '/ˈtenʃn/', partOfSpeech: 'n.', meaning: '紧张', exampleEn: '', exampleZh: '' }, matchedWordId: null },
    ],
    '高三阅读 12-26',
    'SENIOR_HIGH',
    null,
    true,
    true,
  );
  assert.equal(committed.matchedExisting, 1);
  assert.equal(committed.added, 1);
  assert.equal(committed.nextState.words.length, 2); // No duplicate card for challenge
  assert.equal(getMistakeWords(committed.nextState).length, 2);

  // Switch to default profile -> must have 0 mistakes
  const onDefault = switchProfileInState(committed.nextState, 1);
  assert.equal(getMistakeWords(onDefault).length, 0);

  // Switch back to student A -> both mistakes are there
  const onA = switchProfileInState(committed.nextState, stuAId);
  assert.equal(getMistakeWords(onA).length, 2);
});
