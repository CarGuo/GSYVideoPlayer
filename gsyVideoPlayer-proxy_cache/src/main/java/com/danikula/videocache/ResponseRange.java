package com.danikula.videocache;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Post-15.0.0 / 16.0.0 N04: validate HTTP byte ranges before appending to cache. */
final class ResponseRange {
    private static final Pattern RANGE = Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+|\\*)", Pattern.CASE_INSENSITIVE);

    private static final Pattern UNSATISFIED = Pattern.compile("bytes \\*/(\\d+)", Pattern.CASE_INSENSITIVE);

    static boolean confirmsEnd(String header, long offset) throws IOException {
        Matcher match = UNSATISFIED.matcher(header == null ? "" : header.trim());
        return match.matches() && contentLength(match.group(1)) == offset;
    }

    static final class Range {
        final long start;
        final long end;
        final long total;

        Range(long start, long end, long total) {
            this.start = start;
            this.end = end;
            this.total = total;
        }
    }

    static long contentLength(String value) throws IOException {
        if (value == null) return -1;
        try {
            long length = Long.parseLong(value.trim());
            if (length >= 0) return length;
        } catch (NumberFormatException ignored) {
        }
        throw new IOException("Invalid content length");
    }

    static Range parse(String header, long offset, long length, boolean allowCappedSlice) throws IOException {
        Matcher match = RANGE.matcher(header == null ? "" : header.trim());
        if (!match.matches()) throw new IOException("Missing or invalid content range");
        long start = contentLength(match.group(1));
        long end = contentLength(match.group(2));
        String totalToken = match.group(3);
        long total = "*".equals(totalToken) ? -1 : contentLength(totalToken);
        // 16.0.0: a chunked slice lacks Content-Length. Check its actual byte
        // count at EOF, and reserve one representable byte for the next offset.
        if (start != offset || end < start || end == Long.MAX_VALUE
            || (length != -1 && length != end - start + 1)
            || (total != -1 && end >= total)
            || (!allowCappedSlice && (total == -1 || end != total - 1))) {
            throw new IOException("Inconsistent content range");
        }
        return new Range(start, end, total);
    }

    static long total(String header, long offset, long length) throws IOException {
        return parse(header, offset, length, false).total;
    }

    static boolean canResume(String saved, String current) {
        if (saved == null || saved.length() < 2 || saved.charAt(0) != '"'
            || saved.charAt(saved.length() - 1) != '"' || !saved.equals(current)) return false;
        for (int i = 1; i < saved.length() - 1; i++) {
            char c = saved.charAt(i);
            if (c < 0x21 || c == '"' || c == 0x7f || c > 0xff) return false;
        }
        return true;
    }

    private ResponseRange() {}
}
