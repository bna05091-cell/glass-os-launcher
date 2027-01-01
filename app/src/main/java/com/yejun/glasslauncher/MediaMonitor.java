package com.yejun.glasslauncher;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.List;

/**
 * Read-only window into the currently playing media session (YouTube Music, Spotify, Melon,
 * Samsung Music, ...) used by the Dynamic Island, Lock Screen and Control Center cards.
 *
 * Uses MediaSessionManager.getActiveSessions() with the app's own NotificationListenerService
 * component (the same "알림 접근" permission that drives badges). Everything is guarded: when the
 * permission is missing, there is no session, or any OEM call throws, {@link #current(Context)}
 * simply returns null and the UI falls back to its idle state. Nothing is stored or sent anywhere.
 *
 * Transport actions reuse the global media key events via AudioManager (no audio data is read).
 */
public final class MediaMonitor {

    private MediaMonitor() { }

    /** Immutable snapshot of the active media session. */
    public static final class Snapshot {
        public final String title;
        public final String artist;
        public final String packageName;
        public final boolean playing;
        public final Bitmap art;

        Snapshot(String title, String artist, String packageName, boolean playing, Bitmap art) {
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.packageName = packageName == null ? "" : packageName;
            this.playing = playing;
            this.art = art;
        }

        public boolean hasText() {
            return title != null && !title.isEmpty();
        }
    }

    private static final long TTL_MS = 550L;
    private static Snapshot cached = null;
    private static long cachedAt = 0L;
    private static Bitmap lastScaledArt = null;
    private static String lastArtKey = "";

    /** Returns the current active session snapshot (cached ~0.5s) or null when nothing is playing. */
    public static Snapshot current(Context ctx) {
        if (ctx == null) return null;
        long now = SystemClock.elapsedRealtime();
        if (now - cachedAt < TTL_MS) return cached;
        cachedAt = now;
        cached = query(ctx);
        return cached;
    }

    /** Force the next {@link #current(Context)} call to re-read the session. */
    public static void invalidate() {
        cachedAt = 0L;
    }

    private static Snapshot query(Context ctx) {
        try {
            if (!BadgeStore.isListenerEnabled(ctx)) return null;
            MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm == null) return null;
            ComponentName cn = new ComponentName(ctx.getApplicationContext(), BadgeNotificationListener.class);
            List<MediaController> sessions = msm.getActiveSessions(cn);
            if (sessions == null || sessions.isEmpty()) return null;

            MediaController best = null;
            boolean bestPlaying = false;
            for (MediaController ctrl : sessions) {
                if (ctrl == null) continue;
                String t = titleOf(ctrl);
                if (t == null || t.isEmpty()) continue;
                boolean playing = false;
                try {
                    PlaybackState ps = ctrl.getPlaybackState();
                    playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                } catch (Throwable ignored) { }
                if (playing) {
                    best = ctrl;
                    bestPlaying = true;
                    break;
                }
                if (best == null) best = ctrl;
            }
            if (best == null) return null;

            MediaMetadata md = best.getMetadata();
            String title = md == null ? null : firstNonEmpty(
                    md.getString(MediaMetadata.METADATA_KEY_TITLE),
                    md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            String artist = md == null ? null : firstNonEmpty(
                    md.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
            if (title == null) title = "";
            if (artist == null) artist = "";
            Bitmap art = artOf(best, md, title);
            return new Snapshot(title, artist, best.getPackageName(), bestPlaying, art);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String titleOf(MediaController ctrl) {
        try {
            MediaMetadata md = ctrl.getMetadata();
            if (md == null) return null;
            return firstNonEmpty(md.getString(MediaMetadata.METADATA_KEY_TITLE),
                    md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        } catch (Throwable t) {
            return null;
        }
    }

    private static String firstNonEmpty(String... vals) {
        if (vals == null) return null;
        for (String v : vals) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    private static Bitmap artOf(MediaController ctrl, MediaMetadata md, String title) {
        try {
            String key = (ctrl.getPackageName() == null ? "" : ctrl.getPackageName()) + "|" + (title == null ? "" : title);
            Bitmap b = null;
            if (md != null) {
                try { b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART); } catch (Throwable ignored) { }
                if (b == null) { try { b = md.getBitmap(MediaMetadata.METADATA_KEY_ART); } catch (Throwable ignored) { } }
                if (b == null) { try { b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON); } catch (Throwable ignored) { } }
            }
            if (b == null) return null;
            if (key.equals(lastArtKey) && lastScaledArt != null && !lastScaledArt.isRecycled()) return lastScaledArt;
            Bitmap scaled = b;
            try {
                int max = 144;
                if (b.getWidth() > max || b.getHeight() > max) {
                    float scale = Math.min(max / (float) b.getWidth(), max / (float) b.getHeight());
                    int w = Math.max(1, Math.round(b.getWidth() * scale));
                    int h = Math.max(1, Math.round(b.getHeight() * scale));
                    scaled = Bitmap.createScaledBitmap(b, w, h, true);
                }
            } catch (Throwable ignored) { scaled = b; }
            lastArtKey = key;
            lastScaledArt = scaled;
            return scaled;
        } catch (Throwable t) {
            return null;
        }
    }

    /** what: 0 = previous, 1 = play/pause, 2 = next. Uses global media key events. */
    public static void control(Context ctx, int what) {
        if (ctx == null) return;
        int key = what == 0 ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                : (what == 1 ? KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE : KeyEvent.KEYCODE_MEDIA_NEXT);
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        } catch (Throwable ignored) { }
        invalidate();
    }
}
