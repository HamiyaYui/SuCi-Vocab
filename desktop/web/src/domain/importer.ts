import { WordWithProgress } from './types';

export type ImportFormat =
  | 'CSV'
  | 'TSV'
  | 'TXT'
  | 'JSON'
  | 'NDJSON'
  | 'XLSX'
  | 'MARKDOWN'
  | 'YOUDAO_XML'
  | 'ANKI_APKG';

export const FORMAT_LABELS: Record<ImportFormat, string> = {
  CSV: 'CSV 表格',
  TSV: 'TSV 制表符表格',
  TXT: 'TXT 纯文本',
  JSON: 'JSON 词库',
  NDJSON: 'NDJSON 四六级/有道格式',
  XLSX: 'Excel 表格',
  MARKDOWN: 'Markdown 表格',
  YOUDAO_XML: '有道生词本 XML',
  ANKI_APKG: 'Anki 牌组',
};

export interface ImportedWordCandidate {
  word: string;
  phonetic: string;
  partOfSpeech: string;
  meaning: string;
  exampleEn: string;
  exampleZh: string;
}

export interface ColumnMapping {
  wordCol: number;
  meaningCol: number;
  phoneticCol: number | null;
  posCol: number | null;
  exampleEnCol: number | null;
  exampleZhCol: number | null;
  hasHeaderRow: boolean;
}

export interface TabularPreview {
  headers: string[];
  rows: string[][];
  suggestedMapping: ColumnMapping;
}

export interface ParsedImportResult {
  format: ImportFormat;
  detectedCharset: string;
  candidates: ImportedWordCandidate[];
  tabularPreview?: TabularPreview;
  suggestedBookName?: string;
  warnings: string[];
}

export function parseCsv(text: string, delimiter = ','): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;

  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (inQuotes) {
      if (c === '"') {
        if (text[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += c;
      }
    } else if (c === '"') {
      inQuotes = true;
    } else if (c === delimiter) {
      row.push(field.trim());
      field = '';
    } else if (c === '\r') {
      if (text[i + 1] === '\n') i++;
      row.push(field.trim());
      field = '';
      if (row.some((s) => s.length > 0)) rows.push(row);
      row = [];
    } else if (c === '\n') {
      row.push(field.trim());
      field = '';
      if (row.some((s) => s.length > 0)) rows.push(row);
      row = [];
    } else {
      field += c;
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field.trim());
    if (row.some((s) => s.length > 0)) rows.push(row);
  }
  return rows;
}

const WORD_KEYS = new Set([
  'word', 'vocab', 'vocabulary', 'term', 'headword', 'english', 'front', 'en',
  '单词', '词汇', '英文', '词条', '正面', '生词',
]);
const MEANING_KEYS = new Set([
  'meaning', 'meanings', 'translation', 'trans', 'definition', 'def', 'chinese', 'zh', 'cn', 'back',
  '释义', '意思', '中文', '翻译', '解释', '汉语', '背面', '词义',
]);
const PHONETIC_KEYS = new Set([
  'phonetic', 'ipa', 'pronunciation', 'pron', 'sound', 'usphone', 'ukphone',
  '音标', '发音', '美式音标', '英式音标',
]);
const POS_KEYS = new Set(['pos', 'partofspeech', 'part_of_speech', 'type', '词性']);
const EX_EN_KEYS = new Set(['example', 'exampleen', 'example_en', 'sentence', 'sentenceen', '例句', '英文例句']);
const EX_ZH_KEYS = new Set(['examplezh', 'example_zh', 'examplecn', 'sentencezh', 'sentence_trans', '例句翻译', '例句中文', '中文例句']);

function normHeader(v: string): string {
  return v.trim().toLowerCase().replace(/\s+/g, '').replace(/-/g, '_');
}

function looksLikeHeader(row: string[]): boolean {
  const hits = row.filter((c) => {
    const n = normHeader(c);
    return WORD_KEYS.has(n) || MEANING_KEYS.has(n) || PHONETIC_KEYS.has(n) || POS_KEYS.has(n) || EX_EN_KEYS.has(n) || EX_ZH_KEYS.has(n);
  }).length;
  return hits >= 2 || (row.length === 1 && WORD_KEYS.has(normHeader(row[0])));
}

