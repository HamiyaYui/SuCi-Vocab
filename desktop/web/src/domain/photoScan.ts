import { WordRecord, WordbookRecord } from './types';

export type PhotoScanEngine = 'AI_VISION' | 'OFFLINE_RED_INK';
export type ScanSourceCategory = 'HANDWRITTEN' | 'CIRCLED' | 'UNDERLINED' | 'OTHER';

export const SOURCE_CATEGORY_ORDER: ScanSourceCategory[] = ['HANDWRITTEN', 'CIRCLED', 'UNDERLINED', 'OTHER'];

export const SOURCE_CATEGORY_LABELS: Record<ScanSourceCategory, string> = {
  HANDWRITTEN: '红笔手写',
  CIRCLED: '红笔画圈',
  UNDERLINED: '红笔下划线',
  OTHER: '其他标记',
};

export interface AiVisionPreset {
  id: string;
  label: string;
  baseUrl: string;
  defaultModel: string;
  hint: string;
}

export const AI_VISION_PRESETS: AiVisionPreset[] = [
  {
    id: 'ZHIPU',
    label: '智谱免费版',
    baseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    defaultModel: 'glm-4v-flash',
    hint: '推荐：glm-4v-flash 支持免费额度，手写与红笔圈词识别准确',
  },
  {
    id: 'QWEN',
    label: '通义千问',
    baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    defaultModel: 'qwen-vl-plus',
    hint: '阿里云百炼兼容端点，中文手写批注识别优秀',
  },
  {
    id: 'GEMINI',
    label: 'Gemini',
    baseUrl: 'https://generativelanguage.googleapis.com/v1beta/openai',
    defaultModel: 'gemini-2.5-flash',
    hint: 'Google Gemini OpenAI 兼容接口',
  },
  {
    id: 'OPENAI',
    label: 'OpenAI',
    baseUrl: 'https://api.openai.com/v1',
    defaultModel: 'gpt-4o-mini',
    hint: '标准 OpenAI Chat Completions 视觉接口',
  },
  {
    id: 'CUSTOM',
    label: '自定义',
    baseUrl: '',
    defaultModel: '',
    hint: '支持任意 OpenAI 兼容的视觉模型接口',
  },
];

export interface ExtractedWordCandidate {
  word: string;
  phonetic: string;
  partOfSpeech: string;
  meaning: string;
  exampleEn: string;
  exampleZh: string;
  sourceCategory: ScanSourceCategory;
  sourceTag: string;
  matchedWordId: number | null;
  matchedWordbookName: string;
  autoFilled: boolean;
  selected: boolean;
}

export interface OnlineDictEntry {
  phonetic: string;
  partOfSpeech: string;
  meaning: string;
  exampleEn: string;
  exampleZh: string;
}

