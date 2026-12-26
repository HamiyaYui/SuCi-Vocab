using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace SuCiVocab.Desktop.Services;

public sealed class AudioService
{
    public string CacheDir { get; }
    private const int MinAudioBytes = 256;
    private readonly HttpClient _http;

    public AudioService(string appDataDir)
    {
        CacheDir = Path.Combine(appDataDir, "pronunciation_cache");
        Directory.CreateDirectory(CacheDir);
        _http = new HttpClient
        {
            Timeout = TimeSpan.FromSeconds(5),
        };
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("SuCiVocabDesktop/1.2.0");
    }

    public async Task<string?> ResolveCachedOrDownloadAsync(string word, string accent, bool preferOnline)
    {
        var clean = word.Trim();
        if (string.IsNullOrEmpty(clean)) return null;

        var fileName = BuildCacheFileName(clean, accent);
        var fullPath = Path.Combine(CacheDir, fileName);

        if (File.Exists(fullPath) && new FileInfo(fullPath).Length > MinAudioBytes)
        {
            return $"https://audio.suci.local/{fileName}";
        }

        if (!preferOnline) return null;

        var type = string.Equals(accent, "UK", StringComparison.OrdinalIgnoreCase) ? 1 : 2;
        var url = $"https://dict.youdao.com/dictvoice?audio={Uri.EscapeDataString(clean)}&type={type}";
        var tmpPath = fullPath + $".{Guid.NewGuid():N}.tmp";

        try
        {
            using var resp = await _http.GetAsync(url);
            if (!resp.IsSuccessStatusCode) return null;

            var contentType = resp.Content.Headers.ContentType?.MediaType?.ToLowerInvariant() ?? "";
            var bytes = await resp.Content.ReadAsByteArrayAsync();
            if (bytes.Length <= MinAudioBytes) return null;

            var looksAudio = contentType.StartsWith("audio/") ||
                             contentType.Contains("mpeg") ||
                             contentType.Contains("octet-stream") ||
                             bytes[0] != (byte)'<';
            if (!looksAudio) return null;

            await File.WriteAllBytesAsync(tmpPath, bytes);
            File.Move(tmpPath, fullPath, overwrite: true);
            return $"https://audio.suci.local/{fileName}";
        }
        catch
        {
            try { if (File.Exists(tmpPath)) File.Delete(tmpPath); } catch { }
            return null;
        }
    }

    private static string BuildCacheFileName(string word, string accent)
    {
        var normalized = word.Trim().ToLowerInvariant();
        var prefix = string.Equals(accent, "UK", StringComparison.OrdinalIgnoreCase) ? "uk" : "us";
        var safe = Regex.Replace(normalized, "[^a-z0-9]+", "_").Trim('_');
        if (safe.Length > 24) safe = safe[..24];
        if (string.IsNullOrEmpty(safe)) safe = "word";
        var hash = SHA256.HashData(Encoding.UTF8.GetBytes($"{prefix}:{normalized}"));
        var hex = Convert.ToHexString(hash[..6]).ToLowerInvariant();
        return $"{prefix}_{safe}_{hex}.mp3";
    }
}
