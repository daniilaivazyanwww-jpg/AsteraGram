/*

 AsteraGram: profile banner (video), ported from Telegyou.

 Licensed under the GNU GPL v. 3 or later.

*/

package com.asteragram.messenger.banner;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.util.LruCache;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

import java.io.File;
import java.util.ArrayList;

/**
 * Video banner: the clip is decoded once into a small set of downscaled frames
 * and the frames are looped on the profile header canvas like a plain picture.
 */
public class BannerVideo {

    public static final long MAX_DURATION_MS = 6000;
    public static final int MAX_VIDEO_BYTES = 4 * 1024 * 1024;

    private static final int TARGET_FPS = 18;
    private static final int FRAME_INTERVAL_MS = 1000 / TARGET_FPS;
    private static final int FRAME_MAX_WIDTH = 400;
    private static final int MAX_FRAMES = (int) (MAX_DURATION_MS / FRAME_INTERVAL_MS);

    /** Key of the own profile banner (real Telegram user ids are positive). */
    public static final long SELF_KEY = -1L;

    public static class Anim {
        Bitmap[] frames;
        int frameDelayMs;
        final long startedAt = System.currentTimeMillis();

        public int getFrameDelayMs() {
            return frameDelayMs;
        }

        public Bitmap frameFor(long now) {
            if (frames == null || frames.length == 0) {
                return null;
            }
            if (frames.length == 1) {
                return frames[0];
            }
            long loop = frames.length * (long) frameDelayMs;
            long elapsed = (now - startedAt) % loop;
            if (elapsed < 0) {
                elapsed += loop;
            }
            int idx = (int) (elapsed / frameDelayMs);
            if (idx < 0 || idx >= frames.length) {
                idx = 0;
            }
            return frames[idx];
        }

        void recycle() {
            if (frames == null) {
                return;
            }
            for (Bitmap b : frames) {
                if (b != null && !b.isRecycled()) {
                    b.recycle();
                }
            }
            frames = null;
        }
    }

    private static final LruCache<Long, Anim> CACHE = new LruCache<Long, Anim>(3) {
        @Override
        protected void entryRemoved(boolean evicted, Long key, Anim oldValue, Anim newValue) {
            if (oldValue != null && oldValue != newValue) {
                oldValue.recycle();
            }
        }
    };

    public static Anim get(long key) {
        return CACHE.get(key);
    }

    public static void put(long key, Anim anim) {
        if (anim != null) {
            CACHE.put(key, anim);
        }
    }

    public static void invalidate(long key) {
        CACHE.remove(key);
    }

    /** null when the clip is fine, otherwise a message for the user. */
    public static String validate(File file) {
        if (file == null || !file.exists() || file.length() <= 0) {
            return LocaleController.getString(R.string.AsteraBannerErrorVideo);
        }
        if (file.length() > MAX_VIDEO_BYTES) {
            return LocaleController.formatString(R.string.AsteraBannerErrorVideoHeavy, MAX_VIDEO_BYTES / 1024 / 1024);
        }
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long duration = durStr != null ? Long.parseLong(durStr) : 0;
            if (duration <= 0) {
                return LocaleController.getString(R.string.AsteraBannerErrorVideo);
            }
            if (duration > MAX_DURATION_MS + 500) {
                return LocaleController.formatString(R.string.AsteraBannerErrorVideoLong, (int) (MAX_DURATION_MS / 1000));
            }
        } catch (Throwable t) {
            FileLog.e(t);
            return LocaleController.getString(R.string.AsteraBannerErrorVideo);
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Heavy, call from a background thread only. */
    public static Anim decode(File file) {
        if (file == null || !file.exists()) {
            return null;
        }
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long duration = durStr != null ? Long.parseLong(durStr) : 0;
            if (duration <= 0) {
                return null;
            }
            long useDuration = Math.min(duration, MAX_DURATION_MS);
            int frameCount = Math.max(1, Math.min(MAX_FRAMES, (int) (useDuration / FRAME_INTERVAL_MS)));
            ArrayList<Bitmap> frames = new ArrayList<>(frameCount);
            for (int i = 0; i < frameCount; i++) {
                long t = (long) i * FRAME_INTERVAL_MS;
                Bitmap full;
                try {
                    full = mmr.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                    if (full == null) {
                        full = mmr.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    }
                } catch (Throwable t2) {
                    full = null;
                }
                if (full == null) {
                    continue;
                }
                frames.add(downscale(full));
            }
            if (frames.isEmpty()) {
                return null;
            }
            Anim a = new Anim();
            a.frames = frames.toArray(new Bitmap[0]);
            a.frameDelayMs = FRAME_INTERVAL_MS;
            return a;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }

    /** First frame, used as the still cover of a video banner. */
    public static Bitmap posterFrame(File file) {
        if (file == null || !file.exists()) {
            return null;
        }
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(file.getAbsolutePath());
            Bitmap b = mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            return b != null ? downscale(b) : null;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Bitmap downscale(Bitmap full) {
        if (full.getWidth() <= FRAME_MAX_WIDTH) {
            return full;
        }
        int w = FRAME_MAX_WIDTH;
        int h = Math.max(1, Math.round(full.getHeight() * (w / (float) full.getWidth())));
        Bitmap small = Bitmap.createScaledBitmap(full, w, h, true);
        if (small != full) {
            full.recycle();
        }
        return small;
    }
}
