using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Xml.Linq;
using Microsoft.Data.Sqlite;
using Microsoft.Win32;

namespace SuCiVocab.Desktop.Services;

public sealed class FileImportService
{
    public JsonObject PickAndParseFile()
    {
        var dialog = new OpenFileDialog
        {
            Title = "选择要导入的词库文件",
            Filter = "所有支持的词库 (*.csv;*.tsv;*.txt;*.json;*.ndjson;*.xlsx;*.apkg;*.md;*.xml)|*.csv;*.tsv;*.txt;*.json;*.ndjson;*.jsonl;*.xlsx;*.apkg;*.md;*.markdown;*.xml|所有文件 (*.*)|*.*",
        };

        if (dialog.ShowDialog() != true)
        {
            return new JsonObject { ["canceled"] = true };
        }

        var bytes = File.ReadAllBytes(dialog.FileName);
        var fileName = Path.GetFileName(dialog.FileName);
        return ParseBytes(fileName, bytes);
    }

    public JsonObject ParseBytes(string fileName, byte[] bytes)
    {
        try
        {
            var ext = Path.GetExtension(fileName).TrimStart('.').ToLowerInvariant();
            if (ext == "xlsx")
            {
                var (rows, warnings) = ParseXlsx(bytes);
                return BuildTabularResult(fileName, "XLSX", rows, warnings);
            }
            if (ext == "apkg")
            {
                var (rows, warnings) = ParseApkg(bytes);
                return BuildTabularResult(fileName, "ANKI_APKG", rows, warnings);
            }

            var (text, charsetName) = DecodeWithAutoCharset(bytes);
            return new JsonObject
            {
                ["fileName"] = fileName,
                ["kind"] = "text",
                ["text"] = text,
                ["charset"] = charsetName,
            };
        }
        catch (Exception ex)
        {
            return new JsonObject { ["error"] = $"解析文件失败：{ex.Message}" };
        }
    }

    public bool SaveCsvFile(string defaultFileName, string content)
    {
        var dialog = new SaveFileDialog
        {
            Title = "导出 CSV 文件",
            FileName = defaultFileName,
            Filter = "CSV 文件 (*.csv)|*.csv|所有文件 (*.*)|*.*",
            DefaultExt = ".csv",
        };
        if (dialog.ShowDialog() != true) return false;
        File.WriteAllText(dialog.FileName, content, new UTF8Encoding(false));
        return true;
    }

    private static JsonObject BuildTabularResult(string fileName, string format, List<List<string>> rows, List<string> warnings)
    {
        var rowsArr = new JsonArray();
        foreach (var r in rows)
        {
            var cellArr = new JsonArray();
            foreach (var c in r) cellArr.Add(c);
            rowsArr.Add(cellArr);
        }
        var warnArr = new JsonArray();
        foreach (var w in warnings) warnArr.Add(w);

        return new JsonObject
        {
            ["fileName"] = fileName,
            ["kind"] = "tabular",
            ["format"] = format,
            ["rows"] = rowsArr,
            ["warnings"] = warnArr,
        };
    }

    private static (string Text, string CharsetName) DecodeWithAutoCharset(byte[] bytes)
    {
        if (bytes.Length == 0) return ("", "UTF-8");

        if (bytes.Length >= 3 && bytes[0] == 0xEF && bytes[1] == 0xBB && bytes[2] == 0xBF)
            return (Encoding.UTF8.GetString(bytes, 3, bytes.Length - 3), "UTF-8");
        if (bytes.Length >= 2 && bytes[0] == 0xFF && bytes[1] == 0xFE)
            return (Encoding.Unicode.GetString(bytes, 2, bytes.Length - 2), "UTF-16LE");
        if (bytes.Length >= 2 && bytes[0] == 0xFE && bytes[1] == 0xFF)
            return (Encoding.BigEndianUnicode.GetString(bytes, 2, bytes.Length - 2), "UTF-16BE");

        try
        {
            var strictUtf8 = new UTF8Encoding(false, throwOnInvalidBytes: true);
            return (strictUtf8.GetString(bytes), "UTF-8");
        }
        catch
        {
            var gb = Encoding.GetEncoding("GB18030");
            return (gb.GetString(bytes), "GB18030");
        }
    }

