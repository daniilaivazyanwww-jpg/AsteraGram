/*

 AsteraGram: profile banner, ported from Telegyou.

 Licensed under the GNU GPL v. 3 or later.

*/

package com.asteragram.messenger.banner;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/** Own profile banner (local copy on the phone) and banner drawing. */
public class ProfileBanner {

    private static Bitmap cache;
    private static boolean loaded;
    private static Boolean hasVideoCache;
    private static volatile boolean decodingSelfVideo;
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Paint SHADE = new Paint();
    private static final Rect SRC = new Rect();
    private static final RectF DST = new RectF();

    private static File file() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "asteragram_banner.jpg");
    }

    private static File videoFile() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "asteragram_banner.mp4");
    }

    /** Video banner file for the upload, or null when no video is chosen. */
    public static File getVideoFile() {
        return hasVideo() ? videoFile() : null;
    }

    public static synchronized boolean hasVideo() {
        if (hasVideoCache == null) {
            hasVideoCache = videoFile().exists() && videoFile().length() > 0;
        }
        return hasVideoCache;
    }

    /** Copies the chosen clip and updates the still cover with its first frame. */
    public static synchronized boolean saveVideo(File src) {
        if (src == null || !src.exists()) {
            return false;
        }
        try {
            File dst = videoFile();
            File tmp = new File(dst.getAbsolutePath() + ".tmp");
            copy(src, tmp);
            if (!tmp.renameTo(dst)) {
                tmp.delete();
                return false;
            }
            hasVideoCache = true;
            BannerVideo.invalidate(BannerVideo.SELF_KEY);
            Bitmap poster = BannerVideo.posterFrame(dst);
            if (poster != null) {
                save(poster);
            }
            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public static synchronized void removeVideo() {
        hasVideoCache = false;
        BannerVideo.invalidate(BannerVideo.SELF_KEY);
        try {
            videoFile().delete();
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static void copy(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src); FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    public static synchronized Bitmap get() {
        if (!loaded) {
            loaded = true;
            try {
                if (file().exists()) {
                    cache = BitmapFactory.decodeFile(file().getAbsolutePath());
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
        return cache;
    }

    /** Saves a photo banner. A new photo replaces an older video banner. */
    public static synchronized boolean savePhoto(Bitmap b) {
        if (b == null) {
            return false;
        }
        removeVideo();
        return save(b);
    }

    private static synchronized boolean save(Bitmap b) {
        if (b == null) {
            return false;
        }
        try {
            File tmp = new File(file().getAbsolutePath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                b.compress(Bitmap.CompressFormat.JPEG, 90, out);
            }
            if (!tmp.renameTo(file())) {
                return false;
            }
            cache = b;
            loaded = true;
            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public static synchronized void remove() {
        cache = null;
        loaded = true;
        try {
            file().delete();
        } catch (Throwable t) {
            FileLog.e(t);
        }
        removeVideo();
    }

    /** Draws the own banner in the profile header; fade 0..1 is how much it is hidden under media. */
    public static void draw(View view, Canvas canvas, int width, int height, float fade) {
        if (hasVideo()) {
            BannerVideo.Anim anim = BannerVideo.get(BannerVideo.SELF_KEY);
            if (anim == null) {
                requestSelfDecode(view);
            } else {
                Bitmap frame = anim.frameFor(System.currentTimeMillis());
                if (frame != null) {
                    drawBitmap(canvas, frame, width, height, fade);
                    if (view != null && fade < 1f) {
                        view.postInvalidateDelayed(anim.getFrameDelayMs());
                    }
                    return;
                }
            }
        }
        drawBitmap(canvas, get(), width, height, fade);
    }

    private static void requestSelfDecode(final View view) {
        if (decodingSelfVideo) {
            return;
        }
        decodingSelfVideo = true;
        final File f = videoFile();
        Utilities.globalQueue.postRunnable(() -> {
            BannerVideo.Anim a = BannerVideo.decode(f);
            decodingSelfVideo = false;
            if (a != null) {
                BannerVideo.put(BannerVideo.SELF_KEY, a);
                if (view != null) {
                    AndroidUtilities.runOnUIThread(view::invalidate);
                }
            }
        });
    }

    public static void drawBitmap(Canvas canvas, Bitmap b, int width, int height, float fade) {
        if (b == null || b.isRecycled() || width <= 0 || height <= 0) {
            return;
        }
        int alpha = (int) (255 * Math.max(0f, Math.min(1f, 1f - fade)));
        if (alpha <= 0) {
            return;
        }
        float scale = Math.max(width / (float) b.getWidth(), height / (float) b.getHeight());
        int sw = Math.max(1, Math.min(b.getWidth(), Math.round(width / scale)));
        int sh = Math.max(1, Math.min(b.getHeight(), Math.round(height / scale)));
        int sx = (b.getWidth() - sw) / 2;
        int sy = (b.getHeight() - sh) / 2;
        SRC.set(sx, sy, sx + sw, sy + sh);
        DST.set(0, 0, width, height);
        PAINT.setAlpha(alpha);
        canvas.drawBitmap(b, SRC, DST, PAINT);
        // darken a little so the name and status stay readable on any picture
        SHADE.setColor((int) (alpha * 0.34f) << 24);
        canvas.drawRect(DST, SHADE);
    }
}
