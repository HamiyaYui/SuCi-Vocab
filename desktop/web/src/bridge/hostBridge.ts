import { createEmptyAppState, normalizeAppState } from '../domain/store';
import { AppDatabaseState, TtsAccent } from '../domain/types';

export interface HostImportPayload {
  canceled?: boolean;
  fileName?: string;
  kind?: 'text' | 'tabular';
  format?: 'XLSX' | 'ANKI_APKG';
  text?: string;
  charset?: string;
  rows?: string[][];
  warnings?: string[];
  error?: string;
}

export type UpdateCheckResponse =
  | { status: 'upToDate'; currentVersion: string }
  | { status: 'updateAvailable'; latestVersion: string; title: string; releaseNotes: string; releaseUrl: string; apkDownloadUrl?: string | null }
  | { status: 'noReleaseYet'; releasesUrl: string }
  | { status: 'error'; message: string };

interface PendingCall {
  resolve: (value: unknown) => void;
  reject: (err: Error) => void;
}

declare global {
  interface Window {
    chrome?: {
      webview?: {
        postMessage: (msg: string) => void;
        addEventListener: (type: 'message', listener: (ev: { data: unknown }) => void) => void;
      };
    };
  }
}

const isWebViewHost = typeof window !== 'undefined' && !!window.chrome?.webview;
const pending = new Map<string, PendingCall>();
let seq = 1;
let listenerBound = false;
let activeAudio: HTMLAudioElement | null = null;

function ensureListener() {
  if (listenerBound || !isWebViewHost) return;
  listenerBound = true;
  window.chrome!.webview!.addEventListener('message', (event) => {
    try {
      const data = typeof event.data === 'string' ? JSON.parse(event.data) : event.data;
      if (!data || typeof data !== 'object') return;
      const msg = data as { id?: string; ok?: boolean; result?: unknown; error?: string };
      if (!msg.id) return;
      const entry = pending.get(msg.id);
      if (!entry) return;
      pending.delete(msg.id);
      if (msg.ok) entry.resolve(msg.result);
      else entry.reject(new Error(msg.error || '操作失败'));
    } catch {
      // Ignore malformed message
    }
  });
}

function invokeHost<T>(method: string, params: Record<string, unknown> = {}): Promise<T> {
  ensureListener();
  return new Promise<T>((resolve, reject) => {
    const id = `rpc_${seq++}`;
    pending.set(id, { resolve: resolve as (v: unknown) => void, reject });
    window.chrome!.webview!.postMessage(JSON.stringify({ id, method, params }));
  });
}

function speakWithBrowserTts(word: string, accent: TtsAccent): Promise<void> {
  return new Promise((resolve, reject) => {
    if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
      reject(new Error('未能播放发音：请检查网络或确认系统语音引擎可用'));
      return;
    }
    try {
      window.speechSynthesis.cancel();
      const utter = new SpeechSynthesisUtterance(word);
      utter.lang = accent === 'UK' ? 'en-GB' : 'en-US';
      utter.rate = 0.92;
      utter.onend = () => resolve();
      utter.onerror = () => reject(new Error('未能播放发音：请检查系统音量或语音包'));
      window.speechSynthesis.speak(utter);
    } catch {
      reject(new Error('未能播放发音：请检查系统音量或语音包'));
    }
  });
}

const LOCAL_STORAGE_KEY = 'suci_vocab_state_v1';