export function buildTabularPreview(rows: string[][]): TabularPreview {
  if (rows.length === 0) {
    return {
      headers: [],
      rows: [],
      suggestedMapping: { wordCol: 0, meaningCol: 1, phoneticCol: null, posCol: null, exampleEnCol: null, exampleZhCol: null, hasHeaderRow: false },
    };
  }
  const maxCols = Math.max(1, ...rows.map((r) => r.length));
  const normalized = rows.map((r) => (r.length >= maxCols ? r : [...r, ...Array(maxCols - r.length).fill('')]));
  const first = normalized[0];
  const hasHeader = looksLikeHeader(first);
  const headers = hasHeader ? first.map((v, i) => v.trim() || `第 ${i + 1} 列`) : Array.from({ length: maxCols }, (_, i) => `第 ${i + 1} 列`);

  let wordCol: number | null = null;
  let meaningCol: number | null = null;
  let phoneticCol: number | null = null;
  let posCol: number | null = null;
  let exampleEnCol: number | null = null;
  let exampleZhCol: number | null = null;

  if (hasHeader) {
    first.forEach((cell, idx) => {
      const n = normHeader(cell);
      if (wordCol === null && (WORD_KEYS.has(n) || n.includes('单词') || n.includes('word'))) wordCol = idx;
      else if (meaningCol === null && (MEANING_KEYS.has(n) || n.includes('释义') || n.includes('meaning') || n.includes('翻译') || n.includes('trans'))) meaningCol = idx;
      else if (phoneticCol === null && (PHONETIC_KEYS.has(n) || n.includes('音标') || n.includes('phonetic') || n.includes('ipa'))) phoneticCol = idx;
      else if (posCol === null && (POS_KEYS.has(n) || n.includes('词性'))) posCol = idx;
      else if (exampleEnCol === null && (EX_EN_KEYS.has(n) || (n.includes('例句') && !n.includes('翻译') && !n.includes('中文')))) exampleEnCol = idx;
      else if (exampleZhCol === null && (EX_ZH_KEYS.has(n) || n.includes('例句翻译') || n.includes('例句中文'))) exampleZhCol = idx;
    });
  } else {
    const sample = normalized.slice(0, 15);
    for (let c = 0; c < maxCols; c++) {
      const vals = sample.map((r) => (r[c] ?? '').trim()).filter(Boolean);
      if (vals.length === 0) continue;
      const phoneRatio = vals.filter((v) => (v.startsWith('/') && v.endsWith('/')) || (v.startsWith('[') && v.endsWith(']'))).length / vals.length;
      const zhRatio = vals.filter((v) => /[\u4E00-\u9FFF]/.test(v)).length / vals.length;
      const enRatio = vals.filter((v) => /^[A-Za-z][A-Za-z'\- ]{0,40}$/.test(v)).length / vals.length;
      if (phoneticCol === null && phoneRatio >= 0.5) phoneticCol = c;
      else if (wordCol === null && enRatio >= 0.6) wordCol = c;
      else if (meaningCol === null && zhRatio >= 0.5) meaningCol = c;
    }
  }

  const finalWord = wordCol ?? 0;
  const finalMeaning = meaningCol ?? (maxCols > 1 && finalWord !== 1 ? 1 : maxCols > 2 ? 2 : 0);

  return {
    headers,
    rows: normalized,
    suggestedMapping: {
      wordCol: finalWord,
      meaningCol: finalMeaning < maxCols ? finalMeaning : 0,
      phoneticCol: phoneticCol !== null && phoneticCol !== finalWord && phoneticCol !== finalMeaning ? phoneticCol : null,
      posCol: posCol !== null && posCol !== finalWord && posCol !== finalMeaning ? posCol : null,
      exampleEnCol,
      exampleZhCol,
      hasHeaderRow: hasHeader,
    },
  };
}

export function applyColumnMapping(preview: TabularPreview, mapping: ColumnMapping): ImportedWordCandidate[] {
  const dataRows = mapping.hasHeaderRow ? preview.rows.slice(1) : preview.rows;
  const out: ImportedWordCandidate[] = [];
  for (const row of dataRows) {
    const word = (row[mapping.wordCol] ?? '').trim();
    if (!word) continue;
    out.push({
      word,
      meaning: (row[mapping.meaningCol] ?? '').trim(),
      phonetic: mapping.phoneticCol !== null ? (row[mapping.phoneticCol] ?? '').trim() : '',
      partOfSpeech: mapping.posCol !== null ? (row[mapping.posCol] ?? '').trim() : '',
      exampleEn: mapping.exampleEnCol !== null ? (row[mapping.exampleEnCol] ?? '').trim() : '',
      exampleZh: mapping.exampleZhCol !== null ? (row[mapping.exampleZhCol] ?? '').trim() : '',
    });
  }
  return out;
}

function extractPos(raw: string): [string, string] {
  const trimmed = raw.trim();
  const m = trimmed.match(/^((?:(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int)\.?\/?)+)\s+(.+)$/i);
  if (m && m[1].includes('.')) return [m[1].trim(), m[2].trim()];
  return ['', trimmed];
}

function normalizePhonetic(raw: string): string {
  const t = raw.trim();
  if (!t) return '';
  if ((t.startsWith('/') && t.endsWith('/')) || (t.startsWith('[') && t.endsWith(']'))) return t;
  return `/${t}/`;
}

export function parseTxtHeuristics(text: string): ImportedWordCandidate[] {
  const out: ImportedWordCandidate[] = [];
  for (const rawLine of text.split(/\r?\n/)) {
    const cleaned = rawLine.trim().replace(/^\uFEFF/, '');
    if (!cleaned || cleaned.startsWith('#') || cleaned.startsWith('//')) continue;
    const line = cleaned.replace(/^\s*\d+\s*[.、)）\]]\s*/, '').trim();
    if (!line) continue;

    if (line.includes('\t')) {
      const parts = line.split('\t').map((s) => s.trim()).filter(Boolean);
      if (parts.length >= 2) {
        out.push(candidateFromParts(parts));
        continue;
      }
    }
    if (line.includes('|')) {
      const parts = line.split('|').map((s) => s.trim()).filter(Boolean);
      if (parts.length >= 2) {
        out.push(candidateFromParts(parts));
        continue;
      }
    }
    const phoneMatch = line.match(/^([A-Za-z][A-Za-z'\- ]{0,45}?)\s+([/\[][^/\]]{1,40}[/\]])\s*(.*)$/);
    if (phoneMatch) {
      const [pos, meaning] = extractPos(phoneMatch[3]);
      out.push({ word: phoneMatch[1].trim(), phonetic: phoneMatch[2].trim(), partOfSpeech: pos, meaning, exampleEn: '', exampleZh: '' });
      continue;
    }
    const colonIndices = [line.indexOf('：'), line.indexOf(':')].filter((idx) => idx > 0);
    if (colonIndices.length > 0) {
      const idx = Math.min(...colonIndices);
      const left = line.slice(0, idx).trim();
      const right = line.slice(idx + 1).trim();
      if (left && right && /[A-Za-z]/.test(left)) {
        const [pos, meaning] = extractPos(right);
        out.push({ word: left, phonetic: '', partOfSpeech: pos, meaning, exampleEn: '', exampleZh: '' });
        continue;
      }
    }
    const dashParts = line.split(/\s+[\-—–]{1,2}\s+/);
    if (dashParts.length >= 2) {
      const left = dashParts[0].trim();
      const right = dashParts.slice(1).join(' - ').trim();
      if (left && right) {
        const [pos, meaning] = extractPos(right);
        out.push({ word: left, phonetic: '', partOfSpeech: pos, meaning, exampleEn: '', exampleZh: '' });
        continue;
      }
    }
    const zhMatch = line.match(/^([A-Za-z][A-Za-z'\- ]{0,45}?)\s+((?:(?:n|v|vt|vi|adj|adv|prep|conj|pron|num|art|int)\.\s*)?[\u4E00-\u9FFF].*)$/i);
    if (zhMatch) {
      const [pos, meaning] = extractPos(zhMatch[2]);
      out.push({ word: zhMatch[1].trim(), phonetic: '', partOfSpeech: pos, meaning, exampleEn: '', exampleZh: '' });
      continue;
    }
    const posMatch = line.match(/^([A-Za-z][A-Za-z'\- ]{0,45}?)\s+((?:n|v|vt|vi|adj|adv|prep|conj|pron)\.\s+.+)$/i);
    if (posMatch) {
      const [pos, meaning] = extractPos(posMatch[2]);
      out.push({ word: posMatch[1].trim(), phonetic: '', partOfSpeech: pos, meaning, exampleEn: '', exampleZh: '' });
      continue;
    }
    if (/^[A-Za-z][A-Za-z'\-]{0,40}$/.test(line)) {
      out.push({ word: line, phonetic: '', partOfSpeech: '', meaning: '', exampleEn: '', exampleZh: '' });
    }
  }
  return out;
}

function candidateFromParts(parts: string[]): ImportedWordCandidate {
  const word = parts[0];
  const second = parts[1] ?? '';
  const third = parts[2] ?? '';
  if ((second.startsWith('/') && second.endsWith('/')) || (second.startsWith('[') && second.endsWith(']'))) {
    const [pos, meaning] = extractPos(third);
    return { word, phonetic: second, partOfSpeech: pos, meaning, exampleEn: parts[3] ?? '', exampleZh: parts[4] ?? '' };
  }
  const [pos, meaning] = extractPos(second);
  return { word, phonetic: '', partOfSpeech: pos, meaning, exampleEn: third, exampleZh: parts[3] ?? '' };
}

function firstStr(obj: Record<string, unknown>, keys: string[]): string {
  for (const k of keys) {
    const v = obj[k];
    if (typeof v === 'string' && v.trim()) return v.trim();
  }
  return '';
}

function parseKajwebObj(obj: Record<string, unknown>): ImportedWordCandidate | null {
  const word = firstStr(obj, ['headWord', 'word']);
  if (!word) return null;
  const content = (obj.content as Record<string, unknown> | undefined)?.word as Record<string, unknown> | undefined;
  const inner = content?.content as Record<string, unknown> | undefined;
  const phone = inner ? firstStr(inner, ['usphone', 'ukphone', 'phone']) : '';
  const trans = Array.isArray(inner?.trans) ? (inner.trans as Record<string, unknown>[]) : [];
  const posList: string[] = [];
  const meanings: string[] = [];
  for (const t of trans) {
    const p = firstStr(t, ['pos']);
    const cn = firstStr(t, ['tranCn']);
    if (p) {
      const fmt = p.endsWith('.') ? p : `${p}.`;
      if (!posList.includes(fmt)) posList.push(fmt);
    }
    if (cn) meanings.push(cn);
  }
  const sentObj = inner?.sentence as Record<string, unknown> | undefined;
  const sentences = Array.isArray(sentObj?.sentences) ? (sentObj.sentences as Record<string, unknown>[]) : [];
  const firstSent = sentences[0];
  return {
    word,
    phonetic: normalizePhonetic(phone),
    partOfSpeech: posList.join('/'),
    meaning: meanings.join('；'),
    exampleEn: firstSent ? firstStr(firstSent, ['sContent']) : '',
    exampleZh: firstSent ? firstStr(firstSent, ['sCn']) : '',
  };
}

function parseFlatJsonObj(obj: Record<string, unknown>): ImportedWordCandidate | null {
  if ('headWord' in obj && 'content' in obj) return parseKajwebObj(obj);
  const word = firstStr(obj, ['word', 'term', 'headword', 'headWord', 'vocab', 'english', 'en', 'name']);
  if (!word) return null;
  let meaning = firstStr(obj, ['meaning', 'meanings', 'translation', 'trans', 'definition', 'def', 'chinese', 'zh', 'cn', 'explain']);
  if (!meaning && Array.isArray(obj.translations)) {
    meaning = obj.translations
      .map((item) => (typeof item === 'string' ? item : item && typeof item === 'object' ? firstStr(item as Record<string, unknown>, ['translation', 'meaning', 'tranCn', 'cn']) : ''))
      .filter(Boolean)
      .join('；');
  }
  return {
    word,
    phonetic: normalizePhonetic(firstStr(obj, ['phonetic', 'ipa', 'usphone', 'ukphone', 'pron', 'pronunciation'])),
    partOfSpeech: firstStr(obj, ['pos', 'partOfSpeech', 'part_of_speech', 'type']),
    meaning,
    exampleEn: firstStr(obj, ['exampleEn', 'example_en', 'example', 'sentence', 'sentenceEn']),
    exampleZh: firstStr(obj, ['exampleZh', 'example_zh', 'exampleCn', 'sentenceZh', 'sentence_trans']),
  };
}

export function parseJsonVocab(text: string): { format: ImportFormat; candidates: ImportedWordCandidate[]; suggestedBookName?: string; warnings: string[] } {
  const trimmed = text.trim().replace(/^\uFEFF/, '');
  if (!trimmed) return { format: 'JSON', candidates: [], warnings: [] };
  try {
    const parsed = JSON.parse(trimmed);
    if (Array.isArray(parsed)) {
      return {
        format: 'JSON',
        candidates: parsed.map((e) => (e && typeof e === 'object' ? parseFlatJsonObj(e as Record<string, unknown>) : null)).filter((x): x is ImportedWordCandidate => x !== null),
        warnings: [],
      };
    }
    if (parsed && typeof parsed === 'object') {
      const obj = parsed as Record<string, unknown>;
      const bookName = firstStr(obj, ['name', 'title', 'bookName', 'wordbookName']) || undefined;
      const listKey = ['words', 'data', 'list', 'items', 'entries', 'vocab'].find((k) => Array.isArray(obj[k]));
      if (listKey) {
        const arr = obj[listKey] as unknown[];
        return {
          format: 'JSON',
          candidates: arr.map((e) => (e && typeof e === 'object' ? parseFlatJsonObj(e as Record<string, unknown>) : null)).filter((x): x is ImportedWordCandidate => x !== null),
          suggestedBookName: bookName,
          warnings: [],
        };
      }
      if ('headWord' in obj) {
        const one = parseKajwebObj(obj);
        return { format: 'NDJSON', candidates: one ? [one] : [], warnings: [] };
      }
      if ('word' in obj || 'term' in obj) {
        const one = parseFlatJsonObj(obj);
        return { format: 'JSON', candidates: one ? [one] : [], warnings: [] };
      }
      const candidates: ImportedWordCandidate[] = [];
      for (const [k, v] of Object.entries(obj)) {
        const word = k.trim();
        if (!word) continue;
        if (typeof v === 'string') {
          candidates.push({ word, phonetic: '', partOfSpeech: '', meaning: v.trim(), exampleEn: '', exampleZh: '' });
        } else if (v && typeof v === 'object') {
          const flat = parseFlatJsonObj(v as Record<string, unknown>);
          candidates.push(flat ? { ...flat, word: flat.word || word } : { word, phonetic: '', partOfSpeech: '', meaning: '', exampleEn: '', exampleZh: '' });
        }
      }
      return { format: 'JSON', candidates, warnings: [] };
    }
  } catch {
    // Fall through to NDJSON
  }

  const candidates: ImportedWordCandidate[] = [];
  let badLines = 0;
  for (const line of trimmed.split(/\r?\n/)) {
    const clean = line.trim();
    if (!clean) continue;
    try {
      const obj = JSON.parse(clean);
      if (obj && typeof obj === 'object') {
        const item = parseFlatJsonObj(obj as Record<string, unknown>);
        if (item) candidates.push(item);
      }
    } catch {
      badLines++;
    }
  }
  return {
    format: 'NDJSON',
    candidates,
    warnings: badLines > 0 ? [`已跳过 ${badLines} 行无法解析的 JSON 内容`] : [],
  };
}

function parseYoudaoXml(text: string): ImportedWordCandidate[] {
  const candidates: ImportedWordCandidate[] = [];
  const itemMatches = text.matchAll(/<item\b[^>]*>([\s\S]*?)<\/item>/gi);
  const tagText = (block: string, tag: string) => {
    const m = block.match(new RegExp(`<${tag}\\b[^>]*>([\\s\\S]*?)<\\/${tag}>`, 'i'));
    if (!m) return '';
    return m[1].replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').trim();
  };
  for (const match of itemMatches) {
    const block = match[1];
    const word = tagText(block, 'word');
    if (!word) continue;
    candidates.push({
      word,
      phonetic: tagText(block, 'phonetic'),
      partOfSpeech: tagText(block, 'pos'),
      meaning: tagText(block, 'trans').replace(/\r?\n/g, '；'),
      exampleEn: tagText(block, 'example'),
      exampleZh: tagText(block, 'example_zh'),
    });
  }
  return candidates;
}

function looksLikeMarkdownTable(text: string): boolean {
  const lines = text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean).slice(0, 10);
  if (lines.length < 2) return false;
  return lines.filter((l) => l.includes('|')).length >= 2 && lines.some((l) => /^[|\s:\-—]+$/.test(l) && l.includes('|') && l.includes('-'));
}

function parseMarkdownTable(text: string): TabularPreview {
  const rows: string[][] = [];
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line.includes('|') || /^[|\s:\-—]+$/.test(line)) continue;
    const stripped = line.replace(/^\|/, '').replace(/\|$/, '');
    const cells = stripped.split('|').map((c) => c.trim());
    if (cells.some(Boolean)) rows.push(cells);
  }
  return buildTabularPreview(rows);
}

function looksLikeCsv(text: string): boolean {
  const sample = text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean).slice(0, 5);
  if (sample.length < 2) return false;
  const counts = sample.map((line) => {
    let commas = 0;
    let inQuotes = false;
    for (const ch of line) {
      if (ch === '"') inQuotes = !inQuotes;
      else if (ch === ',' && !inQuotes) commas++;
    }
    return commas;
  });
  return counts.every((c) => c >= 1) && new Set(counts).size <= 2;
}

export function parseImportText(text: string, fileName = '', detectedCharset = 'UTF-8'): ParsedImportResult {
  const ext = fileName.includes('.') ? fileName.split('.').pop()!.toLowerCase() : '';
  const baseName = fileName.includes('.') ? fileName.slice(0, fileName.lastIndexOf('.')).trim() || undefined : undefined;
  const trimmed = text.trim().replace(/^\uFEFF/, '');
  if (!trimmed) {
    return { format: 'TXT', detectedCharset, candidates: [], suggestedBookName: baseName, warnings: ['文件内容为空'] };
  }

  if (ext === 'xml' || (trimmed.startsWith('<') && (trimmed.includes('<wordbook') || trimmed.includes('<item>')))) {
    const candidates = parseYoudaoXml(trimmed);
    return {
      format: 'YOUDAO_XML',
      detectedCharset,
      candidates,
      suggestedBookName: baseName,
      warnings: candidates.length === 0 ? ['未能从 XML 中提取到生词节点'] : [],
    };
  }

  if (['json', 'ndjson', 'jsonl'].includes(ext) || trimmed.startsWith('[') || (trimmed.startsWith('{') && trimmed.includes(':'))) {
    const res = parseJsonVocab(trimmed);
    if (res.candidates.length > 0 || ['json', 'ndjson', 'jsonl'].includes(ext)) {
      return {
        format: res.format,
        detectedCharset,
        candidates: res.candidates,
        suggestedBookName: res.suggestedBookName ?? baseName,
        warnings: res.warnings,
      };
    }
  }

  if (['md', 'markdown'].includes(ext) || looksLikeMarkdownTable(trimmed)) {
    const preview = parseMarkdownTable(trimmed);
    if (preview.rows.length > 0) {
      return {
        format: 'MARKDOWN',
        detectedCharset,
        candidates: applyColumnMapping(preview, preview.suggestedMapping),
        tabularPreview: preview,
        suggestedBookName: baseName,
        warnings: [],
      };
    }
  }

  if (ext === 'tsv') {
    const preview = buildTabularPreview(parseCsv(trimmed, '\t'));
    return {
      format: 'TSV',
      detectedCharset,
      candidates: applyColumnMapping(preview, preview.suggestedMapping),
      tabularPreview: preview,
      suggestedBookName: baseName,
      warnings: [],
    };
  }

  if (ext === 'csv' || looksLikeCsv(trimmed)) {
    const preview = buildTabularPreview(parseCsv(trimmed, ','));
    return {
      format: 'CSV',
      detectedCharset,
      candidates: applyColumnMapping(preview, preview.suggestedMapping),
      tabularPreview: preview,
      suggestedBookName: baseName,
      warnings: [],
    };
  }

  const sample = trimmed.split(/\r?\n/).filter((l) => l.trim()).slice(0, 5);
  if (sample.length >= 2 && sample.every((l) => l.includes('\t'))) {
    const preview = buildTabularPreview(parseCsv(trimmed, '\t'));
    return {
      format: 'TSV',
      detectedCharset,
      candidates: applyColumnMapping(preview, preview.suggestedMapping),
      tabularPreview: preview,
      suggestedBookName: baseName,
      warnings: [],
    };
  }

  const candidates = parseTxtHeuristics(trimmed);
  return {
    format: 'TXT',
    detectedCharset,
    candidates,
    suggestedBookName: baseName,
    warnings: candidates.length === 0 ? ['未能识别出有效的单词行，请参考格式示例或改用 CSV/JSON/TXT 导入。'] : [],
  };
}

export function escapeCsvField(value: string): string {
  if (/[",\r\n]/.test(value)) return `"${value.replace(/"/g, '""')}"`;
  return value;
}

export function buildCsvExport(items: WordWithProgress[], includeMistakeCount = false): string {
  const lines: string[] = [];
  lines.push(includeMistakeCount ? '单词,音标,词性,释义,例句,例句翻译,错误次数,所属词库' : '单词,音标,词性,释义,例句,例句翻译');
  for (const item of items) {
    const w = item.word;
    const cols = [w.word, w.phonetic, w.partOfSpeech, w.meaning, w.exampleEn, w.exampleZh];
    if (includeMistakeCount) cols.push(String(item.progress.mistakeCount), item.wordbookName);
    lines.push(cols.map(escapeCsvField).join(','));
  }
  return `\uFEFF${lines.join('\r\n')}\r\n`;
}
