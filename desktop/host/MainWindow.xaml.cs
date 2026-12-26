using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media;
using Microsoft.Web.WebView2.Core;
using SuCiVocab.Desktop.Services;

namespace SuCiVocab.Desktop;

public partial class MainWindow : Window
{
    private const int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    private const int DWMWA_CAPTION_COLOR = 35;

    [DllImport("dwmapi.dll", PreserveSig = true)]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attr, ref int attrValue, int attrSize);

    private readonly DataStoreService _dataStore = new();
    private readonly AudioService _audioService;
    private readonly FileImportService _importService = new();
    private readonly PhotoScanService _photoScanService = new();
    private readonly UpdateService _updateService = new();

    private byte[] _indexHtmlBytes = [];

    public MainWindow()
    {
        InitializeComponent();
        _audioService = new AudioService(_dataStore.AppDataDir);
        LoadEmbeddedIndexHtml();
        Loaded += OnLoaded;
    }

    private void LoadEmbeddedIndexHtml()
    {
        var asm = Assembly.GetExecutingAssembly();
        using var stream = asm.GetManifestResourceStream("SuCiVocab.Web.index.html")
            ?? throw new InvalidOperationException("Embedded web UI resource missing.");
        using var ms = new MemoryStream();
        stream.CopyTo(ms);
        _indexHtmlBytes = ms.ToArray();
    }

    private async void OnLoaded(object sender, RoutedEventArgs e)
    {
        try
        {
            var userDataDir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "SuCiVocab",
                "WebView2");
            Directory.CreateDirectory(userDataDir);

            var env = await CoreWebView2Environment.CreateAsync(null, userDataDir);
            await WebView.EnsureCoreWebView2Async(env);

            var core = WebView.CoreWebView2;
            core.Settings.IsStatusBarEnabled = false;
            core.Settings.AreDevToolsEnabled = false;
            core.Settings.AreDefaultContextMenusEnabled = false;
            core.Settings.IsZoomControlEnabled = false;

            // Pre-seed built-in wordbooks immediately on launch
            _ = _dataStore.LoadOrSeedState();

            // Serve cached pronunciation MP3 files from AppData via virtual host
            core.SetVirtualHostNameToFolderMapping(
                "audio.suci.local",
                _audioService.CacheDir,
                CoreWebView2HostResourceAccessKind.Allow);

            // Serve single-file React UI directly from embedded assembly memory
            core.AddWebResourceRequestedFilter("https://app.suci.local/*", CoreWebView2WebResourceContext.Document);
            core.WebResourceRequested += (_, args) =>
            {
                if (args.Request.Uri.StartsWith("https://app.suci.local/", StringComparison.OrdinalIgnoreCase))
                {
                    var ms = new MemoryStream(_indexHtmlBytes, writable: false);
                    args.Response = core.Environment.CreateWebResourceResponse(
                        ms,
                        200,
                        "OK",
                        "Content-Type: text/html; charset=utf-8");
                }
            };

            core.WebMessageReceived += OnWebMessageReceived;
            core.Navigate("https://app.suci.local/index.html");
        }
        catch (Exception ex)
        {
            MessageBox.Show(
                $"未能初始化内置浏览组件（WebView2 Runtime）。\n请确认系统已安装 Microsoft Edge WebView2 运行时。\n\n详细信息：{ex.Message}",
                "素词启动提示",
                MessageBoxButton.OK,
                MessageBoxImage.Warning);
            Close();
        }
    }

    private async void OnWebMessageReceived(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        string? reqId = null;
        try
        {
            var raw = e.TryGetWebMessageAsString();
            var req = JsonNode.Parse(raw)?.AsObject();
            if (req is null) return;

            reqId = req["id"]?.GetValue<string>();
            var method = req["method"]?.GetValue<string>();
            var paramObj = req["params"] as JsonObject ?? [];

            JsonNode? result = method switch
            {
                "loadAppState" => _dataStore.LoadOrSeedState(),
                "saveAppState" => HandleSaveState(paramObj),
                "playPronunciation" => await HandlePronunciationAsync(paramObj),
                "pickImportFile" => _importService.PickAndParseFile(),
                "parseDroppedFile" => HandleDroppedFile(paramObj),
                "saveCsvFile" => HandleSaveCsv(paramObj),
                "pickImageFile" => _photoScanService.PickImageFile(),
                "analyzePhotoAi" => await HandleAnalyzePhotoAiAsync(paramObj),
                "analyzePhotoOffline" => await HandleAnalyzePhotoOfflineAsync(paramObj),
                "lookupDictionaryBatch" => await HandleLookupDictionaryBatchAsync(paramObj),
                "checkUpdate" => await _updateService.CheckLatestAsync(paramObj["currentVersion"]?.GetValue<string>() ?? "1.4.0"),
                "openExternalUrl" => HandleOpenExternalUrl(paramObj),
                "setWindowTheme" => HandleSetTheme(paramObj),
                _ => throw new InvalidOperationException($"Unknown RPC method: {method}"),
            };

            if (reqId is not null)
                SendResponse(reqId, true, result, null);
        }
        catch (Exception ex)
        {
            if (reqId is not null)
                SendResponse(reqId, false, null, ex.Message);
        }
    }

    private JsonNode HandleSaveState(JsonObject p)
    {
        if (p["state"] is JsonObject stateObj)
            _dataStore.SaveState(stateObj);
        return new JsonObject { ["saved"] = true };
    }

    private async Task<JsonNode> HandlePronunciationAsync(JsonObject p)
    {
        var word = p["word"]?.GetValue<string>() ?? "";
        var accent = p["accent"]?.GetValue<string>() ?? "US";
        var preferOnline = p["preferOnline"]?.GetValue<bool>() ?? true;
        var audioUrl = await _audioService.ResolveCachedOrDownloadAsync(word, accent, preferOnline);
        if (audioUrl is not null)
            return new JsonObject { ["audioUrl"] = audioUrl };
        return new JsonObject { ["fallbackTts"] = true };
    }

    private JsonNode HandleDroppedFile(JsonObject p)
    {
        var fileName = p["fileName"]?.GetValue<string>() ?? "dropped.txt";
        var base64 = p["base64Data"]?.GetValue<string>() ?? "";
        var bytes = Convert.FromBase64String(base64);
        return _importService.ParseBytes(fileName, bytes);
    }

    private JsonNode HandleSaveCsv(JsonObject p)
    {
        var name = p["defaultFileName"]?.GetValue<string>() ?? "export.csv";
        var content = p["content"]?.GetValue<string>() ?? "";
        var saved = _importService.SaveCsvFile(name, content);
        return new JsonObject { ["saved"] = saved };
    }

    private async Task<JsonNode> HandleAnalyzePhotoAiAsync(JsonObject p)
    {
        var imageBase64 = p["imageBase64"]?.GetValue<string>() ?? "";
        var mimeType = p["mimeType"]?.GetValue<string>() ?? "image/jpeg";
        var baseUrl = p["baseUrl"]?.GetValue<string>() ?? "";
        var model = p["model"]?.GetValue<string>() ?? "";
        var apiKey = p["apiKey"]?.GetValue<string>() ?? "";
        return await _photoScanService.AnalyzeWithAiVisionAsync(imageBase64, mimeType, baseUrl, model, apiKey);
    }

    private async Task<JsonNode> HandleAnalyzePhotoOfflineAsync(JsonObject p)
    {
        var imageBase64 = p["imageBase64"]?.GetValue<string>() ?? "";
        var redInkOnly = p["redInkOnly"]?.GetValue<bool>() ?? true;
        return await _photoScanService.AnalyzeOfflineRedInkAsync(imageBase64, redInkOnly);
    }

    private async Task<JsonNode> HandleLookupDictionaryBatchAsync(JsonObject p)
    {
        var list = new List<string>();
        if (p["words"] is JsonArray arr)
        {
            foreach (var n in arr)
            {
                var w = n?.GetValue<string>();
                if (!string.IsNullOrWhiteSpace(w)) list.Add(w);
            }
        }
        return await _photoScanService.LookupOnlineDictionaryBatchAsync(list);
    }

    private static JsonNode HandleOpenExternalUrl(JsonObject p)
    {
        var url = p["url"]?.GetValue<string>() ?? "";
        if (url.StartsWith("https://", StringComparison.OrdinalIgnoreCase) ||
            url.StartsWith("http://", StringComparison.OrdinalIgnoreCase))
        {
            Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
        }
        return new JsonObject { ["opened"] = true };
    }

    private JsonNode HandleSetTheme(JsonObject p)
    {
        var isDark = p["isDark"]?.GetValue<bool>() ?? false;
        Dispatcher.Invoke(() =>
        {
            var bgHex = isDark ? "#131614" : "#F7F6F2";
            var brush = (SolidColorBrush)new BrushConverter().ConvertFromString(bgHex)!;
            Background = brush;
            WebView.DefaultBackgroundColor = isDark
                ? System.Drawing.Color.FromArgb(255, 0x13, 0x16, 0x14)
                : System.Drawing.Color.FromArgb(255, 0xF7, 0xF6, 0xF2);

            var hwnd = new WindowInteropHelper(this).Handle;
            if (hwnd != IntPtr.Zero)
            {
                var darkVal = isDark ? 1 : 0;
                DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, ref darkVal, sizeof(int));
                // COLORREF is 0x00BBGGRR
                var captionColor = isDark ? 0x00141613 : 0x00F2F6F7;
                DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, ref captionColor, sizeof(int));
            }
        });
        return new JsonObject { ["ok"] = true };
    }

    private void SendResponse(string id, bool ok, JsonNode? result, string? error)
    {
        var payload = new JsonObject
        {
            ["id"] = id,
            ["ok"] = ok,
            ["result"] = result,
            ["error"] = error,
        };
        var json = payload.ToJsonString(new JsonSerializerOptions { WriteIndented = false });
        Dispatcher.Invoke(() => WebView.CoreWebView2?.PostWebMessageAsString(json));
    }
}
