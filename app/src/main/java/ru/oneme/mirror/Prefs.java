package ru.oneme.mirror;

import android.content.Context;
import android.content.SharedPreferences;

/** Pairing settings shared by sender/receiver modes (only one mode is used per phone). */
public final class Prefs {
    public static final String MAX_PACKAGE = "ru.oneme.app";

    private Prefs() {}

    public static SharedPreferences get(Context ctx) {
        return ctx.getSharedPreferences("oneme_mirror", Context.MODE_PRIVATE);
    }

    /** Normalized on read too, so pairs saved by older builds (empty server) still pair. */
    public static String server(Context ctx) {
        return Api.normalizeServer(get(ctx).getString("server", ""));
    }
    public static String code(Context ctx) { return get(ctx).getString("code", "").trim().replaceAll("\\s+", ""); }
    public static String secret(Context ctx) {
        return get(ctx).getString("secret", "").trim().replaceAll("\\s+", "")
                .toLowerCase(java.util.Locale.US);
    }
    public static String cursor(Context ctx) { return get(ctx).getString("cursor", ""); }

    public static void setCursor(Context ctx, String cursor) {
        get(ctx).edit().putString("cursor", cursor).apply();
    }

    public static long nextLocalSeq(Context ctx) {
        long seq = get(ctx).getLong("local_seq", 0) + 1;
        get(ctx).edit().putLong("local_seq", seq).apply();
        return seq;
    }

    public static boolean isPaired(Context ctx) {
        // server() is never empty after normalization (empty means public ntfy),
        // so a hand-entered code+secret with a blank server field still pairs.
        return !code(ctx).isEmpty() && !secret(ctx).isEmpty();
    }

    public static void savePair(Context ctx, String server, String code, String secret) {
        get(ctx).edit()
                .putString("server", Api.normalizeServer(server))
                .putString("code", code == null ? "" : code.trim().replaceAll("\\s+", ""))
                .putString("secret", secret == null ? ""
                        : secret.trim().replaceAll("\\s+", "").toLowerCase(java.util.Locale.US))
                .apply();
    }

    public static void resetPairCursor(Context ctx) {
        get(ctx).edit().putString("cursor", "").apply();
    }
}
