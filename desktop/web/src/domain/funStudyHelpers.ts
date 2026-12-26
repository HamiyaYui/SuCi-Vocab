import { StudyMode } from './types';

export interface MatchPairItem {
  wordId: number;
  word: string;
  phonetic: string;
  partOfSpeech: string;
  meaning: string;
}

export interface MatchRound {
  leftItems: MatchPairItem[];
  rightItems: MatchPairItem[];
}

export interface LetterTile {
  id: number;
  char: string;
}

export function shuffleArray<T>(items: T[], rng: () => number = Math.random): T[] {
  const copy = [...items];
  for (let i = copy.length - 1; i > 0; i--) {
    const j = Math.floor(rng() * (i + 1));
    [copy[i], copy[j]] = [copy[j], copy[i]];
  }
  return copy;
}

export function buildMatchRound(items: MatchPairItem[], rng: () => number = Math.random): MatchRound {
  if (items.length <= 1) {
    return { leftItems: items, rightItems: items };
  }
  let shuffled = shuffleArray(items, rng);
  const sameOrder = shuffled.every((item, idx) => item.wordId === items[idx].wordId);
  if (sameOrder) {
    shuffled = [...shuffled.slice(1), shuffled[0]];
  }
  return { leftItems: items, rightItems: shuffled };
}

export function extractTargetLetters(word: string): string[] {
  return [...word.trim()]
    .filter((ch) => !/\s/.test(ch) && ch !== '-' && ch !== "'")
    .map((ch) => ch.toLowerCase());
}

export function createScrambledTiles(word: string, rng: () => number = Math.random): LetterTile[] {
  const letters = extractTargetLetters(word);
  if (letters.length === 0) return [];
  const original: LetterTile[] = letters.map((char, id) => ({ id, char }));
  if (letters.length <= 2 || new Set(letters).size <= 1) {
    return shuffleArray(original, rng);
  }
  let shuffled = shuffleArray(original, rng);
  if (shuffled.every((t, i) => t.char === letters[i])) {
    shuffled = shuffleArray(original, rng);
    if (shuffled.every((t, i) => t.char === letters[i])) {
      shuffled = [...shuffled.slice(1), shuffled[0]];
    }
  }
  return shuffled;
}

export function pickMixedExerciseMode(
  wordId: number,
  repetitions: number,
  attemptIndex: number,
  previousMode?: StudyMode | null,
): StudyMode {
  const pool: StudyMode[] =
    repetitions <= 0
      ? ['QUIZ', 'SCRAMBLE', 'FLASHCARD', 'SPELLING']
      : ['QUIZ', 'SPELLING', 'SCRAMBLE', 'FLASHCARD'];
  const raw = Math.floor(wordId + attemptIndex);
  const start = ((raw % pool.length) + pool.length) % pool.length;
  const picked = pool[start];
  return picked === previousMode ? pool[(start + 1) % pool.length] : picked;
}

export function formatConciseMeaning(pos: string, meaning: string): string {
  const cleanMeaning = meaning.trim() || '暂无释义';
  const cleanPos = pos.trim();
  return cleanPos ? `${cleanPos} ${cleanMeaning}` : cleanMeaning;
}
