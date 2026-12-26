import { ExternalLink, PlayCircle, User } from 'lucide-react';
import { useState } from 'react';
import { UpdateCheckResponse, hostBridge } from '../bridge/hostBridge';
import { AI_VISION_PRESETS } from '../domain/photoScan';
import {
  ACCENT_LABELS,
  ALL_STUDY_MODES,
  AppMetadata,
  ProfileSummary,
  STUDY_MODE_LABELS,
  THEME_LABELS,
  ThemeMode,
  TtsAccent,
  UserSettings,
} from '../domain/types';

interface SettingsViewProps {
  settings: UserSettings;
  profiles: ProfileSummary[];
  activeProfileId: number;
  onSwitchProfile: (profileId: number) => void;
  onOpenProfiles: () => void;
  onUpdateSettings: (patch: Partial<UserSettings>) => void;
  onPronounce: (word: string) => void;
  onToast: (msg: string) => void;
}

export function SettingsView({
  settings,
  profiles,
  activeProfileId,
  onSwitchProfile,
  onOpenProfiles,
  onUpdateSettings,
  onPronounce,
  onToast,
}: SettingsViewProps) {
  const activeProfile = profiles.find((p) => p.id === activeProfileId) ?? profiles[0];
  const [aiPreset, setAiPreset] = useState(settings.aiProviderPreset ?? 'ZHIPU');
  const [aiBaseUrl, setAiBaseUrl] = useState(settings.aiBaseUrl ?? 'https://open.bigmodel.cn/api/paas/v4');
  const [aiModel, setAiModel] = useState(settings.aiModel ?? 'glm-4v-flash');
  const [aiApiKey, setAiApiKey] = useState(settings.aiApiKey ?? '');
  const [checking, setChecking] = useState(false);
  const [updateModal, setUpdateModal] = useState<Extract<UpdateCheckResponse, { status: 'updateAvailable' }> | null>(null);

  const handleCheckUpdate = async () => {
    if (checking) return;
    setChecking(true);
    try {
      const res = await hostBridge.checkUpdate(AppMetadata.APP_VERSION);
      if (res.status === 'updateAvailable') setUpdateModal(res);
      else if (res.status === 'upToDate') onToast(`当前已是最新版本（v${res.currentVersion}）`);
      else if (res.status === 'noReleaseYet') onToast('暂无已发布的新版本');
      else onToast(res.message);
    } finally {
      setChecking(false);
    }
  };

  return (
    <div className="page-container page-fade" style={{ maxWidth: 680 }}>
      <h2 className="page-title" style={{ marginBottom: 20 }}>设置</h2>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
        {/* Multi-user / Student Profiles */}
        <div className="card">
          <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 4 }}>多用户 / 学生档案管理</h3>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 12 }}>
            当前：{activeProfile?.name ?? '默认用户'}（共 {profiles.length} 人）· 所有学生共享词库，进度与错题本完全独立
          </div>
          <div className="chip-row" style={{ marginBottom: 12 }}>
            {profiles.map((p) => (
              <button
                key={p.id}
                className={`chip ${p.id === activeProfileId ? 'selected' : ''}`}
                onClick={() => p.id !== activeProfileId && onSwitchProfile(p.id)}
              >
                {p.name}
              </button>
            ))}
          </div>
          <button className="btn btn-outline" onClick={onOpenProfiles}>
            管理档案 / 新建学生
          </button>
        </div>

        {/* Study plan */}
        <div className="card">
          <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 14 }}>学习计划</h3>

          <div style={{ fontSize: 13, marginBottom: 6 }}>每日新词目标</div>
          <div className="chip-row" style={{ marginBottom: 14 }}>
            {[10, 20, 30, 50].map((n) => (
              <button
                key={n}
                className={`chip ${settings.dailyNewTarget === n ? 'selected' : ''}`}
                onClick={() => onUpdateSettings({ dailyNewTarget: n })}
              >
                {n} 词
              </button>
            ))}
          </div>

          <div className="divider" />

          <div style={{ fontSize: 13, marginBottom: 6 }}>复习巩固默认题型</div>
          <div className="chip-row" style={{ marginBottom: 14 }}>
            {ALL_STUDY_MODES.map((m) => (
              <button
                key={m}
                className={`chip ${settings.defaultStudyMode === m ? 'selected' : ''}`}
                onClick={() => onUpdateSettings({ defaultStudyMode: m })}
              >
                {STUDY_MODE_LABELS[m]}
              </button>
            ))}
          </div>

          <div className="divider" />

          <div style={{ fontSize: 13 }}>错题攻克连对次数</div>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 8 }}>
            连续答对指定次数后，自动从错题本移出
          </div>
          <div className="chip-row">
            {[2, 3, 5].map((n) => (
              <button
                key={n}
                className={`chip ${settings.mistakeGraduationStreak === n ? 'selected' : ''}`}
                onClick={() => onUpdateSettings({ mistakeGraduationStreak: n })}
              >
                连对 {n} 次
              </button>
            ))}
          </div>
        </div>

        {/* AI Vision Photo Scan Config */}
        <div className="card">
          <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 4 }}>识图提词 · AI 视觉模型配置</h3>
          <div style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 12 }}>
            API Key 仅保存在本地设备。配置后可精准识别红笔手写笔记与圈画错词；未配置时也可随时使用「离线红笔圈词」。
          </div>
          <div className="chip-row" style={{ marginBottom: 10 }}>
            {AI_VISION_PRESETS.map((p) => (
              <button
                key={p.id}
                className={`chip ${aiPreset === p.id ? 'selected' : ''}`}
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
          <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: 10 }}>
            <input className="input" placeholder="API Base URL" value={aiBaseUrl} onChange={(e) => setAiBaseUrl(e.target.value)} />
            <input className="input" placeholder="视觉模型名称" value={aiModel} onChange={(e) => setAiModel(e.target.value)} />
            <input className="input" type="password" placeholder="API Key（仅存本机）" value={aiApiKey} onChange={(e) => setAiApiKey(e.target.value)} />
          </div>
          <button
            className="btn btn-primary"
            onClick={() => {
              onUpdateSettings({
                aiProviderPreset: aiPreset,
                aiBaseUrl: aiBaseUrl.trim(),
                aiModel: aiModel.trim(),
                aiApiKey: aiApiKey.trim(),
              });
              onToast('AI 视觉模型配置已保存');
            }}
          >
            保存 AI 配置
          </button>
        </div>

        {/* Pronunciation & display */}
        <div className="card">
          <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 14 }}>发音与展示</h3>

          <SwitchRow
            title="切换单词时自动发音"
            subtitle="新学、卡片与测验模式下自动朗读当前单词"
            checked={settings.autoPronounce}
            onChange={(checked) => onUpdateSettings({ autoPronounce: checked })}
          />

          <div className="divider" />

          <SwitchRow
            title="在线真人发音（自动缓存）"
            subtitle="优先使用词典真人 MP3 并缓存至本地离线复用；无网络时自动回退系统 TTS"
            checked={settings.preferOnlineAudio}
            onChange={(checked) => onUpdateSettings({ preferOnlineAudio: checked })}
          />

          <div className="divider" />

          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
            <span style={{ fontSize: 13 }}>发音口音</span>
            <button className="btn btn-outline" style={{ padding: '6px 12px', fontSize: 12 }} onClick={() => onPronounce('pronunciation')}>
              测试发音
            </button>
          </div>
          <div className="chip-row" style={{ marginBottom: 14 }}>
            {(['US', 'UK'] as TtsAccent[]).map((a) => (
              <button key={a} className={`chip ${settings.ttsAccent === a ? 'selected' : ''}`} onClick={() => onUpdateSettings({ ttsAccent: a })}>
                {ACCENT_LABELS[a]}
              </button>
            ))}
          </div>

          <div className="divider" />

          <SwitchRow
            title="卡片正面显示音标"
            subtitle="关闭后可更专注于拼写与词形识别"
            checked={settings.showPhoneticOnFront}
            onChange={(checked) => onUpdateSettings({ showPhoneticOnFront: checked })}
          />
        </div>

        {/* Theme */}
        <div className="card">
          <h3 style={{ fontSize: 16, fontWeight: 600, marginBottom: 10 }}>外观主题</h3>
          <div className="chip-row">
            {(['SYSTEM', 'LIGHT', 'DARK'] as ThemeMode[]).map((t) => (
              <button key={t} className={`chip ${settings.themeMode === t ? 'selected' : ''}`} onClick={() => onUpdateSettings({ themeMode: t })}>
                {THEME_LABELS[t]}
              </button>
            ))}
          </div>
        </div>

        {/* About */}
        <div className="card">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
            <h3 style={{ fontSize: 16, fontWeight: 600 }}>关于素词</h3>
            <span className="tag primary">v{AppMetadata.APP_VERSION}</span>
          </div>
          <p style={{ fontSize: 12, color: 'var(--text-secondary)', marginBottom: 6 }}>
            素词是一款面向初中、高中及四六级学习者的简约离线背词应用，支持手机、平板与 Windows PC 单文件便携运行。数据全部安全保存于本地设备，无广告、无干扰。
          </p>
          <p style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
            新学模式直接展示释义与例句；复习巩固默认采用选义、拼词、拼写与卡片自测智能混合。独立「连连看」栏目适合轻松配对记忆。
          </p>

          <div className="divider" />

          <div style={{ fontSize: 14, fontWeight: 600, marginBottom: 8 }}>
            开发者：{AppMetadata.DEVELOPER_NAME}
          </div>

          <button className="link-row" onClick={() => hostBridge.openExternalUrl(AppMetadata.BILIBILI_URL)}>
            <PlayCircle size={18} color="var(--primary)" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: 14 }}>开发者主页</div>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{AppMetadata.DEVELOPER_BILIBILI_NAME}</div>
            </div>
            <ExternalLink size={15} color="var(--text-secondary)" />
          </button>

          <button className="link-row" onClick={() => hostBridge.openExternalUrl(AppMetadata.GITHUB_PROFILE_URL)}>
            <User size={18} color="var(--primary)" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: 14 }}>开发者 GitHub</div>
              <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{AppMetadata.DEVELOPER_GITHUB_NAME}</div>
            </div>
            <ExternalLink size={15} color="var(--text-secondary)" />
          </button>

          <div style={{ display: 'flex', gap: 10, marginTop: 14 }}>
            <button className="btn btn-primary" disabled={checking} onClick={handleCheckUpdate}>
              {checking ? '检查中…' : '检查更新'}
            </button>
            <button className="btn btn-outline" onClick={() => hostBridge.openExternalUrl(AppMetadata.PROJECT_URL)}>
              项目地址
            </button>
          </div>
        </div>
      </div>

      {updateModal && (
        <div className="modal-backdrop" onClick={() => setUpdateModal(null)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h3 style={{ fontSize: 18, fontWeight: 600, marginBottom: 6 }}>
              发现新版本 v{updateModal.latestVersion}
            </h3>
            <div style={{ fontSize: 13, fontWeight: 600, marginBottom: 8 }}>{updateModal.title}</div>
            <div style={{ fontSize: 12, color: 'var(--text-secondary)', whiteSpace: 'pre-wrap', maxHeight: 220, overflowY: 'auto' }}>
              {updateModal.releaseNotes}
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 18 }}>
              <button className="btn btn-outline" onClick={() => setUpdateModal(null)}>稍后再说</button>
              <button
                className="btn btn-primary"
                onClick={() => {
                  const url = updateModal.releaseUrl;
                  setUpdateModal(null);
                  hostBridge.openExternalUrl(url);
                }}
              >
                前往下载
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function SwitchRow({
  title,
  subtitle,
  checked,
  onChange,
}: {
  title: string;
  subtitle: string;
  checked: boolean;
  onChange: (val: boolean) => void;
}) {
  return (
    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 14 }}>
      <div>
        <div style={{ fontSize: 13 }}>{title}</div>
        <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>{subtitle}</div>
      </div>
      <label className="switch">
        <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
        <span className="switch-slider" />
      </label>
    </div>
  );
}
