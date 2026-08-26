using System.Globalization;
using System.Text;

namespace Ielts.Report.Infrastructure;

/// <summary>
/// Minimal dependency-free PDF writer using the base-14 Helvetica fonts. Enough for the
/// provisional score report: headings, labels, and question outcome tables.
/// </summary>
public sealed class ReportPdfWriter
{
    private const float PageWidth = 595f;
    private const float PageHeight = 842f;
    private const float Margin = 50f;
    private const float LineHeight = 16f;

    public static byte[] Write(ReportPdfDocument document)
    {
        ArgumentNullException.ThrowIfNull(document);
        var pages = Paginate(document.Blocks);
        using var output = new MemoryStream();
        using var writer = new BinaryWriter(output);
        writer.Write(Encoding.ASCII.GetBytes("%PDF-1.4\n"));

        var objectOffsets = new List<long>();
        var contents = pages.Select(EncodeContent).ToList();
        var objectId = 1;
        var catalogId = objectId++;
        var pagesId = objectId++;
        var pageIds = pages.Select(_ => objectId++).ToList();
        var f1Id = objectId++;
        var f2Id = objectId++;
        var contentIds = contents.Select(_ => objectId++).ToList();

        void WriteObject(int id, Action<MemoryStream> write)
        {
            objectOffsets.Add(output.Position);
            writer.Write(Encoding.ASCII.GetBytes($"{id} 0 obj\n"));
            var stream = output;
            write(stream);
            writer.Write(Encoding.ASCII.GetBytes("\nendobj\n"));
        }

        WriteObject(catalogId, stream =>
            stream.Write(Encoding.ASCII.GetBytes($"<< /Type /Catalog /Pages {pagesId} 0 R >>")));
        WriteObject(pagesId, stream =>
            stream.Write(Encoding.ASCII.GetBytes(
                $"<< /Type /Pages /Kids [{string.Join(' ', pageIds.Select(id => $"{id} 0 R"))}] /Count {pageIds.Count} >>")));
        for (var index = 0; index < pageIds.Count; index++)
        {
            var pageId = pageIds[index];
            var contentId = contentIds[index];
            WriteObject(pageId, stream =>
                stream.Write(Encoding.ASCII.GetBytes(
                    $"<< /Type /Page /Parent {pagesId} 0 R /MediaBox [0 0 {PageWidth:0} {PageHeight:0}] /Resources << /Font << /F1 {f1Id} 0 R /F2 {f2Id} 0 R >> >> /Contents {contentId} 0 R >>")));
        }

        WriteObject(f1Id, stream =>
            stream.Write(Encoding.ASCII.GetBytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")));
        WriteObject(f2Id, stream =>
            stream.Write(Encoding.ASCII.GetBytes("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>")));
        for (var index = 0; index < contentIds.Count; index++)
        {
            var contentId = contentIds[index];
            var bytes = contents[index];
            WriteObject(contentId, stream =>
            {
                stream.Write(Encoding.ASCII.GetBytes($"<< /Length {bytes.Length} >>\nstream\n"));
                stream.Write(bytes);
                stream.Write(Encoding.ASCII.GetBytes("\nendstream"));
            });
        }

        var xrefOffset = output.Position;
        var objectCount = objectId;
        writer.Write(Encoding.ASCII.GetBytes($"xref\n0 {objectCount}\n"));
        writer.Write(Encoding.ASCII.GetBytes("0000000000 65535 f \n"));
        foreach (var offset in objectOffsets)
        {
            writer.Write(Encoding.ASCII.GetBytes($"{offset:D10} 00000 n \n"));
        }

        writer.Write(Encoding.ASCII.GetBytes(
            $"trailer\n<< /Size {objectCount} /Root {catalogId} 0 R >>\nstartxref\n{xrefOffset}\n%%EOF\n"));
        writer.Flush();
        return output.ToArray();
    }

    private static List<List<PdfBlock>> Paginate(IReadOnlyList<PdfBlock> blocks)
    {
        var pages = new List<List<PdfBlock>> { new() };
        var used = Margin;
        foreach (var block in blocks)
        {
            var height = block.FontSize + block.SpacingBefore;
            if (used + height > PageHeight - Margin && pages[^1].Count > 0)
            {
                pages.Add(new List<PdfBlock>());
                used = Margin;
            }

            pages[^1].Add(block);
            used += height;
        }

        return pages;
    }

    private static byte[] EncodeContent(IReadOnlyList<PdfBlock> blocks)
    {
        var content = new StringBuilder();
        var y = PageHeight - Margin;
        foreach (var block in blocks)
        {
            y -= block.SpacingBefore;
            var baseline = y - block.FontSize * 0.8f;
            var font = block.Bold ? "/F2" : "/F1";
            content.Append(CultureInfo.InvariantCulture, $"BT {font} {block.FontSize:0.##} Tf {Margin:0.##} {baseline:0.##} Td ({Escape(block.Text)}) Tj ET\n");
            y -= block.FontSize;
        }

        return Encoding.ASCII.GetBytes(content.ToString());
    }

    private static string Escape(string value)
    {
        var builder = new StringBuilder(value.Length);
        foreach (var character in value)
        {
            switch (character)
            {
                case '\\':
                    builder.Append(@"\\");
                    break;
                case '(':
                    builder.Append(@"\(");
                    break;
                case ')':
                    builder.Append(@"\)");
                    break;
                default:
                    builder.Append(character < 32 || character > 126 ? '?' : character);
                    break;
            }
        }

        return builder.ToString();
    }
}

public sealed record ReportPdfDocument(IReadOnlyList<PdfBlock> Blocks);

public sealed record PdfBlock(string Text, float FontSize, bool Bold, float SpacingBefore)
{
    public static PdfBlock Heading(string text) => new(text, 18f, true, 0f);

    public static PdfBlock Subheading(string text) => new(text, 13f, true, 18f);

    public static PdfBlock Label(string text) => new(text, 10.5f, false, 8f);

    public static PdfBlock Row(string text) => new(text, 9.5f, false, 2f);
}