    private static (List<List<string>> Rows, List<string> Warnings) ParseXlsx(byte[] bytes)
    {
        var warnings = new List<string>();
        using var ms = new MemoryStream(bytes);
        using var archive = new ZipArchive(ms, ZipArchiveMode.Read);

        var sharedEntry = archive.Entries.FirstOrDefault(e => e.FullName.Replace('\\', '/').Equals("xl/sharedStrings.xml", StringComparison.OrdinalIgnoreCase));
        var shared = new List<string>();
        if (sharedEntry is not null)
        {
            using var s = sharedEntry.Open();
            var doc = XDocument.Load(s);
            foreach (var si in doc.Descendants().Where(el => el.Name.LocalName == "si"))
            {
                var sb = new StringBuilder();
                foreach (var t in si.Descendants().Where(el => el.Name.LocalName == "t"))
                    sb.Append(t.Value);
                shared.Add(sb.ToString());
            }
        }

        var sheetEntry = archive.Entries.FirstOrDefault(e => e.FullName.Replace('\\', '/').Equals("xl/worksheets/sheet1.xml", StringComparison.OrdinalIgnoreCase))
            ?? archive.Entries.FirstOrDefault(e =>
            {
                var p = e.FullName.Replace('\\', '/');
                return p.StartsWith("xl/worksheets/sheet", StringComparison.OrdinalIgnoreCase) && p.EndsWith(".xml", StringComparison.OrdinalIgnoreCase);
            });

        if (sheetEntry is null)
        {
            warnings.Add("未在 .xlsx 文件中找到工作表数据");
            return ([], warnings);
        }

        var rows = new List<List<string>>();
        using var sheetStream = sheetEntry.Open();
        var sheetDoc = XDocument.Load(sheetStream);
        foreach (var rowEl in sheetDoc.Descendants().Where(el => el.Name.LocalName == "row"))
        {
            var dict = new SortedDictionary<int, string>();
            var fallbackIdx = 0;
            foreach (var cellEl in rowEl.Elements().Where(el => el.Name.LocalName == "c"))
            {
                var refAttr = cellEl.Attribute("r")?.Value;
                var colIdx = !string.IsNullOrWhiteSpace(refAttr) ? ColumnRefToIndex(refAttr) : fallbackIdx;
                fallbackIdx = colIdx + 1;

                var typeAttr = cellEl.Attribute("t")?.Value;
                string value;
                if (typeAttr == "s")
                {
                    var vText = cellEl.Elements().FirstOrDefault(el => el.Name.LocalName == "v")?.Value;
                    value = int.TryParse(vText, out var idx) && idx >= 0 && idx < shared.Count ? shared[idx] : "";
                }
                else if (typeAttr == "inlineStr")
                {
                    value = string.Concat(cellEl.Descendants().Where(el => el.Name.LocalName == "t").Select(t => t.Value));
                }
                else
                {
                    value = cellEl.Elements().FirstOrDefault(el => el.Name.LocalName == "v")?.Value ?? "";
                }
                dict[colIdx] = value.Trim();
            }

            if (dict.Count > 0)
            {
                var maxIdx = dict.Keys.Max();
                var list = Enumerable.Repeat("", maxIdx + 1).ToList();
                foreach (var kv in dict) list[kv.Key] = kv.Value;
                if (list.Any(s => !string.IsNullOrWhiteSpace(s)))
                    rows.Add(list);
            }
        }
        return (rows, warnings);
    }

    private static int ColumnRefToIndex(string cellRef)
    {
        var result = 0;
        foreach (var ch in cellRef)
        {
            if (ch is >= 'A' and <= 'Z') result = result * 26 + (ch - 'A' + 1);
            else if (ch is >= 'a' and <= 'z') result = result * 26 + (ch - 'a' + 1);
            else break;
        }
        return Math.Max(0, result - 1);
    }

    private static (List<List<string>> Rows, List<string> Warnings) ParseApkg(byte[] bytes)
    {
        var warnings = new List<string>();
        byte[]? dbBytes = null;
        var hasZstd = false;

        using (var ms = new MemoryStream(bytes))
        using (var archive = new ZipArchive(ms, ZipArchiveMode.Read))
        {
            foreach (var entry in archive.Entries)
            {
                var name = entry.Name.ToLowerInvariant();
                if (name == "collection.anki21")
                {
                    using var es = entry.Open();
                    using var copy = new MemoryStream();
                    es.CopyTo(copy);
                    dbBytes = copy.ToArray();
                }
                else if (name == "collection.anki2" && dbBytes is null)
                {
                    using var es = entry.Open();
                    using var copy = new MemoryStream();
                    es.CopyTo(copy);
                    dbBytes = copy.ToArray();
                }
                else if (name == "collection.anki21b")
                {
                    hasZstd = true;
                }
            }
        }

        if (dbBytes is null)
        {
            warnings.Add(hasZstd
                ? "该 Anki 牌组使用了新版 zstd 压缩格式 (.anki21b)。请在 Anki 导出时勾选「兼容旧版 Anki」，或导出为 CSV/TXT 后导入。"
                : "未在 .apkg 文件中找到有效的 Anki 数据库 (collection.anki21 / collection.anki2)。");
            return ([], warnings);
        }

        var tmpFile = Path.Combine(Path.GetTempPath(), $"suci_anki_{Guid.NewGuid():N}.db");
        try
        {
            File.WriteAllBytes(tmpFile, dbBytes);
            var rows = new List<List<string>>();
            var connStr = new SqliteConnectionStringBuilder { DataSource = tmpFile, Mode = SqliteOpenMode.ReadOnly, Pooling = false }.ToString();
            using (var conn = new SqliteConnection(connStr))
            {
                conn.Open();
                using var cmd = conn.CreateCommand();
                cmd.CommandText = "SELECT flds FROM notes";
                using var reader = cmd.ExecuteReader();
                while (reader.Read())
                {
                    var raw = reader.IsDBNull(0) ? "" : reader.GetString(0);
                    var fields = raw.Split('\u001F').Select(CleanAnkiField).ToList();
                    if (fields.Any(s => !string.IsNullOrWhiteSpace(s)))
                        rows.Add(fields);
                }
            }
            if (rows.Count > 0)
                warnings.Add($"已从 Anki 牌组提取 {rows.Count} 条卡片，如有需要可调整字段列映射。");
            return (rows, warnings);
        }
        finally
        {
            try { if (File.Exists(tmpFile)) File.Delete(tmpFile); } catch { }
        }
    }

    private static string CleanAnkiField(string raw)
    {
        var s = Regex.Replace(raw, @"\[sound:[^\]]+\]", "");
        s = Regex.Replace(s, @"<br\s*/?>", " ", RegexOptions.IgnoreCase);
        s = Regex.Replace(s, @"<[^>]+>", "");
        s = s.Replace("&nbsp;", " ")
             .Replace("&amp;", "&")
             .Replace("&lt;", "<")
             .Replace("&gt;", ">")
             .Replace("&quot;", "\"")
             .Replace("&#39;", "'");
        return Regex.Replace(s, @"\s+", " ").Trim();
    }
}
