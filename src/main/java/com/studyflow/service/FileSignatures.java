package com.studyflow.service;

import com.studyflow.exception.ApiExceptions;

/** Magic-byte check: file content must really be the declared PDF/image type. */
public final class FileSignatures {
    private FileSignatures() {}

    public static void requireMatches(byte[] data, String type) {
        if (!matches(data, type)) {
            throw new ApiExceptions.BadRequest(
                    "This file does not look like a real PDF or image. Please upload a genuine file.");
        }
    }

    public static boolean matches(byte[] d, String type) {
        if (d == null || d.length < 5 || type == null) return false;
        if ("image/webp".equalsIgnoreCase(type.trim()) && d.length < 12) return false;
        return switch (type.toLowerCase().trim()) {
            case "application/pdf" -> d[0] == '%' && d[1] == 'P' && d[2] == 'D' && d[3] == 'F' && d[4] == '-';
            case "image/png" -> (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G';
            case "image/jpeg", "image/jpg" -> (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF;
            case "image/webp" -> d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F'
                    && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P';
            default -> false;
        };
    }
}
