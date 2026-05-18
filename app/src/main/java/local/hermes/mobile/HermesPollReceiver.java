package local.hermes.mobile;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class HermesPollReceiver extends BroadcastReceiver {
    static final String PREFS = "hermes_mobile";
    static final String CHANNEL_EVENTS = "hermes_events";
    static final String KEY_BASE_URL = "base_url";
    static final String KEY_TOKEN = "token";
    static final String KEY_LAST_SESSION_ID = "last_session_id";
    private static final String LAN_FALLBACK_URL = "http://192.168.137.1:18764";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            schedule(context.getApplicationContext());
        }
        PendingResult pending = goAsync();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            try {
                pollSessions(context.getApplicationContext());
            } finally {
                pending.finish();
                executor.shutdown();
            }
        });
    }

    static void schedule(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        Intent intent = new Intent(context, HermesPollReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                3101,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 60_000,
                AlarmManager.INTERVAL_FIFTEEN_MINUTES,
                pendingIntent
        );
    }

    private void pollSessions(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String baseUrl = normalizedPublicUrl(prefs.getString(KEY_BASE_URL, BuildConfig.DEFAULT_HERMES_URL));
        String token = prefs.getString(KEY_TOKEN, BuildConfig.DEFAULT_HERMES_TOKEN);
        if (baseUrl == null || baseUrl.trim().isEmpty()) return;

        try {
            String body = requestWithFallback(baseUrl, token);
            JSONArray sessions = new JSONObject(body).optJSONArray("sessions");
            if (sessions == null || sessions.length() == 0) return;

            JSONObject first = sessions.optJSONObject(0);
            if (first == null) return;
            String latestId = first.optString("id", "");
            if (latestId.isEmpty()) return;

            String previousId = prefs.getString(KEY_LAST_SESSION_ID, "");
            prefs.edit().putString(KEY_LAST_SESSION_ID, latestId).apply();
            if (!previousId.isEmpty() && !previousId.equals(latestId)) {
                String title = first.optString("title", "Новая сессия Hermes");
                String preview = first.optString("preview", "");
                notify(context, "Новая сессия Hermes", title + (preview.isEmpty() ? "" : "\n" + preview));
            }
        } catch (Exception ignored) {
            // Silent polling: foreground UI still shows detailed connection errors.
        }
    }

    private String requestWithFallback(String baseUrl, String token) throws Exception {
        try {
            return request(baseUrl, token);
        } catch (Exception firstError) {
            String fallback = fallbackRoot(baseUrl);
            if (fallback == null || fallback.equals(baseUrl)) {
                throw firstError;
            }
            try {
                return request(fallback, token);
            } catch (Exception secondError) {
                firstError.addSuppressed(secondError);
                throw firstError;
            }
        }
    }

    private String request(String baseUrl, String token) throws Exception {
        String root = baseUrl.trim();
        while (root.endsWith("/")) root = root.substring(0, root.length() - 1);
        HttpURLConnection connection = (HttpURLConnection) new URL(root + "/mobile/sessions?limit=5").openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(20_000);
        connection.setRequestProperty("Accept", "application/json");
        if (token != null && !token.trim().isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + token.trim());
        }
        int code = connection.getResponseCode();
        InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) builder.append(line);
            return builder.toString();
        }
    }

    private String fallbackRoot(String baseUrl) {
        String root = normalizedPublicUrl(baseUrl);
        if (root.isEmpty()) return null;
        if (isLanUrl(root)) return normalizedPublicUrl(BuildConfig.DEFAULT_HERMES_URL);
        return LAN_FALLBACK_URL;
    }

    private static String normalizedPublicUrl(String value) {
        String rootUrl = value == null ? "" : value.trim();
        if (rootUrl.isEmpty()) return "";
        if (!rootUrl.startsWith("http://") && !rootUrl.startsWith("https://")) {
            rootUrl = "https://" + rootUrl;
        }
        while (rootUrl.endsWith("/")) rootUrl = rootUrl.substring(0, rootUrl.length() - 1);
        return rootUrl.trim();
    }

    private static boolean isLocalOnlyUrl(String value) {
        String lower = value == null ? "" : value.trim().toLowerCase(Locale.US);
        return lower.startsWith("http://127.")
                || lower.startsWith("https://127.")
                || lower.startsWith("http://localhost")
                || lower.startsWith("https://localhost")
                || lower.startsWith("http://10.0.2.2")
                || lower.startsWith("https://10.0.2.2");
    }

    private static boolean isLanUrl(String value) {
        String lower = value == null ? "" : value.trim().toLowerCase(Locale.US);
        return lower.contains("192.168.137.1")
                || lower.startsWith("http://192.168.")
                || lower.startsWith("https://192.168.")
                || lower.startsWith("http://10.")
                || lower.startsWith("https://10.")
                || lower.startsWith("http://172.16.")
                || lower.startsWith("https://172.16.");
    }

    private void notify(Context context, String title, String text) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_EVENTS,
                "Hermes: ответы и команды",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Ответы Hermes, результаты Windows-задач и новые сессии.");
        channel.enableVibration(true);
        channel.setShowBadge(true);
        manager.createNotificationChannel(channel);

        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                0,
                open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String clean = shorten(text, 900);
        Notification notification = new Notification.Builder(context, CHANNEL_EVENTS)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(shorten(clean, 90))
                .setStyle(new Notification.BigTextStyle().bigText(clean))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setPriority(Notification.PRIORITY_DEFAULT)
                .build();
        manager.notify(2001, notification);
    }

    private String shorten(String text, int max) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        if (value.length() <= max) return value;
        return value.substring(0, Math.max(0, max - 1)).trim() + "...";
    }
}
