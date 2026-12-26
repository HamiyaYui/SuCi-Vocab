using System.Collections.Concurrent;
using System.IO;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Runtime.InteropServices.WindowsRuntime;
using System.Text;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using Microsoft.Win32;
using Windows.Globalization;
using Windows.Graphics.Imaging;
using Windows.Media.Ocr;
using Windows.Storage.Streams;

namespace SuCiVocab.Desktop.Services;

public sealed class PhotoScanService
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(60) };
    private static readonly HttpClient DictHttp = new() { Timeout = TimeSpan.FromSeconds(6) };
    private static readonly Regex WordRegex = new("^[A-Za-z][A-Za-z'-]{1,28}[A-Za-z]$", RegexOptions.Compiled);
    private static readonly Regex PosPrefixRegex = new(@"^([a-z]{1,6}\.)\s*(.+)$", RegexOptions.Compiled | RegexOptions.IgnoreCase);
    private static readonly Regex HtmlTagRegex = new("<[^>]+>", RegexOptions.Compiled);

    private static readonly HashSet<string> StopWords = new(StringComparer.OrdinalIgnoreCase)
    {
        "the", "and", "for", "that", "this", "with", "from", "have", "has", "had",
        "was", "were", "are", "but", "not", "you", "your", "his", "her", "its",
        "our", "their", "they", "them", "who", "whom", "which", "what", "when",
        "where", "why", "how", "will", "would", "can", "could", "should", "may",
        "might", "must", "shall", "into", "onto", "upon", "about", "after", "before",
        "over", "under", "again", "then", "than", "also", "just", "very", "more",
        "most", "some", "any", "each", "both", "such", "only", "own", "same",
        "other", "been", "being", "does", "did", "done", "doing", "say", "says",
        "said", "get", "got", "one", "two", "three", "four", "five", "all", "out",
        "off", "use", "used", "using", "she", "him", "new", "now", "way", "like",
        "make", "made", "take", "took", "come", "came", "know", "knew", "see", "saw",
        "paragraph", "page", "option", "question", "answer", "read", "following",
    };

    private const string ExtractionPrompt = """
        你是一位经验丰富的中国英语老师。请仔细识别这张试卷/笔记照片中【学生需要巩固的重点生词与错词】：
        1. 空白处用红笔或其他彩笔手写的英文单词、派生词与中文释义（如右侧、底部批注笔记）；
        2. 正文或题目中被红笔/彩笔圈画、划下划线、打星号、或写有中文批注的重点英文生词；
        3. 自动排除：人名地名（如 Tim Cook, Steve Jobs）、题号与选项字母（A/B/C/D）、普通打叉符号、常见基础停用词，以及背景桌面或书本封面文字。

        请只返回一个严格的 JSON 数组，不要输出任何额外说明文字。每个元素格式如下：
        [
          {
            "word": "英文原形或手写派生词",
            "phonetic": "/音标/",
            "partOfSpeech": "词性如 v./n./adj./prep.",
            "meaning": "简洁准确的中文释义（优先保留卷面手写释义）",
            "exampleEn": "一句简短地道的英文例句",
            "exampleZh": "例句中文翻译",
            "sourceTag": "必须严格从以下三选一：红笔手写、红笔画圈、红笔下划线"
          }
        ]
        """;

    public JsonObject PickImageFile()
    {
        var dialog = new OpenFileDialog
        {
            Title = "选择试卷或笔记图片",
            Filter = "图片文件 (*.jpg;*.jpeg;*.png;*.webp;*.bmp)|*.jpg;*.jpeg;*.png;*.webp;*.bmp|所有文件 (*.*)|*.*",
        };

        if (dialog.ShowDialog() != true)
            return new JsonObject { ["canceled"] = true };

        var filePath = dialog.FileName;
        var bytes = File.ReadAllBytes(filePath);
        var ext = Path.GetExtension(filePath).ToLowerInvariant();
        var mime = ext switch
        {
            ".png" => "image/png",
            ".webp" => "image/webp",
            ".bmp" => "image/bmp",
            _ => "image/jpeg",
        };
        var base64 = Convert.ToBase64String(bytes);
        return new JsonObject
        {
            ["canceled"] = false,
            ["fileName"] = Path.GetFileName(filePath),
            ["mimeType"] = mime,
            ["dataUrl"] = $"data:{mime};base64,{base64}",
        };
    }

    public async Task<JsonObject> AnalyzeWithAiVisionAsync(
        string imageBase64,
        string mimeType,
        string baseUrl,
        string model,
        string apiKey)
    {
        var cleanUrl = baseUrl.Trim().TrimEnd('/');
        var cleanModel = model.Trim();
        var cleanKey = apiKey.Trim();
        if (string.IsNullOrEmpty(cleanUrl)) throw new InvalidOperationException("请先填写 API Base URL");
        if (string.IsNullOrEmpty(cleanModel)) throw new InvalidOperationException("请先填写视觉模型名称");
        if (string.IsNullOrEmpty(cleanKey)) throw new InvalidOperationException("请先填写 API Key");

        var rawBytes = DecodeBase64Payload(imageBase64);
        var jpegBytes = await EncodeScaledJpegAsync(rawBytes, 1600, 0.82);
        var dataUrl = $"data:image/jpeg;base64,{Convert.ToBase64String(jpegBytes)}";

        var payload = new JsonObject
        {
            ["model"] = cleanModel,
            ["temperature"] = 0.1,
            ["messages"] = new JsonArray
            {
                new JsonObject
                {
                    ["role"] = "user",
                    ["content"] = new JsonArray
                    {
                        new JsonObject
                        {
                            ["type"] = "text",
                            ["text"] = ExtractionPrompt,
                        },
                        new JsonObject
                        {
                            ["type"] = "image_url",
                            ["image_url"] = new JsonObject
                            {
                                ["url"] = dataUrl,
                            },
                        },
                    },
                },
            },
        };

        using var req = new HttpRequestMessage(HttpMethod.Post, $"{cleanUrl}/chat/completions");
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", cleanKey);
        req.Content = new StringContent(payload.ToJsonString(), Encoding.UTF8, "application/json");

        using var resp = await Http.SendAsync(req);
        var body = await resp.Content.ReadAsStringAsync();

        if (!resp.IsSuccessStatusCode)
        {
            var errMsg = ExtractApiError(body);
            throw new InvalidOperationException($"AI 识图请求失败（HTTP {(int)resp.StatusCode}）：{(string.IsNullOrWhiteSpace(errMsg) ? "请检查接口地址、模型名称和 API Key" : errMsg)}");
        }

        var content = ExtractAssistantContent(body)
            ?? throw new InvalidOperationException("未能读取 AI 返回的识别结果");

        return new JsonObject { ["rawContent"] = content };
    }

    public async Task<JsonObject> AnalyzeOfflineRedInkAsync(string imageBase64, bool redInkOnly)
    {
        var rawBytes = DecodeBase64Payload(imageBase64);
        using var softwareBitmap = await DecodeToScaledBgra8Async(rawBytes, 1800);

        var ocrEngine = OcrEngine.TryCreateFromLanguage(new Language("en-US"))
            ?? OcrEngine.TryCreateFromUserProfileLanguages()
            ?? throw new InvalidOperationException("系统缺少可用的 OCR 语言包（请确认 Windows 已安装英语语言功能）");

        var ocrResult = await ocrEngine.RecognizeAsync(softwareBitmap);

        var w = softwareBitmap.PixelWidth;
        var h = softwareBitmap.PixelHeight;
        var buffer = new byte[4 * w * h];
        softwareBitmap.CopyToBuffer(buffer.AsBuffer());

        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var wordsArray = new JsonArray();

        foreach (var line in ocrResult.Lines)
        {
            foreach (var word in line.Words)
            {
                var cleaned = CleanToken(word.Text);
                if (!IsCandidateEnglishWord(cleaned)) continue;

                var rect = word.BoundingRect;
                string? sourceTag;
                if (redInkOnly)
                {
                    sourceTag = ClassifyRedInkAroundBox(
                        buffer, w, h,
                        (int)Math.Floor(rect.X),
                        (int)Math.Floor(rect.Y),
                        (int)Math.Ceiling(rect.X + rect.Width),
                        (int)Math.Ceiling(rect.Y + rect.Height));
                    if (sourceTag is null) continue;
                }
                else
                {
                    sourceTag = "离线 OCR";
                }

                if (!seen.Add(cleaned)) continue;
                wordsArray.Add(new JsonObject
                {
                    ["word"] = cleaned,
                    ["sourceTag"] = sourceTag,
                });
            }
        }

        return new JsonObject { ["words"] = wordsArray };
    }

    public async Task<JsonObject> LookupOnlineDictionaryBatchAsync(IReadOnlyList<string> words)
    {
        var entries = new ConcurrentDictionary<string, JsonObject>(StringComparer.OrdinalIgnoreCase);
        using var sem = new SemaphoreSlim(5);

        var unique = words
            .Select(w => w.Trim())
            .Where(w => w.Length > 0)
            .Distinct(StringComparer.OrdinalIgnoreCase)
            .Take(80)
            .ToList();

        var tasks = unique.Select(async word =>
        {
            await sem.WaitAsync();
            try
            {
                var hit = await LookupSingleWordWithFallbackAsync(word);
                if (hit is not null)
                    entries[word.ToLowerInvariant()] = hit;
            }
            catch
            {
                // Best-effort enrichment; ignore network failures silently
            }
            finally
            {
                sem.Release();
            }
        });

        await Task.WhenAll(tasks);

        var resultObj = new JsonObject();
        foreach (var kv in entries)
        {
            resultObj[kv.Key] = kv.Value;
        }
        return new JsonObject { ["entries"] = resultObj };
    }

    private static async Task<JsonObject?> LookupSingleWordWithFallbackAsync(string word)
    {
        var queries = new List<string> { word };
        queries.AddRange(CandidateLemmaStems(word));

        foreach (var q in queries.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            var encoded = Uri.EscapeDataString(q);
            var body = await TryGetStringAsync($"https://dict.youdao.com/jsonapi?q={encoded}");
            if (body is null) continue;
            var parsed = ParseYoudaoJsonApi(body);
            if (parsed is not null) return parsed;
        }

        var primaryEncoded = Uri.EscapeDataString(word);
        var suggestBody = await TryGetStringAsync(
            $"https://dict.youdao.com/suggest?num=1&ver=3.0&doctype=json&cache=false&le=en&q={primaryEncoded}");
        return suggestBody is null ? null : ParseYoudaoSuggest(suggestBody);
    }

    private static async Task<string?> TryGetStringAsync(string url)
    {
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Get, url);
            req.Headers.UserAgent.ParseAdd("SuCiVocab/1.4");
            using var resp = await DictHttp.SendAsync(req);
            if (!resp.IsSuccessStatusCode) return null;
            return await resp.Content.ReadAsStringAsync();
        }
        catch
        {
            return null;
        }
    }

    private static JsonObject? ParseYoudaoJsonApi(string rawJson)
    {
        var root = JsonNode.Parse(rawJson)?.AsObject();
        var ecWord = root?["ec"]?["word"]?[0]?.AsObject();
        var usPhone = ecWord?["usphone"]?.GetValue<string>()?.Trim() ?? "";
        var ukPhone = ecWord?["ukphone"]?.GetValue<string>()?.Trim() ?? "";
        var rawPhone = !string.IsNullOrEmpty(usPhone) ? usPhone : ukPhone;
        var phonetic = string.IsNullOrEmpty(rawPhone) ? "" : (rawPhone.StartsWith('/') ? rawPhone : $"/{rawPhone}/");

        var firstTr = ecWord?["trs"]?[0]?["tr"]?[0]?["l"]?["i"]?[0]?.GetValue<string>() ?? "";
        var (pos, meaning) = SplitPosAndMeaning(firstTr);

        var pair = root?["blng_sents_part"]?["sentence-pair"]?[0]?.AsObject();
        var exEn = HtmlTagRegex.Replace(pair?["sentence"]?.GetValue<string>() ?? "", "").Trim();
        var exZh = HtmlTagRegex.Replace(pair?["sentence-translation"]?.GetValue<string>() ?? "", "").Trim();

        if (string.IsNullOrEmpty(meaning) && string.IsNullOrEmpty(phonetic)) return null;
        return new JsonObject
        {
            ["phonetic"] = phonetic,
            ["partOfSpeech"] = pos,
            ["meaning"] = meaning,
            ["exampleEn"] = exEn,
            ["exampleZh"] = exZh,
        };
    }

    private static JsonObject? ParseYoudaoSuggest(string rawJson)
    {
        var root = JsonNode.Parse(rawJson)?.AsObject();
        var explain = root?["data"]?["entries"]?[0]?["explain"]?.GetValue<string>() ?? "";
        var (pos, meaning) = SplitPosAndMeaning(explain);
        if (string.IsNullOrEmpty(meaning)) return null;
        return new JsonObject
        {
            ["phonetic"] = "",
            ["partOfSpeech"] = pos,
            ["meaning"] = meaning,
            ["exampleEn"] = "",
            ["exampleZh"] = "",
        };
    }

    private static (string Pos, string Meaning) SplitPosAndMeaning(string raw)
    {
        var trimmed = raw.Trim();
        if (string.IsNullOrEmpty(trimmed)) return ("", "");
        var m = PosPrefixRegex.Match(trimmed);
        var pos = m.Success ? m.Groups[1].Value.Trim() : "";
        var body = (m.Success ? m.Groups[2].Value : trimmed).Trim();
        var parts = body.Split(['；', ';'], StringSplitOptions.RemoveEmptyEntries)
            .Select(p => p.Trim())
            .Where(p => p.Length > 0)
            .Take(3)
            .ToArray();
        return (pos, parts.Length > 0 ? string.Join("；", parts) : body);
    }

    private static IEnumerable<string> CandidateLemmaStems(string word)
    {
        var lower = word.Trim().ToLowerInvariant();
        if (lower.EndsWith("ies") && lower.Length > 4) yield return lower[..^3] + "y";
        if (lower.EndsWith("es") && lower.Length > 3) yield return lower[..^2];
        if (lower.EndsWith("s") && lower.Length > 3) yield return lower[..^1];
        if (lower.EndsWith("ied") && lower.Length > 4) yield return lower[..^3] + "y";
        if (lower.EndsWith("ed") && lower.Length > 3)
        {
            yield return lower[..^2];
            yield return lower[..^1];
            if (lower.Length > 5 && lower[^3] == lower[^4]) yield return lower[..^3];
        }
        if (lower.EndsWith("ing") && lower.Length > 4)
        {
            var baseStr = lower[..^3];
            yield return baseStr;
            yield return baseStr + "e";
            if (baseStr.Length > 2 && baseStr[^1] == baseStr[^2]) yield return baseStr[..^1];
        }
        if (lower.EndsWith("ly") && lower.Length > 4) yield return lower[..^2];
    }

    private static byte[] DecodeBase64Payload(string input)
    {
        var comma = input.IndexOf(',');
        var b64 = comma >= 0 ? input[(comma + 1)..] : input;
        return Convert.FromBase64String(b64.Trim());
    }

    private static async Task<byte[]> EncodeScaledJpegAsync(byte[] imageBytes, int maxSide, double quality)
    {
        using var inStream = new InMemoryRandomAccessStream();
        await inStream.WriteAsync(imageBytes.AsBuffer());
        inStream.Seek(0);

        var decoder = await BitmapDecoder.CreateAsync(inStream);
        var origW = decoder.PixelWidth;
        var origH = decoder.PixelHeight;
        var longest = Math.Max(origW, origH);

        var targetW = origW;
        var targetH = origH;
        if (longest > maxSide)
        {
            var ratio = (double)maxSide / longest;
            targetW = Math.Max(1, (uint)Math.Round(origW * ratio));
            targetH = Math.Max(1, (uint)Math.Round(origH * ratio));
        }

        var transform = new BitmapTransform
        {
            ScaledWidth = targetW,
            ScaledHeight = targetH,
            InterpolationMode = BitmapInterpolationMode.Linear,
        };

        var pixelData = await decoder.GetPixelDataAsync(
            BitmapPixelFormat.Bgra8,
            BitmapAlphaMode.Ignore,
            transform,
            ExifOrientationMode.RespectExifOrientation,
            ColorManagementMode.DoNotColorManage);

        using var outStream = new InMemoryRandomAccessStream();
        var props = new BitmapPropertySet
        {
            ["ImageQuality"] = new BitmapTypedValue((float)quality, Windows.Foundation.PropertyType.Single),
        };
        var encoder = await BitmapEncoder.CreateAsync(BitmapEncoder.JpegEncoderId, outStream, props);
        encoder.SetPixelData(
            BitmapPixelFormat.Bgra8,
            BitmapAlphaMode.Ignore,
            targetW,
            targetH,
            96,
            96,
            pixelData.DetachPixelData());
        await encoder.FlushAsync();

        var outBytes = new byte[outStream.Size];
        outStream.Seek(0);
        await outStream.ReadAsync(outBytes.AsBuffer(), (uint)outStream.Size, InputStreamOptions.None);
        return outBytes;
    }

    private static async Task<SoftwareBitmap> DecodeToScaledBgra8Async(byte[] imageBytes, int maxSide)
    {
        using var inStream = new InMemoryRandomAccessStream();
        await inStream.WriteAsync(imageBytes.AsBuffer());
        inStream.Seek(0);

        var decoder = await BitmapDecoder.CreateAsync(inStream);
        var origW = decoder.PixelWidth;
        var origH = decoder.PixelHeight;
        var longest = Math.Max(origW, origH);

        var targetW = origW;
        var targetH = origH;
        if (longest > maxSide)
        {
            var ratio = (double)maxSide / longest;
            targetW = Math.Max(1, (uint)Math.Round(origW * ratio));
            targetH = Math.Max(1, (uint)Math.Round(origH * ratio));
        }

        var transform = new BitmapTransform
        {
            ScaledWidth = targetW,
            ScaledHeight = targetH,
            InterpolationMode = BitmapInterpolationMode.Linear,
        };

        return await decoder.GetSoftwareBitmapAsync(
            BitmapPixelFormat.Bgra8,
            BitmapAlphaMode.Premultiplied,
            transform,
            ExifOrientationMode.RespectExifOrientation,
            ColorManagementMode.DoNotColorManage);
    }

    private static string? ClassifyRedInkAroundBox(
        byte[] bgra,
        int imgW,
        int imgH,
        int left,
        int top,
        int right,
        int bottom)
    {
        var bh = Math.Max(8, bottom - top);
        var innerLeft = Math.Clamp(left, 0, imgW - 1);
        var innerTop = Math.Clamp(top, 0, imgH - 1);
        var innerRight = Math.Clamp(right, innerLeft + 1, imgW);
        var innerBottom = Math.Clamp(bottom, innerTop + 1, imgH);

        var padX = Math.Max(4, (int)(bh * 0.25));
        var padY = Math.Max(6, (int)(bh * 0.45));
        var outerLeft = Math.Max(0, innerLeft - padX);
        var outerTop = Math.Max(0, innerTop - padY);
        var outerRight = Math.Min(imgW, innerRight + padX);
        var outerBottom = Math.Min(imgH, innerBottom + padY);

        var (innerRed, innerDark) = SampleInkStats(bgra, imgW, innerLeft, innerTop, innerRight, innerBottom, null);
        var haloRed = SampleInkStats(bgra, imgW, outerLeft, outerTop, outerRight, outerBottom, (innerLeft, innerTop, innerRight, innerBottom)).RedRatio;

        // Skip text located on a solid red book cover / background
        if (haloRed > 0.65) return null;

        var underTop = Math.Clamp(innerBottom - (int)(bh * 0.10), 0, imgH - 1);
        var underBottom = Math.Clamp(innerBottom + (int)(bh * 0.45), underTop + 1, imgH);
        var bottomRed = SampleInkStats(bgra, imgW, innerLeft, underTop, innerRight, underBottom, null).RedRatio;
        var topSideRed = SampleInkStats(bgra, imgW, outerLeft, outerTop, outerRight, innerBottom, (innerLeft, innerTop, innerRight, innerBottom)).RedRatio;

        if (innerRed >= 0.055 && innerRed >= innerDark * 0.75) return "红笔手写";
        if (bottomRed >= 0.055 && bottomRed >= topSideRed * 1.4) return "红笔下划线";
        if (haloRed >= 0.032 || innerRed >= 0.04) return "红笔画圈";
        return null;
    }

    private static (double RedRatio, double DarkRatio) SampleInkStats(
        byte[] bgra,
        int imgW,
        int left,
        int top,
        int right,
        int bottom,
        (int L, int T, int R, int B)? exclude)
    {
        var total = 0;
        var red = 0;
        var dark = 0;
        var step = (right - left) * (bottom - top) > 12000 ? 2 : 1;
        for (var y = top; y < bottom; y += step)
        {
            var rowStart = y * imgW * 4;
            for (var x = left; x < right; x += step)
            {
                if (exclude.HasValue &&
                    x >= exclude.Value.L && x < exclude.Value.R &&
                    y >= exclude.Value.T && y < exclude.Value.B)
                {
                    continue;
                }
                var idx = rowStart + x * 4;
                var b = bgra[idx];
                var g = bgra[idx + 1];
                var r = bgra[idx + 2];
                total++;
                if (IsRedInkRgb(r, g, b)) red++;
                else if (IsDarkPrintRgb(r, g, b)) dark++;
            }
        }
        return total == 0 ? (0, 0) : ((double)red / total, (double)dark / total);
    }

    public static bool IsRedInkRgb(int r, int g, int b)
    {
        var maxOther = Math.Max(g, b);
        if (r < 75 || (r - maxOther) < 28) return false;

        var rf = r / 255.0;
        var gf = g / 255.0;
        var bf = b / 255.0;
        var maxC = Math.Max(rf, Math.Max(gf, bf));
        var minC = Math.Min(rf, Math.Min(gf, bf));
        var delta = maxC - minC;
        if (maxC <= 0.001 || delta <= 0.001) return false;

        if (delta / maxC < 0.22) return false;

        double hue;
        if (maxC == rf) hue = 60.0 * (((gf - bf) / delta) % 6.0);
        else if (maxC == gf) hue = 60.0 * (((bf - rf) / delta) + 2.0);
        else hue = 60.0 * (((rf - gf) / delta) + 4.0);
        if (hue < 0) hue += 360.0;

        return hue <= 24.0 || hue >= 330.0;
    }

    private static bool IsDarkPrintRgb(int r, int g, int b)
    {
        var maxC = Math.Max(r, Math.Max(g, b));
        var minC = Math.Min(r, Math.Min(g, b));
        return r < 115 && g < 115 && b < 115 && (maxC - minC) < 35;
    }

    private static string CleanToken(string raw)
    {
        return raw.Trim().TrimStart('\'', '-', '(', '[', '{', '"', '“', '‘', '.', ',', ';', ':', '!', '?', '/')
            .TrimEnd('\'', '-', ')', ']', '}', '"', '”', '’', '.', ',', ';', ':', '!', '?', '/');
    }

    private static bool IsCandidateEnglishWord(string token)
    {
        if (!WordRegex.IsMatch(token)) return false;
        return !StopWords.Contains(token);
    }

    private static string? ExtractAssistantContent(string rawResponse)
    {
        var root = JsonNode.Parse(rawResponse)?.AsObject();
        var msg = root?["choices"]?[0]?["message"]?["content"];
        if (msg is JsonValue val && val.TryGetValue<string>(out var str)) return str;
        if (msg is JsonArray arr)
        {
            var sb = new StringBuilder();
            foreach (var item in arr)
            {
                var txt = item?["text"]?.GetValue<string>();
                if (!string.IsNullOrWhiteSpace(txt)) sb.AppendLine(txt);
            }
            return sb.ToString();
        }
        return null;
    }

    private static string ExtractApiError(string rawError)
    {
        try
        {
            var root = JsonNode.Parse(rawError)?.AsObject();
            var msg = root?["error"]?["message"]?.GetValue<string>()
                ?? root?["message"]?.GetValue<string>();
            return msg is null ? "" : (msg.Length > 120 ? msg[..120] : msg);
        }
        catch
        {
            return "";
        }
    }
}
