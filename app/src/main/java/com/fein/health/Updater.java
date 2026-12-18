package com.fein.health;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * In-app updates from Fein's own GitHub repo.
 *
 * The app fetches version.json (a few hundred bytes) and, only if Fein
 * taps install, downloads FeinHealth.apk from the same repo. No health
 * data is ever sent anywhere; the only network traffic is these two
 * downloads from raw.githubusercontent.com. Android itself rejects an
 * update signed with a different key, and the SHA-256 in version.json
 * is verified before installing.
 */
public class Updater {

    public static final String VERSION_URL =
            "https://raw.githubusercontent.com/seenByYx/fein-health/main/version.json";

    public static class Info {
        public int versionCode;
        public String versionName = "";
        public String apkUrl = "";
        /** "base64" when the APK is published as a .b64 text file. */
        public String encoding = "";
        public String sha256 = "";
        public String notes = "";
    }

    public interface Callback {
        void onResult(Info info, String error);
    }

    public static boolean isNewer(int remoteCode, int currentCode) {
        return remoteCode > currentCode;
    }

    public static int currentVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28
                    ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String currentVersionName(Context ctx) {
        try {
            return ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Background check; callback runs on the calling thread's handler via post. */
    public static void checkAsync(final android.app.Activity activity,
                                  final Callback cb) {
        new Thread(() -> {
            Info info = null;
            String error = null;
            try {
                info = fetchInfo();
            } catch (Exception e) {
                error = friendlyError(e);
            }
            final Info fInfo = info;
            final String fError = error;
            activity.runOnUiThread(() -> cb.onResult(fInfo, fError));
        }).start();
    }

    static Info fetchInfo() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(VERSION_URL).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);
        conn.setRequestProperty("User-Agent", "FeinHealth");
        int code = conn.getResponseCode();
        if (code == 404) {
            throw new Exception("update server not set up yet");
        }
        if (code != 200) throw new Exception("server said " + code);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        } finally {
            conn.disconnect();
        }
        JSONObject j = new JSONObject(sb.toString());
        Info info = new Info();
        info.versionCode = j.optInt("versionCode", 0);
        info.versionName = j.optString("versionName", "");
        info.apkUrl = j.optString("apkUrl", "");
        info.encoding = j.optString("encoding", "");
        info.sha256 = j.optString("sha256", "");
        info.notes = j.optString("notes", "");
        if (info.versionCode <= 0 || info.apkUrl.isEmpty()) {
            throw new Exception("bad update info");
        }
        return info;
    }

    private static String friendlyError(Exception e) {
        String m = e.getMessage();
        if (m == null) m = e.getClass().getSimpleName();
        if (m.contains("Unable to resolve host") || m.contains("failed to connect")) {
            return "no internet connection";
        }
        return m;
    }

    /** Download the APK to cache and verify its SHA-256 if one is published. */
    public static File download(Context ctx, Info info) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(info.apkUrl).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "FeinHealth");
        conn.setInstanceFollowRedirects(true);
        int code = conn.getResponseCode();
        if (code != 200) throw new Exception("download failed, server said " + code);
        File out = new File(ctx.getCacheDir(), "FeinHealth-update.apk");
        try {
            if ("base64".equalsIgnoreCase(info.encoding)) {
                // APK published as base64 text (FeinHealth.apk.b64) in the repo.
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line.trim());
                }
                byte[] apkBytes = android.util.Base64.decode(
                        sb.toString(), android.util.Base64.DEFAULT);
                try (OutputStream os = new FileOutputStream(out)) {
                    os.write(apkBytes);
                }
            } else {
                try (InputStream in = conn.getInputStream();
                     OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        } finally {
            conn.disconnect();
        }
        if (out.length() < 10000) throw new Exception("downloaded file looks incomplete");
        if (!info.sha256.isEmpty()) {
            String actual = sha256Hex(out);
            if (!actual.equalsIgnoreCase(info.sha256.trim())) {
                //noinspection ResultOfMethodCallIgnored
                out.delete();
                throw new Exception("downloaded file failed its safety check");
            }
        }
        return out;
    }

    static String sha256Hex(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** Hand the APK to Android's installer; user confirms in system UI. */
    public static void install(Context ctx, File apk) throws Exception {
        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("FeinHealth.apk", 0, apk.length())) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent intent = new Intent(ctx, UpdateInstallReceiver.class);
            intent.setAction("com.fein.health.UPDATE_INSTALL");
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, sessionId, intent, flags);
            session.commit(pi.getIntentSender());
        }
    }
}
