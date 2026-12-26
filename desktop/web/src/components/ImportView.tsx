import { ArrowLeft, FileText, Upload } from 'lucide-react';
import { DragEvent, useState } from 'react';
import { HostImportPayload, hostBridge } from '../bridge/hostBridge';
import {
  ColumnMapping,
  FORMAT_LABELS,
  ImportedWordCandidate,
  ParsedImportResult,
  applyColumnMapping,
  buildTabularPreview,
  parseImportText,
} from '../domain/importer';
import {
  ALL_CATEGORIES,
  CATEGORY_LABELS,
  DuplicateStrategy,
  WordbookCategory,
  WordbookSummary,
} from '../domain/types';

interface ImportViewProps {
  wordbooks: WordbookSummary[];
  onBack: () => void;
  onCommit: (
    candidates: ImportedWordCandidate[],
    newBookName: string,
    category: WordbookCategory,
    mergeBookId: number | null,
    strategy: DuplicateStrategy,
  ) => void;
}

const SAMPLE_TEXT = `1. abandon /əˈbændən/ v. 放弃；抛弃
2. acquire /əˈkwaɪər/ v. 获得；习得
3. resilient - 有韧性的；能迅速恢复的
4. serene：宁静的；平静的
5. sustainable\t/səˈsteɪnəbəl/\tadj. 可持续的`;

