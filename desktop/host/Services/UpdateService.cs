using System.Net;
using System.Net.Http;
using System.Text.Json.Nodes;

namespace SuCiVocab.Desktop.Services;

public sealed class UpdateService
{
    private const string LatestReleaseApi = "https://api.github.com/repos/HamiyaYui/SuCi-Vocab/releases/latest";
    private const string ReleasesUrl = "https://github.com/HamiyaYui/SuCi-Vocab/releases";

    private readonly HttpClient _http;

    public UpdateService()
    {
        _http = new HttpClient { Timeout = TimeSpan.FromSeconds(6) };
        _http.DefaultRequestHeaders.Accept.ParseAdd("application/vnd.github+json");
        _http.DefaultRequestHeaders.UserAgent.ParseAdd("SuCi-Vocab/1.2.0");
    }

    public async Task<JsonObject> CheckLatestAsync(string currentVersion)
    {
        try
        {
            using var resp = await _http.GetAsync(LatestReleaseApi);
            if (resp.StatusCode == HttpStatusCode.NotFound)
            {
                return new JsonObject
                {
                    ["status"] = "noReleaseYet",
                    ["releasesUrl"] = ReleasesUrl,
                };
            }
            if (!resp.IsSuccessStatusCode)
            {
                return new JsonObject
                {
                    ["status"] = "error",
                    ["message"] = $"检查更新失败（HTTP {(int)resp.StatusCode}），可点击项目地址查看。",
                };
            }

            var body = await resp.Content.ReadAsStringAsync();
            var obj = JsonNode.Parse(body)?.AsObject();
            var tag = obj?["tag_name"]?.GetValue<string>()?.Trim();
            if (string.IsNullOrEmpty(tag))
            {
                return new JsonObject { ["status"] = "error", ["message"] = "未读取到最新版本号" };
            }

            var name = obj?["name"]?.GetValue<string>() ?? tag;
            var notes = obj?["body"]?.GetValue<string>()?.Trim();
            var htmlUrl = obj?["html_url"]?.GetValue<string>() ?? ReleasesUrl;

            if (IsNewerVersion(currentVersion, tag))
            {
                return new JsonObject
                {
                    ["status"] = "updateAvailable",
                    ["latestVersion"] = tag.TrimStart('v', 'V'),
                    ["title"] = name,
                    ["releaseNotes"] = string.IsNullOrEmpty(notes) ? "前往 GitHub Releases 查看更新详情。" : notes,
                    ["releaseUrl"] = htmlUrl,
                };
            }

            return new JsonObject
            {
                ["status"] = "upToDate",
                ["currentVersion"] = currentVersion,
            };
        }
        catch (Exception ex)
        {
            return new JsonObject
            {
                ["status"] = "error",
                ["message"] = $"无法连接 GitHub：{ex.Message}",
            };
        }
    }

    private static bool IsNewerVersion(string current, string latestTag)
    {
        var cParts = ParseParts(current);
        var lParts = ParseParts(latestTag);
        var max = Math.Max(cParts.Count, lParts.Count);
        for (var i = 0; i < max; i++)
        {
            var c = i < cParts.Count ? cParts[i] : 0;
            var l = i < lParts.Count ? lParts[i] : 0;
            if (l != c) return l > c;
        }
        return false;
    }

    private static List<int> ParseParts(string raw)
    {
        var clean = raw.Trim().TrimStart('v', 'V').Split('-')[0];
        var list = new List<int>();
        foreach (var seg in clean.Split('.'))
        {
            if (int.TryParse(seg, out var num)) list.Add(num);
        }
        return list;
    }
}
