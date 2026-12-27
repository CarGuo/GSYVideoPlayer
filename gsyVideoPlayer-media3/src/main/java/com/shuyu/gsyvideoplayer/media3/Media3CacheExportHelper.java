package com.shuyu.gsyvideoplayer.media3;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.cache.Cache;

import java.io.File;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.util.Map;

@UnstableApi
public class Media3CacheExportHelper {
    public static boolean isCompleteMp4Cache(Cache cache, String videoUrl) {
        return isCompleteMp4Cache(cache, videoUrl, null);
    }

    /** Post-15.0.0 #4218: byte coverage is mandatory. A percentage cannot detect holes. */
    public static boolean isCompleteMp4Cache(Cache cache, String videoUrl, Map<String, String> headers) {
        return videoUrl != null && !videoUrl.isEmpty()
            && ExoSourceManager.complete(cache, ExoSourceManager.buildCacheKey(videoUrl, headers));
    }

    /** A valid segment type is a header, but a segment alone is not a standalone movie. */
    public static boolean verifyMp4Header(File file) {
        return verifyBoxes(file, false);
    }

    static boolean verifyStandaloneMp4(File file) {
        return verifyBoxes(file, true);
    }

    // 16.0.0 / #4218: skip padding and large media payloads by offset. Every
    // declared size, including 64-bit sizes, must fit its enclosing box.
    private static boolean verifyBoxes(File file, boolean standalone) {
        if (file == null || !file.isFile()) return false;
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long limit = input.length();
            boolean brand = false;
            boolean movie = false;
            boolean fragment = false;
            boolean fragmentedMovie = false;
            boolean media = false;
            for (long position = 0; position < limit;) {
                Box box = new Box(input, position, limit);
                switch (box.type) {
                    case 0x66747970: // ftyp
                    case 0x73747970: // styp
                        if (box.size() < 8 || box.size() % 4 != 0) return false;
                        if (input.readInt() == 0) return false;
                        brand = true;
                        break;
                    case 0x6d6f6f76: // moov
                        fragmentedMovie = box.child(input, 0x6d766578) != null; // mvex
                        movie = hasVideoTrack(input, box, fragmentedMovie);
                        break;
                    case 0x6d6f6f66: // moof
                        fragment |= hasFragmentSamples(input, box);
                        break;
                    case 0x6d646174: // mdat
                        media |= box.size() > 0;
                        break;
                    default:
                        // free, wide, skip, uuid and other boxes are not proof of media.
                        break;
                }
                position = box.end;
            }
            return (!standalone && brand) || (movie && media && (!fragmentedMovie || fragment));
        } catch (IOException malformed) {
            return false;
        }
    }

    private static boolean hasFragmentSamples(RandomAccessFile input, Box fragment) throws IOException {
        for (long position = fragment.payload; position < fragment.end;) {
            Box track = new Box(input, position, fragment.end);
            if (track.type == 0x74726166) { // traf
                Box run = track.child(input, 0x7472756e); // trun
                if (run != null && run.size() >= 8) {
                    input.seek(run.payload + 4);
                    if (input.readInt() != 0) return true;
                }
            }
            position = track.end;
        }
        return false;
    }

    private static boolean hasVideoTrack(RandomAccessFile input, Box movie, boolean fragmented) throws IOException {
        boolean header = false;
        boolean video = false;
        for (long position = movie.payload; position < movie.end;) {
            Box box = new Box(input, position, movie.end);
            if (box.type == 0x6d766864 && box.size() >= 100) header = true; // mvhd
            if (box.type == 0x7472616b) { // trak
                Box trackHeader = box.child(input, 0x746b6864); // tkhd
                Box media = box.child(input, 0x6d646961); // mdia
                if (trackHeader != null && trackHeader.size() >= 84 && media != null) {
                    video |= hasVideoSamples(input, media, fragmented);
                }
            }
            position = box.end;
        }
        return header && video;
    }

    private static boolean hasVideoSamples(RandomAccessFile input, Box media, boolean fragmented) throws IOException {
        Box mediaHeader = media.child(input, 0x6d646864); // mdhd
        if (mediaHeader == null || mediaHeader.size() < 24) return false;
        Box handler = media.child(input, 0x68646c72); // hdlr
        if (handler == null || handler.size() < 12) return false;
        input.seek(handler.payload + 8);
        if (input.readInt() != 0x76696465) return false; // vide
        Box info = media.child(input, 0x6d696e66); // minf
        Box table = info == null ? null : info.child(input, 0x7374626c); // stbl
        Box descriptions = table == null ? null : table.child(input, 0x73747364); // stsd
        if (descriptions == null || descriptions.size() < 16) return false;
        if (!fragmented) {
            Box sizes = table.child(input, 0x7374737a); // stsz
            if (sizes == null) sizes = table.child(input, 0x73747a32); // stz2
            if (sizes == null || sizes.size() < 12) return false;
            input.seek(sizes.payload + 8);
            if (input.readInt() == 0) return false;
        }
        input.seek(descriptions.payload + 4);
        long count = input.readInt() & 0xffffffffL;
        if (count == 0) return false;
        long position = descriptions.payload + 8;
        for (long i = 0; i < count; i++) {
            Box entry = new Box(input, position, descriptions.end);
            if (entry.size() < 78) return false; // ISO visual sample entry, before codec configuration
            position = entry.end;
        }
        return position == descriptions.end;
    }

    private static final class Box {
        final int type;
        final long payload;
        final long end;

        Box(RandomAccessFile input, long start, long limit) throws IOException {
            long remaining = limit - start;
            if (remaining < 8) throw new IOException("Missing box header");
            input.seek(start);
            long length = input.readInt() & 0xffffffffL;
            type = input.readInt();
            if (length == 1) {
                if (remaining < 16) throw new IOException("Missing extended box length");
                length = input.readLong();
            } else if (length == 0) {
                length = remaining;
            }
            payload = input.getFilePointer();
            if (length < payload - start || length > remaining) throw new IOException("Invalid box length");
            end = start + length;
        }

        long size() {
            return end - payload;
        }

        Box child(RandomAccessFile input, int wanted) throws IOException {
            for (long position = payload; position < end;) {
                Box child = new Box(input, position, end);
                if (child.type == wanted) return child;
                position = child.end;
            }
            return null;
        }
    }
}
