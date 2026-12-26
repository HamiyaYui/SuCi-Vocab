import { ArrowLeft, Camera, Check, ChevronDown, Pencil, RotateCw, Sparkles, Upload, User, Volume2 } from 'lucide-react';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { hostBridge } from '../bridge/hostBridge';
import {
  AI_VISION_PRESETS,
  ExtractedWordCandidate,
  PhotoScanEngine,
  SOURCE_CATEGORY_LABELS,
  SOURCE_CATEGORY_ORDER,
  ScanSourceCategory,
  applyOnlineDictionaryEntries,
  enrichCandidatesWithLocalDictionary,
  normalizeSourceCategory,
  parseAiVisionJson,
} from '../domain/photoScan';
import { PhotoScanCommitItem, getActiveProfile } from '../domain/store';
import {
  ALL_CATEGORIES,
  AppDatabaseState,
  CATEGORY_LABELS,
  UserSettings,
  WordbookCategory,
  WordbookSummary,
} from '../domain/types';

interface PhotoScanViewProps {
  state: AppDatabaseState;
  wordbooks: WordbookSummary[];
  onBack: () => void;
  onOpenProfiles: () => void;
  onUpdateSettings: (patch: Partial<UserSettings>) => void;
  onPronounce: (word: string) => void;
  onCommit: (
    items: PhotoScanCommitItem[],
    newBookName: string,
    category: WordbookCategory,
    mergeBookId: number | null,
    smartMatchExistingCards: boolean,
    addToMistakeBook: boolean,
  ) => void;
  onToast: (msg: string) => void;
}

