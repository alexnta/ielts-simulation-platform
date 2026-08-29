package com.ielts.report.infrastructure;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A dependency-free PDF writer using the base-14 Helvetica fonts. Enough for the
 * provisional score report — headings, labels and one line per question — and
 * small enough to keep, rather than pulling in a PDF library for four shapes.
 */
public final class ReportPdfWriter {

    private static final float PAGE_WIDTH = 595f;
    private static final float PAGE_HEIGHT = 842f;
    private static final float MARGIN = 50f;

    /** Locale-independent, so a page laid out on one machine matches another. */
    private static final DecimalFormat TWO_DECIMALS =
            new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
    private static final DecimalFormat WHOLE =
            new DecimalFormat("0", DecimalFormatSymbols.getInstance(Locale.ROOT));

    public record PdfBlock(String text, float fontSize, boolean bold, float spacingBefore) {

        public static PdfBlock heading(String text) {
            return new PdfBlock(text, 18f, true, 0f);
        }

        public static PdfBlock subheading(String text) {
            return new PdfBlock(text, 13f, true, 18f);
        }

        public static PdfBlock label(String text) {
            return new PdfBlock(text, 10.5f, false, 8f);
        }

        public static PdfBlock row(String text) {
            return new PdfBlock(text, 9.5f, false, 2f);
        }
    }

    public record ReportPdfDocument(List<PdfBlock> blocks) {
    }

    private ReportPdfWriter() {
    }

    public static byte[] write(ReportPdfDocument document) {
        List<List<PdfBlock>> pages = paginate(document.blocks());
        List<byte[]> contents = pages.stream().map(ReportPdfWriter::encodeContent).toList();

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        List<Integer> objectOffsets = new ArrayList<>();
        append(output, "%PDF-1.4\n");

        int objectId = 1;
        int catalogId = objectId++;
        int pagesId = objectId++;
        List<Integer> pageIds = new ArrayList<>();
        for (int index = 0; index < pages.size(); index++) {
            pageIds.add(objectId++);
        }
        int f1Id = objectId++;
        int f2Id = objectId++;
        List<Integer> contentIds = new ArrayList<>();
        for (int index = 0; index < contents.size(); index++) {
            contentIds.add(objectId++);
        }

        objectOffsets.add(output.size());
        append(output, catalogId + " 0 obj\n<< /Type /Catalog /Pages " + pagesId + " 0 R >>\nendobj\n");

        objectOffsets.add(output.size());
        StringBuilder kids = new StringBuilder();
        for (int index = 0; index < pageIds.size(); index++) {
            if (index > 0) {
                kids.append(' ');
            }
            kids.append(pageIds.get(index)).append(" 0 R");
        }
        append(output, pagesId + " 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + pageIds.size()
                + " >>\nendobj\n");

        for (int index = 0; index < pageIds.size(); index++) {
            objectOffsets.add(output.size());
            append(output, pageIds.get(index) + " 0 obj\n<< /Type /Page /Parent " + pagesId
                    + " 0 R /MediaBox [0 0 " + WHOLE.format(PAGE_WIDTH) + " " + WHOLE.format(PAGE_HEIGHT)
                    + "] /Resources << /Font << /F1 " + f1Id + " 0 R /F2 " + f2Id + " 0 R >> >> /Contents "
                    + contentIds.get(index) + " 0 R >>\nendobj\n");
        }

        objectOffsets.add(output.size());
        append(output, f1Id + " 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");
        objectOffsets.add(output.size());
        append(output, f2Id + " 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n");

        for (int index = 0; index < contentIds.size(); index++) {
            byte[] bytes = contents.get(index);
            objectOffsets.add(output.size());
            append(output, contentIds.get(index) + " 0 obj\n<< /Length " + bytes.length + " >>\nstream\n");
            output.writeBytes(bytes);
            append(output, "\nendstream\nendobj\n");
        }

        int xrefOffset = output.size();
        append(output, "xref\n0 " + objectId + "\n");
        append(output, "0000000000 65535 f \n");
        for (int offset : objectOffsets) {
            append(output, String.format(Locale.ROOT, "%010d 00000 n \n", offset));
        }
        append(output, "trailer\n<< /Size " + objectId + " /Root " + catalogId
                + " 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n");

        return output.toByteArray();
    }

    private static List<List<PdfBlock>> paginate(List<PdfBlock> blocks) {
        List<List<PdfBlock>> pages = new ArrayList<>();
        pages.add(new ArrayList<>());
        float used = MARGIN;

        for (PdfBlock block : blocks) {
            float height = block.fontSize() + block.spacingBefore();
            if (used + height > PAGE_HEIGHT - MARGIN && !pages.get(pages.size() - 1).isEmpty()) {
                pages.add(new ArrayList<>());
                used = MARGIN;
            }
            pages.get(pages.size() - 1).add(block);
            used += height;
        }

        return pages;
    }

    private static byte[] encodeContent(List<PdfBlock> blocks) {
        StringBuilder content = new StringBuilder();
        float y = PAGE_HEIGHT - MARGIN;
        for (PdfBlock block : blocks) {
            y -= block.spacingBefore();
            float baseline = y - block.fontSize() * 0.8f;
            String font = block.bold() ? "/F2" : "/F1";
            content.append("BT ").append(font).append(' ').append(TWO_DECIMALS.format(block.fontSize()))
                    .append(" Tf ").append(TWO_DECIMALS.format(MARGIN)).append(' ')
                    .append(TWO_DECIMALS.format(baseline)).append(" Td (")
                    .append(escape(block.text())).append(") Tj ET\n");
            y -= block.fontSize();
        }
        return content.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * The base-14 fonts have no glyphs beyond Latin-1, and the report is written
     * in ASCII, so anything else becomes '?' rather than a broken glyph.
     */
    private static String escape(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '\\' -> builder.append("\\\\");
                case '(' -> builder.append("\\(");
                case ')' -> builder.append("\\)");
                default -> builder.append(character < 32 || character > 126 ? '?' : character);
            }
        }
        return builder.toString();
    }

    private static void append(ByteArrayOutputStream output, String text) {
        output.writeBytes(text.getBytes(StandardCharsets.US_ASCII));
    }
}