export const hostBridge = {
  isDesktopHost: isWebViewHost,

  async loadAppState(): Promise<AppDatabaseState> {
    if (isWebViewHost) {
      const loaded = await invokeHost<unknown>('loadAppState');
      return normalizeAppState(loaded);
    }
    const raw = localStorage.getItem(LOCAL_STORAGE_KEY);
    if (raw) {
      try {
        return normalizeAppState(JSON.parse(raw));
      } catch {
        // Reset corrupt state
      }
    }
    return createEmptyAppState();
  },

  async saveAppState(state: AppDatabaseState): Promise<void> {
    if (isWebViewHost) {
      await invokeHost('saveAppState', { state });
      return;
    }
    localStorage.setItem(LOCAL_STORAGE_KEY, JSON.stringify(state));
  },

  async playPronunciation(word: string, accent: TtsAccent, preferOnline: boolean): Promise<void> {
    const clean = word.trim();
    if (!clean) return;
    if (activeAudio) {
      try {
        activeAudio.pause();
        activeAudio.src = '';
      } catch {
        // Ignore
      }
      activeAudio = null;
    }
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      try {
        window.speechSynthesis.cancel();
      } catch {
        // Ignore
      }
    }

    if (isWebViewHost) {
      const resp = await invokeHost<{ audioUrl?: string; fallbackTts?: boolean }>('playPronunciation', {
        word: clean,
        accent,
        preferOnline,
      });
      if (resp.audioUrl) {
        try {
          const audio = new Audio(resp.audioUrl);
          activeAudio = audio;
          await audio.play();
          return;
        } catch {
          // Fall back to system speech synthesis
        }
      }
      await speakWithBrowserTts(clean, accent);
      return;
    }

    if (preferOnline) {
      const type = accent === 'UK' ? 1 : 2;
      const url = `https://dict.youdao.com/dictvoice?audio=${encodeURIComponent(clean)}&type=${type}`;
      try {
        const audio = new Audio(url);
        activeAudio = audio;
        await audio.play();
        return;
      } catch {
        // Fallback to browser TTS
      }
    }
    await speakWithBrowserTts(clean, accent);
  },

  async pickImportFile(): Promise<HostImportPayload> {
    if (isWebViewHost) {
      return invokeHost<HostImportPayload>('pickImportFile');
    }
    return { canceled: true };
  },

  async parseDroppedFile(fileName: string, base64Data: string): Promise<HostImportPayload> {
    if (isWebViewHost) {
      return invokeHost<HostImportPayload>('parseDroppedFile', { fileName, base64Data });
    }
    return { error: '浏览器预览模式不支持解析二进制文件' };
  },

  async saveCsvFile(defaultFileName: string, content: string): Promise<boolean> {
    if (isWebViewHost) {
      const res = await invokeHost<{ saved: boolean }>('saveCsvFile', { defaultFileName, content });
      return !!res.saved;
    }
    const blob = new Blob([content], { type: 'text/csv;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = defaultFileName;
    a.click();
    URL.revokeObjectURL(a.href);
    return true;
  },

  async checkUpdate(currentVersion: string): Promise<UpdateCheckResponse> {
    if (isWebViewHost) {
      return invokeHost<UpdateCheckResponse>('checkUpdate', { currentVersion });
    }
    return { status: 'error', message: '请在桌面客户端内检查更新' };
  },

  async openExternalUrl(url: string): Promise<void> {
    if (isWebViewHost) {
      await invokeHost('openExternalUrl', { url });
      return;
    }
    window.open(url, '_blank', 'noopener');
  },

  async setWindowTheme(isDark: boolean): Promise<void> {
    if (isWebViewHost) {
      await invokeHost('setWindowTheme', { isDark });
    }
  },

  async pickImageFile(): Promise<{ canceled: boolean; fileName?: string; mimeType?: string; dataUrl?: string }> {
    if (isWebViewHost) {
      return invokeHost('pickImageFile');
    }
    return { canceled: true };
  },

  async analyzePhotoAi(params: {
    imageBase64: string;
    mimeType: string;
    baseUrl: string;
    model: string;
    apiKey: string;
  }): Promise<{ rawContent: string }> {
    if (isWebViewHost) {
      return invokeHost('analyzePhotoAi', params);
    }
    throw new Error('请在桌面客户端内使用 AI 识图');
  },

  async analyzePhotoOffline(params: {
    imageBase64: string;
    redInkOnly: boolean;
  }): Promise<{ words: { word: string; sourceTag: string }[] }> {
    if (isWebViewHost) {
      return invokeHost('analyzePhotoOffline', params);
    }
    throw new Error('请在桌面客户端内使用离线红笔圈词');
  },

  async lookupDictionaryBatch(words: string[]): Promise<{
    entries: Record<string, { phonetic: string; partOfSpeech: string; meaning: string; exampleEn: string; exampleZh: string }>;
  }> {
    if (isWebViewHost) {
      return invokeHost('lookupDictionaryBatch', { words });
    }
    return { entries: {} };
  },
};