const WORD_REGEX = /^[A-Za-z][A-Za-z'-]{1,28}[A-Za-z]$/;
const STOP_WORDS = new Set([
  'the', 'and', 'for', 'that', 'this', 'with', 'from', 'have', 'has', 'had',
  'was', 'were', 'are', 'but', 'not', 'you', 'your', 'his', 'her', 'its',
  'our', 'their', 'they', 'them', 'who', 'whom', 'which', 'what', 'when',
  'where', 'why', 'how', 'will', 'would', 'can', 'could', 'should', 'may',
  'might', 'must', 'shall', 'into', 'onto', 'upon', 'about', 'after', 'before',
  'over', 'under', 'again', 'then', 'than', 'also', 'just', 'very', 'more',
  'most', 'some', 'any', 'each', 'both', 'such', 'only', 'own', 'same',
  'other', 'been', 'being', 'does', 'did', 'done', 'doing', 'say', 'says',
  'said', 'get', 'got', 'one', 'two', 'three', 'four', 'five', 'all', 'out',
  'off', 'use', 'used', 'using', 'she', 'him', 'new', 'now', 'way', 'like',
  'make', 'made', 'take', 'took', 'come', 'came', 'know', 'knew', 'see', 'saw',
  'paragraph', 'page', 'option', 'question', 'answer', 'read', 'following',
]);

export function normalizeSourceCategory(rawTag?: string | null): ScanSourceCategory {
  const t = (rawTag ?? '').trim().toLowerCase();
  if (t.includes('手写') || t.includes('笔记') || t.includes('hand')) return 'HANDWRITTEN';
  if (t.includes('下划线') || t.includes('划线') || t.includes('underline')) return 'UNDERLINED';
  if (t.includes('圈') || t.includes('circle')) return 'CIRCLED';
  return 'OTHER';
}

function stripCodeFences(text: string): string {
  const m = text.match(/```(?:json)?\s*([\s\S]*?)\s*```/i);
  return m ? m[1] : text;
}

function extractJsonContainer(text: string): string | null {
  const arrStart = text.indexOf('[');
  const arrEnd = text.lastIndexOf(']');
  const objStart = text.indexOf('{');
  const objEnd = text.lastIndexOf('}');
  const hasArr = arrStart >= 0 && arrEnd > arrStart;
  const hasObj = objStart >= 0 && objEnd > objStart;
  if (hasObj && (!hasArr || objStart < arrStart)) return text.slice(objStart, objEnd + 1);
  if (hasArr) return text.slice(arrStart, arrEnd + 1);
  return null;
}

export function parseAiVisionJson(rawContent: string): ExtractedWordCandidate[] {
  const cleaned = stripCodeFences(rawContent).trim();
  if (!cleaned) return [];
  const snippet = extractJsonContainer(cleaned) ?? cleaned;
  let parsed: unknown;
  try {
    parsed = JSON.parse(snippet);
  } catch {
    return [];
  }

  let list: unknown[] | null = null;
  if (Array.isArray(parsed)) {
    list = parsed;
  } else if (parsed && typeof parsed === 'object') {
    const obj = parsed as Record<string, unknown>;
    const candidate = obj.words ?? obj.items ?? obj.data ?? obj.results;
    if (Array.isArray(candidate)) list = candidate;
  }
  if (!list) return [];

  const seen = new Set<string>();
  const out: ExtractedWordCandidate[] = [];
  for (const node of list) {
    if (!node || typeof node !== 'object') continue;
    const o = node as Record<string, unknown>;
    const word = String(o.word ?? '').trim().replace(/\s+/g, ' ');
    if (word.length < 2) continue;
    const key = word.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    const rawTag = String(o.sourceTag ?? o.source ?? 'AI 识别').trim() || 'AI 识别';
    const cat = normalizeSourceCategory(rawTag);
    out.push({
      word,
      phonetic: String(o.phonetic ?? '').trim(),
      partOfSpeech: String(o.partOfSpeech ?? o.pos ?? '').trim(),
      meaning: String(o.meaning ?? '').trim(),
      exampleEn: String(o.exampleEn ?? '').trim(),
      exampleZh: String(o.exampleZh ?? '').trim(),
      sourceCategory: cat,
      sourceTag: cat !== 'OTHER' ? SOURCE_CATEGORY_LABELS[cat] : rawTag,
      matchedWordId: null,
      matchedWordbookName: '',
      autoFilled: false,
      selected: true,
    });
  }
  return out;
}

export function isCandidateEnglishWord(token: string): boolean {
  const cleaned = token.trim().replace(/^[^A-Za-z]+|[^A-Za-z]+$/g, '');
  if (!WORD_REGEX.test(cleaned)) return false;
  return !STOP_WORDS.has(cleaned.toLowerCase());
}

export function candidateLemmaStems(word: string): string[] {
  const lower = word.trim().toLowerCase();
  const stems: string[] = [];
  if (lower.endsWith('ies') && lower.length > 4) stems.push(lower.slice(0, -3) + 'y');
  if (lower.endsWith('es') && lower.length > 3) stems.push(lower.slice(0, -2));
  if (lower.endsWith('s') && lower.length > 3) stems.push(lower.slice(0, -1));
  if (lower.endsWith('ied') && lower.length > 4) stems.push(lower.slice(0, -3) + 'y');
  if (lower.endsWith('ed') && lower.length > 3) {
    stems.push(lower.slice(0, -2));
    stems.push(lower.slice(0, -1));
    if (lower.length > 5 && lower[lower.length - 3] === lower[lower.length - 4]) {
      stems.push(lower.slice(0, -3));
    }
  }
  if (lower.endsWith('ing') && lower.length > 4) {
    const base = lower.slice(0, -3);
    stems.push(base, base + 'e');
    if (base.length > 2 && base[base.length - 1] === base[base.length - 2]) {
      stems.push(base.slice(0, -1));
    }
  }
  if (lower.endsWith('ly') && lower.length > 4) stems.push(lower.slice(0, -2));
  return Array.from(new Set(stems));
}

function findInDict(word: string, dict: Map<string, WordRecord>): WordRecord | undefined {
  const lower = word.trim().toLowerCase();
  if (dict.has(lower)) return dict.get(lower);
  for (const s of candidateLemmaStems(lower)) {
    if (dict.has(s)) return dict.get(s);
  }
  return undefined;
}

export function enrichCandidatesWithLocalDictionary(
  candidates: ExtractedWordCandidate[],
  dictionary: WordRecord[],
  wordbooks: Pick<WordbookRecord, 'id' | 'name'>[] = [],
): ExtractedWordCandidate[] {
  if (candidates.length === 0 || dictionary.length === 0) return candidates;
  const bookNameMap = new Map(wordbooks.map((b) => [b.id, b.name]));
  const map = new Map<string, WordRecord>();
  for (const w of dictionary) {
    const k = w.word.trim().toLowerCase();
    if (k && !map.has(k)) map.set(k, w);
  }
  return candidates.map((item) => {
    const hit = findInDict(item.word, map);
    if (!hit) return item;
    return {
      ...item,
      phonetic: item.phonetic || hit.phonetic,
      partOfSpeech: item.partOfSpeech || hit.partOfSpeech,
      meaning: item.meaning || hit.meaning,
      exampleEn: item.exampleEn || hit.exampleEn,
      exampleZh: item.exampleZh || hit.exampleZh,
      matchedWordId: hit.id,
      matchedWordbookName: bookNameMap.get(hit.wordbookId) ?? '',
    };
  });
}

export function applyOnlineDictionaryEntries(
  candidates: ExtractedWordCandidate[],
  entries: Record<string, OnlineDictEntry>,
): ExtractedWordCandidate[] {
  return candidates.map((item) => {
    const entry = entries[item.word.trim().toLowerCase()];
    if (!entry) return item;
    const filled = (!item.meaning && !!entry.meaning) || (!item.phonetic && !!entry.phonetic);
    return {
      ...item,
      phonetic: item.phonetic || entry.phonetic,
      partOfSpeech: item.partOfSpeech || entry.partOfSpeech,
      meaning: item.meaning || entry.meaning,
      exampleEn: item.exampleEn || entry.exampleEn,
      exampleZh: item.exampleZh || entry.exampleZh,
      autoFilled: item.autoFilled || filled,
    };
  });
}
