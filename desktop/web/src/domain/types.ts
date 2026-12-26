export type WordbookCategory = 'JUNIOR_HIGH' | 'SENIOR_HIGH' | 'CET4' | 'CET6' | 'CUSTOM';
export type MasteryStatus = 'NEW' | 'LEARNING' | 'REVIEW' | 'MASTERED';
export type StudyMode = 'MIXED' | 'FLASHCARD' | 'QUIZ' | 'SCRAMBLE' | 'SPELLING';
export type SessionType = 'NEW_LEARN' | 'MIXED_REVIEW' | 'MISTAKE_DRILL' | 'WORDBOOK_PRACTICE';
export type RecallRating = 'FORGOT' | 'FUZZY' | 'KNOWN';
export type ThemeMode = 'SYSTEM' | 'LIGHT' | 'DARK';
export type TtsAccent = 'US' | 'UK';
export type DuplicateStrategy = 'SKIP' | 'OVERWRITE';

export const CATEGORY_LABELS: Record<WordbookCategory, string> = {
  JUNIOR_HIGH: '初中',
  SENIOR_HIGH: '高中',
  CET4: '四级',
  CET6: '六级',
  CUSTOM: '自定义',
};

export const MASTERY_LABELS: Record<MasteryStatus, string> = {
  NEW: '未学',
  LEARNING: '学习中',
  REVIEW: '复习中',
  MASTERED: '已掌握',
};

export const STUDY_MODE_LABELS: Record<StudyMode, string> = {
  MIXED: '智能混合',
  FLASHCARD: '卡片自测',
  QUIZ: '选义',
  SCRAMBLE: '拼词',
  SPELLING: '拼写',
};

export const THEME_LABELS: Record<ThemeMode, string> = {
  SYSTEM: '跟随系统',
  LIGHT: '浅色纸感',
  DARK: '深色护眼',
};

export const ACCENT_LABELS: Record<TtsAccent, string> = {
  US: '美式 US',
  UK: '英式 UK',
};

export const ALL_CATEGORIES: WordbookCategory[] = ['JUNIOR_HIGH', 'SENIOR_HIGH', 'CET4', 'CET6', 'CUSTOM'];
export const ALL_STUDY_MODES: StudyMode[] = ['MIXED', 'FLASHCARD', 'QUIZ', 'SCRAMBLE', 'SPELLING'];

export const AppMetadata = {
  APP_NAME: '素词',
  APP_VERSION: '1.4.0',
  DEVELOPER_NAME: 'HamiyaYui / 羽宫昀熠',
  DEVELOPER_BILIBILI_NAME: '羽宫昀熠',
  DEVELOPER_GITHUB_NAME: 'HamiyaYui',
  BILIBILI_URL: 'https://space.bilibili.com/348425592',
  GITHUB_PROFILE_URL: 'https://github.com/HamiyaYui',
  PROJECT_URL: 'https://github.com/HamiyaYui/SuCi-Vocab',
  RELEASES_URL: 'https://github.com/HamiyaYui/SuCi-Vocab/releases',
};

export interface WordbookRecord {
  id: number;
  builtinKey?: string | null;
  name: string;
  category: WordbookCategory;
  description: string;
  isBuiltIn: boolean;
  createdAt: number;
}

export interface WordRecord {
  id: number;
  wordbookId: number;
  word: string;
  phonetic: string;
  partOfSpeech: string;
  meaning: string;
  exampleEn: string;
  exampleZh: string;
  note: string;
  createdAt: number;
}

export interface WordProgressRecord {
  wordId: number;
  status: MasteryStatus;
  easeFactor: number;
  intervalDays: number;
  repetitions: number;
  nextReviewAt: number;
  lastReviewedAt?: number | null;
  mistakeCount: number;
  consecutiveCorrectInMistake: number;
  isInMistakeBook: boolean;
  lastMistakeAt?: number | null;
}

export interface StudyLogRecord {
  dateKey: string;
  newWordsCount: number;
  reviewedWordsCount: number;
  mistakeReviewedCount: number;
}

export interface UserSettings {
  activeWordbookId: number;
  dailyNewTarget: number;
  dailyReviewLimit: number;
  mistakeGraduationStreak: number;
  defaultStudyMode: StudyMode;
  autoPronounce: boolean;
  preferOnlineAudio: boolean;
  ttsAccent: TtsAccent;
  themeMode: ThemeMode;
  showPhoneticOnFront: boolean;
  aiProviderPreset?: string;
  aiBaseUrl?: string;
  aiModel?: string;
  aiApiKey?: string;
}

export interface UserProfileRecord {
  id: number;
  name: string;
  note: string;
  activeWordbookId: number;
  createdAt: number;
}

export interface ProfileSummary extends UserProfileRecord {
  learnedWords: number;
  masteredWords: number;
  mistakeWords: number;
}

export interface AppDatabaseState {
  version: number;
  nextWordbookId: number;
  nextWordId: number;
  nextProfileId: number;
  activeProfileId: number;
  profiles: UserProfileRecord[];
  wordbooks: WordbookRecord[];
  words: WordRecord[];
  progressByProfile: Record<number, Record<number, WordProgressRecord>>;
  studyLogsByProfile: Record<number, Record<string, StudyLogRecord>>;
  settings: UserSettings;
}

export interface WordWithProgress {
  word: WordRecord;
  progress: WordProgressRecord;
  wordbookName: string;
}

export interface WordbookSummary extends WordbookRecord {
  totalWords: number;
  masteredWords: number;
  learningWords: number;
  dueWords: number;
  mistakeWords: number;
  newWords: number;
  masteryFraction: number;
}

export interface StudyLaunchRequest {
  sessionType: SessionType;
  wordbookId: number | null;
  initialMode: StudyMode;
  onlyHighFrequencyMistakes?: boolean;
  title: string;
}

export type MainTab = 'HOME' | 'MATCH' | 'WORDBOOK' | 'MISTAKES' | 'SETTINGS';

export function defaultSettings(): UserSettings {
  return {
    activeWordbookId: -1,
    dailyNewTarget: 20,
    dailyReviewLimit: 60,
    mistakeGraduationStreak: 3,
    defaultStudyMode: 'MIXED',
    autoPronounce: true,
    preferOnlineAudio: true,
    ttsAccent: 'US',
    themeMode: 'SYSTEM',
    showPhoneticOnFront: true,
    aiProviderPreset: 'ZHIPU',
    aiBaseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    aiModel: 'glm-4v-flash',
    aiApiKey: '',
  };
}

export function defaultProgress(wordId: number): WordProgressRecord {
  return {
    wordId,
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
}

export function todayDateKey(date = new Date()): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}