function todayMmDd(): string {
  const d = new Date();
  return `${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function rotateDataUrl90(dataUrl: string): Promise<string> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => {
      const canvas = document.createElement('canvas');
      canvas.width = img.height;
      canvas.height = img.width;
      const ctx = canvas.getContext('2d');
      if (!ctx) {
        reject(new Error('无法创建画布'));
        return;
      }
      ctx.translate(canvas.width / 2, canvas.height / 2);
      ctx.rotate(Math.PI / 2);
      ctx.drawImage(img, -img.width / 2, -img.height / 2);
      resolve(canvas.toDataURL('image/jpeg', 0.9));
    };
    img.onerror = () => reject(new Error('图片旋转失败'));
    img.src = dataUrl;
  });
}

function categoryTagClass(cat: ScanSourceCategory): string {
  if (cat === 'HANDWRITTEN') return 'mistake';
  if (cat === 'CIRCLED') return 'fuzzy';
  if (cat === 'UNDERLINED') return 'primary';
  return '';
}

export function PhotoScanView({
  state,
  wordbooks,
  onBack,
  onOpenProfiles,
  onUpdateSettings,
  onPronounce,
  onCommit,
  onToast,
}: PhotoScanViewProps) {
  const activeProfile = getActiveProfile(state);

  const [engine, setEngine] = useState<PhotoScanEngine>('AI_VISION');
  const [redInkOnly, setRedInkOnly] = useState(true);
  const [showAiConfig, setShowAiConfig] = useState(!(state.settings.aiApiKey ?? '').trim());

  const [aiPreset, setAiPreset] = useState(state.settings.aiProviderPreset ?? 'ZHIPU');
  const [aiBaseUrl, setAiBaseUrl] = useState(state.settings.aiBaseUrl ?? 'https://open.bigmodel.cn/api/paas/v4');
  const [aiModel, setAiModel] = useState(state.settings.aiModel ?? 'glm-4v-flash');
  const [aiApiKey, setAiApiKey] = useState(state.settings.aiApiKey ?? '');

  const [imageDataUrl, setImageDataUrl] = useState<string | null>(null);
  const [imageMime, setImageMime] = useState('image/jpeg');
  const [dragging, setDragging] = useState(false);
  const [analyzing, setAnalyzing] = useState(false);
  const [enriching, setEnriching] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const [candidates, setCandidates] = useState<ExtractedWordCandidate[]>([]);
  const [filterCat, setFilterCat] = useState<ScanSourceCategory | 'ALL'>('ALL');
  const [editingIdx, setEditingIdx] = useState<number | null>(null);
  const [editWord, setEditWord] = useState('');
  const [editMeaning, setEditMeaning] = useState('');

  const [smartMatchExisting, setSmartMatchExisting] = useState(true);
  const [targetBookName, setTargetBookName] = useState(`拍照提词 ${todayMmDd()}`);
  const [mergeBookId, setMergeBookId] = useState<number | null>(null);
  const [category, setCategory] = useState<WordbookCategory>('CUSTOM');
  const [addToMistakeBook, setAddToMistakeBook] = useState(true);

  const loadFile = useCallback((file: File) => {
    if (!file.type.startsWith('image/')) {
      onToast('请拖入或粘贴图片文件');
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        setImageDataUrl(reader.result);
        setImageMime(file.type || 'image/jpeg');
        setCandidates([]);
        setFilterCat('ALL');
        setErrorMsg(null);
      }
    };
    reader.readAsDataURL(file);
  }, [onToast]);

  // Support Ctrl+V pasting screenshots directly & Esc to go back
  useEffect(() => {
    const onPaste = (e: ClipboardEvent) => {
      const items = e.clipboardData?.items;
      if (!items) return;
      for (const item of items) {
        if (item.type.startsWith('image/')) {
          const file = item.getAsFile();
          if (file) {
            loadFile(file);
            onToast('已粘贴剪贴板图片');
            e.preventDefault();
            break;
          }
        }
      }
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && editingIdx === null) onBack();
    };
    window.addEventListener('paste', onPaste);
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('paste', onPaste);
      window.removeEventListener('keydown', onKey);
    };
  }, [editingIdx, loadFile, onBack, onToast]);

  const handlePickImage = async () => {
    if (hostBridge.isDesktopHost) {
      const res = await hostBridge.pickImageFile();
      if (!res.canceled && res.dataUrl) {
        setImageDataUrl(res.dataUrl);
        setImageMime(res.mimeType ?? 'image/jpeg');
        setCandidates([]);
        setFilterCat('ALL');
        setErrorMsg(null);
      }
    } else {
      const input = document.createElement('input');
      input.type = 'file';
      input.accept = 'image/*';
      input.onchange = () => {
        const f = input.files?.[0];
        if (f) loadFile(f);
      };
      input.click();
    }
  };

  const handleRotate = async () => {
    if (!imageDataUrl) return;
    try {
      const rotated = await rotateDataUrl90(imageDataUrl);
      setImageDataUrl(rotated);
      setImageMime('image/jpeg');
    } catch {
      onToast('图片旋转失败');
    }
  };

  const runOnlineEnrich = useCallback(async (baseList: ExtractedWordCandidate[]) => {
    const missing = baseList.filter((c) => !c.meaning || !c.phonetic).map((c) => c.word);
    if (missing.length === 0) return;
    setEnriching(true);
    try {
      const resp = await hostBridge.lookupDictionaryBatch(missing);
      if (resp?.entries) {
        setCandidates(applyOnlineDictionaryEntries(baseList, resp.entries));
      }
    } catch {
      // Best effort; ignore network failures silently
    } finally {
      setEnriching(false);
    }
  }, []);

  const handleAnalyze = async () => {
    if (!imageDataUrl || analyzing) return;
    setAnalyzing(true);
    setErrorMsg(null);
    setFilterCat('ALL');
    try {
      let extracted: ExtractedWordCandidate[] = [];
      if (engine === 'AI_VISION') {
        const res = await hostBridge.analyzePhotoAi({
          imageBase64: imageDataUrl,
          mimeType: imageMime,
          baseUrl: aiBaseUrl,
          model: aiModel,
          apiKey: aiApiKey,
        });
        extracted = enrichCandidatesWithLocalDictionary(parseAiVisionJson(res.rawContent), state.words, state.wordbooks);
      } else {
        const res = await hostBridge.analyzePhotoOffline({
          imageBase64: imageDataUrl,
          redInkOnly,
        });
        const baseList: ExtractedWordCandidate[] = (res.words ?? []).map((w) => {
          const cat = normalizeSourceCategory(w.sourceTag);
          return {
            word: w.word,
            phonetic: '',
            partOfSpeech: '',
            meaning: '',
            exampleEn: '',
            exampleZh: '',
            sourceCategory: cat,
            sourceTag: cat !== 'OTHER' ? SOURCE_CATEGORY_LABELS[cat] : (w.sourceTag || '离线 OCR'),
            matchedWordId: null,
            matchedWordbookName: '',
            autoFilled: false,
            selected: true,
          };
        });
        extracted = enrichCandidatesWithLocalDictionary(baseList, state.words, state.wordbooks);
      }
      setCandidates(extracted);
      if (extracted.length === 0) {
        setErrorMsg(
          engine === 'OFFLINE_RED_INK' && redInkOnly
            ? '未检测到明显红笔标记单词。可尝试关闭「仅提取红笔词」或切换到「AI 精准识图」。'
            : '未能识别到重点单词，请确认图片清晰且方向正确。',
        );
      } else {
        setAnalyzing(false);
        await runOnlineEnrich(extracted);
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '识别失败，请重试');
    } finally {
      setAnalyzing(false);
    }
  };

  const categoryCounts = useMemo(() => {
    const map: Record<ScanSourceCategory, number> = { HANDWRITTEN: 0, CIRCLED: 0, UNDERLINED: 0, OTHER: 0 };
    for (const c of candidates) map[c.sourceCategory]++;
    return map;
  }, [candidates]);

  const presentCategories = useMemo(
    () => SOURCE_CATEGORY_ORDER.filter((cat) => categoryCounts[cat] > 0),
    [categoryCounts],
  );

  const selectedCandidates = useMemo(() => candidates.filter((c) => c.selected), [candidates]);
  const selectedCount = selectedCandidates.length;
  const unmatchedSelectedCount = useMemo(
    () => selectedCandidates.filter((c) => c.matchedWordId === null).length,
    [selectedCandidates],
  );

  const selectOnlyCategory = (cat: ScanSourceCategory) => {
    setCandidates((cs) => cs.map((c) => ({ ...c, selected: c.sourceCategory === cat })));
    setFilterCat(cat);
  };

  const visibleCategories = filterCat === 'ALL' ? presentCategories : [filterCat];

  return (
    <div className="split-layout page-fade" style={{ gridTemplateColumns: '410px 1fr' }}>
      {/* Left panel: controls + image preview */}
      <div className="split-left">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
            <button className="btn-icon" onClick={onBack} title="返回 (Esc)">
              <ArrowLeft size={18} />
            </button>
            <h2 className="page-title" style={{ fontSize: 22 }}>识图提词</h2>
          </div>
          <button className="profile-pill" onClick={onOpenProfiles} title="切换目标学生">
            <User size={13} />
            <span>{activeProfile.name}</span>
            <ChevronDown size={13} />
          </button>
        </div>

        {/* Engine card */}
        <div className="card" style={{ padding: 16 }}>
          <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>识别引擎</div>
          <div className="chip-row" style={{ marginBottom: 10 }}>
            <button
              className={`chip ${engine === 'AI_VISION' ? 'selected' : ''}`}
              style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}
              onClick={() => setEngine('AI_VISION')}
            >
              <Sparkles size={13} />
              AI 精准识图
            </button>
            <button
              className={`chip ${engine === 'OFFLINE_RED_INK' ? 'selected' : ''}`}
              onClick={() => setEngine('OFFLINE_RED_INK')}
            >
              离线红笔圈词
            </button>
          </div>

          {engine === 'AI_VISION' ? (
            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontSize: 12, color: 'var(--text-secondary)' }}>
                <span>{aiApiKey.trim() ? `当前模型：${aiModel}` : '未配置 API Key，推荐智谱免费版'}</span>
                <button className="btn btn-ghost" style={{ fontSize: 12, padding: '2px 6px' }} onClick={() => setShowAiConfig((v) => !v)}>
                  {showAiConfig ? '收起配置' : '配置 Key'}
                </button>
              </div>
              {showAiConfig && (
                <div style={{ marginTop: 10, paddingTop: 10, borderTop: '1px solid var(--border)', display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div className="chip-row">
                    {AI_VISION_PRESETS.map((p) => (
                      <button
                        key={p.id}
                        className={`chip ${aiPreset === p.id ? 'selected' : ''}`}
                        style={{ padding: '4px 9px', fontSize: 11 }}
                        onClick={() => {
                          setAiPreset(p.id);
                          if (p.baseUrl) setAiBaseUrl(p.baseUrl);
                          if (p.defaultModel) setAiModel(p.defaultModel);
                        }}
                      >
                        {p.label}
                      </button>
                    ))}
                  </div>
                  <input className="input" placeholder="API Base URL" value={aiBaseUrl} onChange={(e) => setAiBaseUrl(e.target.value)} />
                  <input className="input" placeholder="视觉模型名称" value={aiModel} onChange={(e) => setAiModel(e.target.value)} />
                  <input className="input" type="password" placeholder="API Key（仅存本机）" value={aiApiKey} onChange={(e) => setAiApiKey(e.target.value)} />
                  <button
                    className="btn btn-primary"
                    style={{ alignSelf: 'flex-end', padding: '6px 14px', fontSize: 12 }}
                    onClick={() => {
                      onUpdateSettings({
                        aiProviderPreset: aiPreset,
                        aiBaseUrl: aiBaseUrl.trim(),
                        aiModel: aiModel.trim(),
                        aiApiKey: aiApiKey.trim(),
                      });
                      setShowAiConfig(false);
                      onToast('AI 识图配置已保存');
                    }}
                  >
                    保存配置
                  </button>
                </div>
              )}
            </div>
          ) : (
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                仅提取红笔标记（手写 / 画圈 / 下划线），命中后自动匹配已有词卡并联网补全释义。
              </div>
              <label className="switch">
                <input type="checkbox" checked={redInkOnly} onChange={(e) => setRedInkOnly(e.target.checked)} />
                <span className="switch-slider" />
              </label>
            </div>
          )}
        </div>

        {/* Dropzone / Preview */}
        <div className="card" style={{ padding: 16 }}>
          <div
            className={`dropzone ${dragging ? 'dragging' : ''}`}
            style={{ padding: imageDataUrl ? 12 : 28 }}
            onClick={handlePickImage}
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragging(false);
              const f = e.dataTransfer.files?.[0];
              if (f) loadFile(f);
            }}
          >
            {imageDataUrl ? (
              <img
                src={imageDataUrl}
                alt="待识别图片预览"
                style={{ width: '100%', maxHeight: 240, objectFit: 'contain', borderRadius: 10, display: 'block' }}
              />
            ) : (
              <div>
                <Upload size={26} color="var(--primary)" style={{ marginBottom: 8 }} />
                <div style={{ fontSize: 14, fontWeight: 600 }}>点击选择图片 / 拖入试卷照片</div>
                <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 4 }}>
                  也可截图后直接按 <span className="kbd-hint">Ctrl</span> + <span className="kbd-hint">V</span> 粘贴
                </div>
              </div>
            )}
          </div>

          <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
            <button className="btn btn-outline" style={{ flex: '0 0 auto' }} onClick={handlePickImage}>
              <Camera size={15} />
              换图
            </button>
            <button className="btn btn-outline" style={{ flex: '0 0 auto' }} disabled={!imageDataUrl} onClick={handleRotate}>
              <RotateCw size={15} />
              旋转
            </button>
            <button
              className="btn btn-primary"
              style={{ flex: 1 }}
              disabled={!imageDataUrl || analyzing || enriching}
              onClick={handleAnalyze}
            >
              {analyzing ? '识别中…' : enriching ? '自动补全释义…' : '开始提取错词'}
            </button>
          </div>

          {errorMsg && (
            <div style={{ fontSize: 12, color: 'var(--mistake)', marginTop: 10 }}>{errorMsg}</div>
          )}
        </div>
      </div>

      {/* Right panel: categorized results & smart import */}
      <div className="split-right">
        {candidates.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '110px 24px', color: 'var(--text-secondary)' }}>
            <Sparkles size={40} color="var(--primary)" style={{ marginBottom: 12, opacity: 0.7 }} />
            <h3 style={{ color: 'var(--text)', marginBottom: 6 }}>上传或粘贴试卷照片即可开始</h3>
            <p style={{ fontSize: 13, maxWidth: 440, margin: '0 auto' }}>
              会自动把「红笔手写」「红笔画圈」「红笔下划线」分开，支持一键只选一种导入，并自动匹配已有词卡、免费补全释义与音标。
            </p>
          </div>
        ) : (
          <div style={{ maxWidth: 800, display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
              <h3 style={{ fontSize: 18, fontWeight: 600 }}>
                提取结果（已选 {selectedCount} / {candidates.length}）
              </h3>
              <button
                className="btn btn-ghost"
                style={{ fontSize: 12 }}
                disabled={enriching}
                onClick={() => runOnlineEnrich(candidates)}
              >
                {enriching ? '正在自动补全释义…' : '自动补全释义'}
              </button>
            </div>

            {/* Category filter tabs */}
            <div className="chip-row">
              <button className={`chip ${filterCat === 'ALL' ? 'selected' : ''}`} onClick={() => setFilterCat('ALL')}>
                全部 ({candidates.length})
              </button>
              {presentCategories.map((cat) => (
                <button
                  key={cat}
                  className={`chip ${filterCat === cat ? 'selected' : ''}`}
                  onClick={() => setFilterCat(cat)}
                >
                  {SOURCE_CATEGORY_LABELS[cat]} ({categoryCounts[cat]})
                </button>
              ))}
            </div>

            {/* One-tap single-category selection bar */}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 4 }}>
              <button className="btn btn-ghost" style={{ fontSize: 12, padding: '3px 8px' }} onClick={() => setCandidates((cs) => cs.map((c) => ({ ...c, selected: true })))}>
                全选
              </button>
              {presentCategories.map((cat) => (
                <button
                  key={`only_${cat}`}
                  className="btn btn-ghost"
                  style={{ fontSize: 12, padding: '3px 8px', color: 'var(--primary)' }}
                  onClick={() => selectOnlyCategory(cat)}
                >
                  仅选{SOURCE_CATEGORY_LABELS[cat]}
                </button>
              ))}
              <button className="btn btn-ghost" style={{ fontSize: 12, padding: '3px 8px' }} onClick={() => setCandidates((cs) => cs.map((c) => ({ ...c, selected: false })))}>
                清空
              </button>
            </div>

            {/* Grouped word list */}
            <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              {visibleCategories.map((cat) => {
                const group = candidates
                  .map((item, idx) => ({ item, idx }))
                  .filter((e) => e.item.sourceCategory === cat);
                if (group.length === 0) return null;
                return (
                  <div key={cat} style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                      <span className={`tag ${categoryTagClass(cat)}`}>
                        {SOURCE_CATEGORY_LABELS[cat]} · {group.length}
                      </span>
                      <button
                        className="btn btn-ghost"
                        style={{ fontSize: 12, padding: '2px 8px' }}
                        onClick={() => selectOnlyCategory(cat)}
                      >
                        只导入此类
                      </button>
                    </div>
                    {group.map(({ item, idx }) => (
                      <div
                        key={`${item.word}_${idx}`}
                        className="card clickable"
                        style={{
                          padding: '11px 14px',
                          display: 'flex',
                          alignItems: 'center',
                          gap: 10,
                          background: item.selected ? 'color-mix(in srgb, var(--primary-container) 35%, var(--surface))' : undefined,
                        }}
                        onClick={() =>
                          setCandidates((cs) => cs.map((c, i) => (i === idx ? { ...c, selected: !c.selected } : c)))
                        }
                      >
                        <input
                          type="checkbox"
                          checked={item.selected}
                          onChange={(e) => {
                            e.stopPropagation();
                            setCandidates((cs) => cs.map((c, i) => (i === idx ? { ...c, selected: e.target.checked } : c)));
                          }}
                        />
                        <div style={{ flex: 1, minWidth: 0 }}>
                          <div style={{ display: 'flex', alignItems: 'center', gap: 6, flexWrap: 'wrap' }}>
                            <span style={{ fontWeight: 600, fontSize: 15 }}>{item.word}</span>
                            {item.matchedWordId !== null ? (
                              <span className="tag known">
                                {item.matchedWordbookName ? `已匹配：${item.matchedWordbookName}` : '已匹配词卡'}
                              </span>
                            ) : item.autoFilled ? (
                              <span className="tag primary">已自动补全</span>
                            ) : null}
                          </div>
                          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginTop: 2 }}>
                            {item.partOfSpeech ? `${item.partOfSpeech} ` : ''}
                            {item.meaning || '暂未查到释义（可点「自动补全释义」或手动编辑）'}
                          </div>
                        </div>
                        <button
                          className="btn-icon"
                          title="发音"
                          onClick={(e) => {
                            e.stopPropagation();
                            onPronounce(item.word);
                          }}
                        >
                          <Volume2 size={16} color="var(--primary)" />
                        </button>
                        <button
                          className="btn-icon"
                          title="编辑"
                          onClick={(e) => {
                            e.stopPropagation();
                            setEditingIdx(idx);
                            setEditWord(item.word);
                            setEditMeaning(item.meaning);
                          }}
                        >
                          <Pencil size={15} />
                        </button>
                      </div>
                    ))}
                  </div>
                );
              })}
            </div>

            {/* Save target card */}
            <div className="card" style={{ padding: 18 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
                <div>
                  <div style={{ fontSize: 13, fontWeight: 600 }}>智能匹配已有词卡（推荐）</div>
                  <div style={{ fontSize: 11, color: 'var(--text-secondary)' }}>
                    本地词库已有的词直接关联原词卡不重复创建；仅未收录的新词存入下方词库。
                  </div>
                </div>
                <label className="switch">
                  <input type="checkbox" checked={smartMatchExisting} onChange={(e) => setSmartMatchExisting(e.target.checked)} />
                  <span className="switch-slider" />
                </label>
              </div>

              {(!smartMatchExisting || unmatchedSelectedCount > 0) && (
                <>
                  <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 6 }}>
                    {smartMatchExisting ? `未收录新词（${unmatchedSelectedCount} 词）保存到：` : '全部选中词保存到：'}
                  </div>
                  <div className="chip-row" style={{ marginBottom: 10 }}>
                    <button className={`chip ${mergeBookId === null ? 'selected' : ''}`} onClick={() => setMergeBookId(null)}>
                      新建词库
                    </button>
                    {wordbooks.map((wb) => (
                      <button key={wb.id} className={`chip ${mergeBookId === wb.id ? 'selected' : ''}`} onClick={() => setMergeBookId(wb.id)}>
                        {wb.name}
                      </button>
                    ))}
                  </div>

                  {mergeBookId === null && (
                    <div style={{ display: 'grid', gridTemplateColumns: '1fr auto', gap: 10, marginBottom: 12, alignItems: 'center' }}>
                      <input className="input" placeholder="新词库名称" value={targetBookName} onChange={(e) => setTargetBookName(e.target.value)} />
                      <select className="input" value={category} onChange={(e) => setCategory(e.target.value as WordbookCategory)}>
                        {ALL_CATEGORIES.map((c) => (
                          <option key={c} value={c}>{CATEGORY_LABELS[c]}</option>
                        ))}
                      </select>
                    </div>
                  )}
                </>
              )}

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
                <div>
                  <div style={{ fontSize: 13 }}>同时加入「{activeProfile.name}」的错题本</div>
                  <div style={{ fontSize: 11, color: 'var(--text-secondary)' }}>仅记录到当前学生档案，方便立即重练巩固</div>
                </div>
                <label className="switch">
                  <input type="checkbox" checked={addToMistakeBook} onChange={(e) => setAddToMistakeBook(e.target.checked)} />
                  <span className="switch-slider" />
                </label>
              </div>

              <button
                className="btn btn-primary"
                style={{ width: '100%', height: 46 }}
                disabled={selectedCount === 0}
                onClick={() => {
                  const commitItems: PhotoScanCommitItem[] = selectedCandidates.map((c) => ({
                    candidate: {
                      word: c.word,
                      phonetic: c.phonetic,
                      partOfSpeech: c.partOfSpeech,
                      meaning: c.meaning,
                      exampleEn: c.exampleEn,
                      exampleZh: c.exampleZh,
                    },
                    matchedWordId: c.matchedWordId,
                  }));
                  onCommit(commitItems, targetBookName, category, mergeBookId, smartMatchExisting, addToMistakeBook);
                }}
              >
                <Check size={16} />
                确认导入（{selectedCount} 词）
              </button>
            </div>
          </div>
        )}
      </div>

      {editingIdx !== null && candidates[editingIdx] && (
        <div className="modal-backdrop" onClick={() => setEditingIdx(null)}>
          <div className="modal-card" style={{ maxWidth: 400 }} onClick={(e) => e.stopPropagation()}>
            <h4 style={{ fontSize: 16, fontWeight: 600, marginBottom: 10 }}>编辑识别词条</h4>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
              <input className="input" placeholder="单词" value={editWord} onChange={(e) => setEditWord(e.target.value)} autoFocus />
              <input className="input" placeholder="中文释义" value={editMeaning} onChange={(e) => setEditMeaning(e.target.value)} />
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 16 }}>
              <button className="btn btn-outline" onClick={() => setEditingIdx(null)}>取消</button>
              <button
                className="btn btn-primary"
                disabled={!editWord.trim()}
                onClick={() => {
                  setCandidates((cs) =>
                    cs.map((c, i) => (i === editingIdx ? { ...c, word: editWord.trim(), meaning: editMeaning.trim() } : c)),
                  );
                  setEditingIdx(null);
                }}
              >
                保存
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
