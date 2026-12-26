using System.IO;
using System.Reflection;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace SuCiVocab.Desktop.Services;

public sealed class DataStoreService
{
    public string AppDataDir { get; }
    private string DataFilePath => Path.Combine(AppDataDir, "data.json");
    private readonly object _lock = new();

    private static readonly string[] BuiltInWordbookResources =
    [
        "SuCiVocab.Wordbooks.junior_high.json",
        "SuCiVocab.Wordbooks.senior_high.json",
        "SuCiVocab.Wordbooks.cet4.json",
        "SuCiVocab.Wordbooks.cet6.json",
    ];

    public DataStoreService()
    {
        AppDataDir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
            "SuCiVocab");
        Directory.CreateDirectory(AppDataDir);
    }

    public JsonObject LoadOrSeedState()
    {
        lock (_lock)
        {
            JsonObject state;
            if (File.Exists(DataFilePath))
            {
                try
                {
                    var raw = File.ReadAllText(DataFilePath, Encoding.UTF8);
                    state = JsonNode.Parse(raw)?.AsObject() ?? CreateEmptyState();
                }
                catch
                {
                    state = CreateEmptyState();
                }
            }
            else
            {
                state = CreateEmptyState();
            }

            if (SeedBuiltInWordbooks(state))
            {
                SaveStateUnlocked(state);
            }

            return state;
        }
    }

    public void SaveState(JsonObject state)
    {
        lock (_lock)
        {
            SaveStateUnlocked(state);
        }
    }

    private void SaveStateUnlocked(JsonObject state)
    {
        var tmp = DataFilePath + ".tmp";
        var json = state.ToJsonString(new JsonSerializerOptions { WriteIndented = false });
        File.WriteAllText(tmp, json, new UTF8Encoding(false));
        File.Move(tmp, DataFilePath, overwrite: true);
    }

    private static JsonObject CreateEmptyState() => new()
    {
        ["version"] = 1,
        ["nextWordbookId"] = 1L,
        ["nextWordId"] = 1L,
        ["wordbooks"] = new JsonArray(),
        ["words"] = new JsonArray(),
        ["progress"] = new JsonObject(),
        ["studyLogs"] = new JsonObject(),
        ["settings"] = new JsonObject
        {
            ["activeWordbookId"] = -1,
            ["dailyNewTarget"] = 20,
            ["dailyReviewLimit"] = 60,
            ["mistakeGraduationStreak"] = 3,
            ["defaultStudyMode"] = "MIXED",
            ["autoPronounce"] = true,
            ["preferOnlineAudio"] = true,
            ["ttsAccent"] = "US",
            ["themeMode"] = "SYSTEM",
            ["showPhoneticOnFront"] = true,
        },
    };

    private static bool SeedBuiltInWordbooks(JsonObject state)
    {
        var wordbooks = state["wordbooks"] as JsonArray ?? [];
        state["wordbooks"] = wordbooks;
        var words = state["words"] as JsonArray ?? [];
        state["words"] = words;
        var progress = state["progress"] as JsonObject ?? [];
        state["progress"] = progress;

        var existingKeys = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (var node in wordbooks)
        {
            var key = node?["builtinKey"]?.GetValue<string>();
            if (!string.IsNullOrWhiteSpace(key))
                existingKeys.Add(key);
        }

        var nextBookId = ReadLong(state["nextWordbookId"], 1L);
        var nextWordId = ReadLong(state["nextWordId"], 1L);
        var changed = false;
        var now = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        var asm = Assembly.GetExecutingAssembly();

        for (var i = 0; i < BuiltInWordbookResources.Length; i++)
        {
            using var stream = asm.GetManifestResourceStream(BuiltInWordbookResources[i]);
            if (stream is null) continue;
            using var reader = new StreamReader(stream, Encoding.UTF8);
            var asset = JsonNode.Parse(reader.ReadToEnd())?.AsObject();
            if (asset is null) continue;

            var builtinKey = asset["id"]?.GetValue<string>();
            if (string.IsNullOrWhiteSpace(builtinKey) || existingKeys.Contains(builtinKey))
                continue;

            var bookId = nextBookId++;
            wordbooks.Add(new JsonObject
            {
                ["id"] = bookId,
                ["builtinKey"] = builtinKey,
                ["name"] = asset["name"]?.GetValue<string>() ?? "内置词库",
                ["category"] = asset["category"]?.GetValue<string>() ?? "CUSTOM",
                ["description"] = asset["description"]?.GetValue<string>() ?? "",
                ["isBuiltIn"] = true,
                ["createdAt"] = now + i,
            });

            if (asset["words"] is JsonArray assetWords)
            {
                var wIndex = 0;
                foreach (var item in assetWords)
                {
                    if (item is not JsonObject wObj) continue;
                    var wText = wObj["word"]?.GetValue<string>()?.Trim();
                    if (string.IsNullOrWhiteSpace(wText)) continue;

                    var wordId = nextWordId++;
                    words.Add(new JsonObject
                    {
                        ["id"] = wordId,
                        ["wordbookId"] = bookId,
                        ["word"] = wText,
                        ["phonetic"] = wObj["phonetic"]?.GetValue<string>()?.Trim() ?? "",
                        ["partOfSpeech"] = wObj["pos"]?.GetValue<string>()?.Trim() ?? "",
                        ["meaning"] = wObj["meaning"]?.GetValue<string>()?.Trim() ?? "",
                        ["exampleEn"] = wObj["exampleEn"]?.GetValue<string>()?.Trim() ?? "",
                        ["exampleZh"] = wObj["exampleZh"]?.GetValue<string>()?.Trim() ?? "",
                        ["note"] = "",
                        ["createdAt"] = now + wIndex++,
                    });

                    progress[wordId.ToString()] = new JsonObject
                    {
                        ["wordId"] = wordId,
                        ["status"] = "NEW",
                        ["easeFactor"] = 2.5,
                        ["intervalDays"] = 0,
                        ["repetitions"] = 0,
                        ["nextReviewAt"] = 0,
                        ["lastReviewedAt"] = null,
                        ["mistakeCount"] = 0,
                        ["consecutiveCorrectInMistake"] = 0,
                        ["isInMistakeBook"] = false,
                        ["lastMistakeAt"] = null,
                    };
                }
            }

            existingKeys.Add(builtinKey);
            changed = true;
        }

        if (changed)
        {
            state["nextWordbookId"] = nextBookId;
            state["nextWordId"] = nextWordId;
        }

        return changed;
    }

    private static long ReadLong(JsonNode? node, long fallback)
    {
        if (node is not JsonValue v) return fallback;
        if (v.TryGetValue<long>(out var l)) return l;
        if (v.TryGetValue<int>(out var i)) return i;
        if (v.TryGetValue<double>(out var d)) return (long)d;
        return fallback;
    }
}