export function ImportView({ wordbooks, onBack, onCommit }: ImportViewProps) {
  const [tab, setTab] = useState<'FILE' | 'PASTE'>('FILE');
  const [pasteText, setPasteText] = useState('');
  const [dragging, setDragging] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [selectedFileName, setSelectedFileName] = useState('');

  const [parsed, setParsed] = useState<ParsedImportResult | null>(null);
  const [mapping, setMapping] = useState<ColumnMapping>({
    wordCol: 0,
    meaningCol: 1,
    phoneticCol: null,
    posCol: null,
    exampleEnCol: null,
    exampleZhCol: null,
    hasHeaderRow: false,
  });
  const [candidates, setCandidates] = useState<ImportedWordCandidate[]>([]);

  const [newBookName, setNewBookName] = useState('');
  const [category, setCategory] = useState<WordbookCategory>('CUSTOM');
  const [mergeBookId, setMergeBookId] = useState<number | null>(null);
  const [strategy, setStrategy] = useState<DuplicateStrategy>('SKIP');

  const applyParsed = (res: ParsedImportResult, fallbackName?: string) => {
    setParsed(res);
    setNewBookName(res.suggestedBookName || fallbackName || '导入词库');
    if (res.tabularPreview) {
      setMapping(res.tabularPreview.suggestedMapping);
      setCandidates(applyColumnMapping(res.tabularPreview, res.tabularPreview.suggestedMapping));
    } else {
      setCandidates(res.candidates);
    }
    setErrorMsg('');
  };

  const handleHostPayload = (payload: HostImportPayload) => {
    if (payload.canceled) return;
    if (payload.error) {
      setErrorMsg(payload.error);
      return;
    }
    const name = payload.fileName || 'imported.txt';
    setSelectedFileName(name);
    const base = name.includes('.') ? name.slice(0, name.lastIndexOf('.')) : name;

    if (payload.kind === 'tabular' && payload.rows) {
      const preview = buildTabularPreview(payload.rows);
      applyParsed(
        {
          format: payload.format ?? 'XLSX',
          detectedCharset: payload.format === 'ANKI_APKG' ? 'SQLite / APKG' : 'ZIP / XML',
          candidates: applyColumnMapping(preview, preview.suggestedMapping),
          tabularPreview: preview,
          suggestedBookName: base,
          warnings: payload.warnings ?? [],
        },
        base,
      );
    } else if (payload.text !== undefined) {
      applyParsed(parseImportText(payload.text, name, payload.charset ?? 'UTF-8'), base);
    }
  };

  const pickFile = async () => {
    if (hostBridge.isDesktopHost) {
      const payload = await hostBridge.pickImportFile();
      handleHostPayload(payload);
    } else {
      const input = document.createElement('input');
      input.type = 'file';
      input.onchange = async () => {
        const f = input.files?.[0];
        if (!f) return;
        const text = await f.text();
        setSelectedFileName(f.name);
        applyParsed(parseImportText(text, f.name, 'UTF-8'));
      };
      input.click();
    }
  };

  const onDrop = async (e: DragEvent) => {
    e.preventDefault();
    setDragging(false);
    const file = e.dataTransfer.files?.[0];
    if (!file) return;
    if (hostBridge.isDesktopHost) {
      const buf = await file.arrayBuffer();
      const bytes = new Uint8Array(buf);
      let bin = '';
      for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
      const payload = await hostBridge.parseDroppedFile(file.name, btoa(bin));
      handleHostPayload(payload);
    } else {
      const text = await file.text();
      setSelectedFileName(file.name);
      applyParsed(parseImportText(text, file.name, 'UTF-8'));
    }
  };

  const updateMapping = (next: ColumnMapping) => {
    setMapping(next);
    if (parsed?.tabularPreview) {
      setCandidates(applyColumnMapping(parsed.tabularPreview, next));
    }
  };

  return (
    <div className="page-container page-fade">
      <div className="page-header" style={{ marginBottom: 14 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <button className="btn-icon" onClick={onBack}>
            <ArrowLeft size={20} />
          </button>
          <h2 className="page-title" style={{ fontSize: 22 }}>导入自定义词库</h2>
        </div>
      </div>

      <div className="chip-row" style={{ marginBottom: 18 }}>
        {['CSV', 'TSV', 'TXT', 'JSON', '四六级 NDJSON', 'Excel (.xlsx)', 'Anki (.apkg)', 'Markdown (.md)', '有道 (.xml)', 'GBK/UTF-8 自动识别'].map((t) => (
          <span key={t} className="tag">{t}</span>
        ))}
      </div>

      <div className="home-grid">
        {/* Left: source & target */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
          <div className="card">
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 16 }}>
              <button
                className={`chip ${tab === 'FILE' ? 'selected' : ''}`}
                style={{ justifyContent: 'center', display: 'flex', gap: 6 }}
                onClick={() => setTab('FILE')}
              >
                <Upload size={15} />
                选择或拖入文件
              </button>
              <button
                className={`chip ${tab === 'PASTE' ? 'selected' : ''}`}
                style={{ justifyContent: 'center', display: 'flex', gap: 6 }}
                onClick={() => setTab('PASTE')}
              >
                <FileText size={15} />
                粘贴文本导入
              </button>
            </div>

            {tab === 'FILE' ? (
              <div
                className={`dropzone ${dragging ? 'dragging' : ''}`}
                onClick={pickFile}
                onDragOver={(e) => {
                  e.preventDefault();
                  setDragging(true);
                }}
                onDragLeave={() => setDragging(false)}
                onDrop={onDrop}
              >
                <Upload size={32} color="var(--primary)" style={{ marginBottom: 8 }} />
                <div style={{ fontWeight: 600, fontSize: 15 }}>
                  {selectedFileName || '点击选择或将词库文件拖到此处'}
                </div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 4 }}>
                  自动识别 UTF-8 / GB18030 编码与文件结构
                </div>
              </div>
            ) : (
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8, alignItems: 'center' }}>
                  <span style={{ fontSize: 13, fontWeight: 500 }}>粘贴单词列表（支持多格式混合）</span>
                  <button className="btn btn-ghost" style={{ fontSize: 12 }} onClick={() => setPasteText(SAMPLE_TEXT)}>
                    填入示例
                  </button>
                </div>
                <textarea
                  className="textarea"
                  style={{ minHeight: 150 }}
                  value={pasteText}
                  onChange={(e) => setPasteText(e.target.value)}
                  placeholder={'例如：\nabandon /əˈbændən/ v. 放弃\nresilient - 有韧性的'}
                />
                <button
                  className="btn btn-primary"
                  style={{ width: '100%', marginTop: 12 }}
                  disabled={!pasteText.trim()}
                  onClick={() => applyParsed(parseImportText(pasteText, '', 'UTF-8'), '粘贴导入词库')}
                >
                  解析并预览
                </button>
              </div>
            )}

            {errorMsg && <div style={{ color: 'var(--mistake)', fontSize: 12, marginTop: 10 }}>{errorMsg}</div>}
          </div>

          {parsed && (
            <div className="card">
              <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 12 }}>导入设置</h3>
              <div className="chip-row" style={{ marginBottom: 12 }}>
                <button className={`chip ${mergeBookId === null ? 'selected' : ''}`} onClick={() => setMergeBookId(null)}>
                  新建词库
                </button>
                <select
                  className="select"
                  style={{ width: 'auto', minWidth: 180, padding: '6px 10px' }}
                  value={mergeBookId ?? ''}
                  onChange={(e) => setMergeBookId(e.target.value ? Number(e.target.value) : null)}
                >
                  <option value="">或合并至现有词库…</option>
                  {wordbooks.map((b) => (
                    <option key={b.id} value={b.id}>{b.name}</option>
                  ))}
                </select>
              </div>

              {mergeBookId === null && (
                <>
                  <input
                    className="input"
                    style={{ marginBottom: 12 }}
                    value={newBookName}
                    onChange={(e) => setNewBookName(e.target.value)}
                    placeholder="词库名称"
                  />
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>词库分类</div>
                  <div className="chip-row" style={{ marginBottom: 12 }}>
                    {ALL_CATEGORIES.map((c) => (
                      <button key={c} className={`chip ${category === c ? 'selected' : ''}`} onClick={() => setCategory(c)}>
                        {CATEGORY_LABELS[c]}
                      </button>
                    ))}
                  </div>
                </>
              )}

              <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>重复词条处理</div>
              <div className="chip-row" style={{ marginBottom: 16 }}>
                <button className={`chip ${strategy === 'SKIP' ? 'selected' : ''}`} onClick={() => setStrategy('SKIP')}>
                  跳过重复
                </button>
                <button className={`chip ${strategy === 'OVERWRITE' ? 'selected' : ''}`} onClick={() => setStrategy('OVERWRITE')}>
                  覆盖更新
                </button>
              </div>

              <button
                className="btn btn-primary"
                style={{ width: '100%', height: 48 }}
                disabled={candidates.length === 0}
                onClick={() => onCommit(candidates, newBookName, category, mergeBookId, strategy)}
              >
                确认导入 {candidates.length} 个单词
              </button>
            </div>
          )}
        </div>

        {/* Right: preview or guide */}
        <div className="card">
          {!parsed ? (
            <div>
              <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 14 }}>支持的词库格式</h3>
              {[
                ['CSV / TSV / Excel (.xlsx)', '支持表头自动识别与手动调整列映射，兼容含引号逗号、空单元格及 GBK 中文编码。'],
                ['TXT 纯文本', '自动识别序号、Tab、竖线、冒号、破折号、行内音标（word /ipa/ 释义）与纯英文词表。'],
                ['JSON / 四六级 NDJSON', '支持对象数组、包装对象、键值对词典及 Kajweb / 有道四六级高考开源逐行 JSON。'],
                ['Anki 牌组 (.apkg)', '直接读取牌组 SQLite 笔记并清理 HTML 与音频标签，支持自由指定字段列。'],
                ['有道生词本 (.xml) / Markdown (.md)', '直接导入有道词典生词本 XML 与 Markdown 表格词单。'],
              ].map(([t, d]) => (
                <div key={t} style={{ marginBottom: 14 }}>
                  <div style={{ fontWeight: 600, fontSize: 13 }}>{t}</div>
                  <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>{d}</div>
                </div>
              ))}
            </div>
          ) : (
            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 }}>
                <h3 style={{ fontSize: 16, fontWeight: 600 }}>解析预览</h3>
                <span className="tag primary">
                  {FORMAT_LABELS[parsed.format]} · {parsed.detectedCharset}
                </span>
              </div>
              <div style={{ fontSize: 13, color: 'var(--known)', fontWeight: 600, marginBottom: 8 }}>
                共识别出 {candidates.length} 条单词
              </div>
              {parsed.warnings.map((w) => (
                <div key={w} style={{ fontSize: 12, color: 'var(--fuzzy)', marginBottom: 6 }}>
                  提示：{w}
                </div>
              ))}

              {parsed.tabularPreview && parsed.tabularPreview.headers.length >= 2 && (
                <>
                  <div className="divider" />
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
                    <span style={{ fontWeight: 600, fontSize: 13 }}>字段列映射</span>
                    <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 12 }}>
                      <input
                        type="checkbox"
                        checked={mapping.hasHeaderRow}
                        onChange={(e) => updateMapping({ ...mapping, hasHeaderRow: e.target.checked })}
                      />
                      首行为表头
                    </label>
                  </div>
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 10 }}>
                    <MapSelect label="单词列" headers={parsed.tabularPreview.headers} value={mapping.wordCol} allowNone={false} onChange={(v) => v !== null && updateMapping({ ...mapping, wordCol: v })} />
                    <MapSelect label="释义列" headers={parsed.tabularPreview.headers} value={mapping.meaningCol} allowNone={false} onChange={(v) => v !== null && updateMapping({ ...mapping, meaningCol: v })} />
                    <MapSelect label="音标列" headers={parsed.tabularPreview.headers} value={mapping.phoneticCol} allowNone onChange={(v) => updateMapping({ ...mapping, phoneticCol: v })} />
                    <MapSelect label="例句列" headers={parsed.tabularPreview.headers} value={mapping.exampleEnCol} allowNone onChange={(v) => updateMapping({ ...mapping, exampleEnCol: v })} />
                  </div>
                </>
              )}

              <div className="divider" />
              <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 8 }}>
                前 {Math.min(8, candidates.length)} 条预览
              </div>
              {candidates.slice(0, 8).map((c, idx) => (
                <div
                  key={`${c.word}_${idx}`}
                  style={{
                    display: 'grid',
                    gridTemplateColumns: '0.42fr 0.58fr',
                    gap: 10,
                    padding: '8px 0',
                    borderBottom: '1px solid var(--border)',
                    fontSize: 13,
                  }}
                >
                  <div>
                    <div style={{ fontWeight: 600 }}>{c.word}</div>
                    {c.phonetic && <div style={{ fontSize: 11, color: 'var(--text-secondary)' }}>{c.phonetic}</div>}
                  </div>
                  <div>
                    {c.partOfSpeech ? `${c.partOfSpeech} ` : ''}
                    {c.meaning || '（无释义）'}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

function MapSelect({
  label,
  headers,
  value,
  allowNone,
  onChange,
}: {
  label: string;
  headers: string[];
  value: number | null;
  allowNone: boolean;
  onChange: (val: number | null) => void;
}) {
  return (
    <label style={{ fontSize: 12, color: 'var(--text-secondary)', display: 'flex', flexDirection: 'column', gap: 4 }}>
      <span>{label}</span>
      <select
        className="select"
        style={{ padding: '6px 8px', fontSize: 12 }}
        value={value === null ? '' : String(value)}
        onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}
      >
        {allowNone && <option value="">不使用</option>}
        {headers.map((h, i) => (
          <option key={i} value={i}>
            列 {i + 1}：{h}
          </option>
        ))}
      </select>
    </label>
  );
}
