package com.rentease.ai;

/**
 * An uploaded file ready to send to the AI: either raw bytes with their type (images and
 * PDFs, which the model reads itself) or text taken out of the file (spreadsheets, CSV, notes).
 */
public record AiFile(String mimeType, byte[] bytes, String text) {

    public static AiFile binary(String mimeType, byte[] bytes) {
        return new AiFile(mimeType, bytes, null);
    }

    public static AiFile text(String text) {
        return new AiFile(null, null, text);
    }

    public boolean isText() {
        return text != null;
    }
}
