import assert from 'node:assert/strict';
import test from 'node:test';
import { evaluateNewLearn, evaluateReview } from './dist-test/spacedRepetition.mjs';
import { buildMatchRound, createScrambledTiles, extractTargetLetters, pickMixedExerciseMode } from './dist-test/funStudyHelpers.mjs';
import { parseImportText } from './dist-test/importer.mjs';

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
