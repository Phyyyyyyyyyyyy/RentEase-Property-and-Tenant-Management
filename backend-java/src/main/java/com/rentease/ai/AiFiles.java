package com.rentease.ai;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.rentease.http.ApiException;
import com.rentease.http.UploadedFile;
import com.rentease.media.ImageType;

/**
 * Turns an upload into something the AI can read, deciding the type from the file's contents
 * (not just its name): a photo or PDF is sent as it is; an Excel workbook (.xlsx), CSV or text
 * file is turned into text first. Anything else is refused with a form error.
 */
public final class AiFiles {
    public static final long MAX_BYTES = 5L * 1024 * 1024;
    static final int MAX_TEXT_CHARS = 20_000;
    static final int MAX_SHEETS = 5;
    static final int MAX_ROWS = 300;

    private static final Map<String, String> IMAGE_MIME = Map.of("jpg", "image/jpeg", "png", "image/png", "webp", "image/webp");
    private static final byte[] ZIP = {0x50, 0x4b, 0x03, 0x04};
    private static final byte[] OLE = {(byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0, (byte) 0xa1, (byte) 0xb1, 0x1a, (byte) 0xe1};

    private AiFiles() {}

    /**
     * The upload in `field` ready for the AI. `documents` also allows PDFs, spreadsheets and
     * text; otherwise only photos are accepted. `kinds` describes what is accepted, for the error.
     */
    public static AiFile read(UploadedFile file, String field, boolean documents, String kinds) {
        if (file == null || file.size() == 0) throw ApiException.formError(field, "Choose a file.");
        if (file.size() > MAX_BYTES) throw ApiException.formError(field, "The file must be 5 MB or smaller.");
        byte[] b = file.bytes();
        String kind = ImageType.of(b);
        String image = kind == null ? null : IMAGE_MIME.get(kind);
        if (image != null) return AiFile.binary(image, b);
        if (documents) {
            String name = file.originalName() == null ? "" : file.originalName().toLowerCase();
            if (startsWith(b, "%PDF-".getBytes(StandardCharsets.ISO_8859_1))) return AiFile.binary("application/pdf", b);
            if (name.endsWith(".xlsx") && startsWith(b, ZIP)) {
                String text = spreadsheetText(b);
                if (text.isEmpty()) {
                    throw ApiException.formError(field, "Couldn't read that spreadsheet. Check that it isn't empty or password-protected.");
                }
                return AiFile.text(text);
            }
            if (name.endsWith(".xls") && startsWith(b, OLE)) {
                throw ApiException.formError(field,
                    "This is an old Excel file (.xls). In Excel, choose File > Save As > Excel Workbook (.xlsx), then upload that.");
            }
            if ((name.endsWith(".txt") || name.endsWith(".csv") || name.endsWith(".md")) && !contains(b, (byte) 0)) {
                String text = cap(new String(b, StandardCharsets.UTF_8)).strip();
                if (!text.isEmpty()) return AiFile.text(text);
            }
        }
        throw ApiException.formError(field, "Upload " + kinds + ".");
    }

    /** Each sheet's rows as tab-separated text (only the first few sheets and rows), or "" if unreadable. */
    static String spreadsheetText(byte[] bytes) {
        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            DataFormatter format = new DataFormatter();
            List<String> parts = new ArrayList<>();
            for (int s = 0; s < Math.min(MAX_SHEETS, workbook.getNumberOfSheets()); s++) {
                Sheet sheet = workbook.getSheetAt(s);
                List<String> lines = new ArrayList<>();
                for (Row row : sheet) {
                    if (row.getRowNum() >= MAX_ROWS) break;
                    List<String> cells = new ArrayList<>();
                    for (int c = 0; c < Math.max(0, row.getLastCellNum()); c++) {
                        Cell cell = row.getCell(c);
                        cells.add(cell == null ? "" : format.formatCellValue(cell).replaceAll("\\s+", " ").strip());
                    }
                    if (cells.stream().anyMatch(x -> !x.isEmpty())) lines.add(String.join("\t", cells));
                }
                if (!lines.isEmpty()) parts.add("Sheet: " + sheet.getSheetName() + "\n" + String.join("\n", lines));
            }
            return cap(String.join("\n\n", parts)).strip();
        } catch (Exception e) {
            // Corrupt, encrypted or suspicious (POI refuses zip bombs) workbooks are just "unreadable".
            return "";
        }
    }

    private static String cap(String text) {
        return text.length() > MAX_TEXT_CHARS ? text.substring(0, MAX_TEXT_CHARS) : text;
    }

    private static boolean startsWith(byte[] b, byte[] prefix) {
        return b.length >= prefix.length && Arrays.equals(Arrays.copyOf(b, prefix.length), prefix);
    }

    private static boolean contains(byte[] b, byte value) {
        for (byte x : b) if (x == value) return true;
        return false;
    }
}
