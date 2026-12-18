package com.fein.health;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * Daily meal + sleep reminders. Inexact repeating alarms, so no exact-alarm
 * permission is needed and battery impact is negligible.
 */
public class ReminderReceiver extends BroadcastReceiver {

    public static final String CHANNEL = "fein_health_reminders";
    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_BODY = "body";
    private static final String EXTRA_ID = "id";

    // Reminder slots: 5 meals + wind-down + weekly weigh-in + wake-up.
    // Wind-down = 30 min before bed target; weigh-in = wake target + 30 min
    // on Sundays; wake-up = wake target. Defaults: bed 11 PM, wake 7 AM.
    private static final String[] TITLES = {
            "Breakfast time", "Snack time", "Lunch time",
            "Evening snack", "Dinner time", "Time to wind down", "Weekly weigh-in",
            "Good morning"};
    private static final String[] BODIES = {
            "Pathiri + egg/chicken curry, or puttu + kadala + banana. Eat by the clock.",
            "2 bananas + a handful of roasted peanuts.",
            "Big plate of rice, chicken/dal, thoran, boiled egg. Don't skip.",
            "Pazham pori, peanut sandwich, or egg + banana.",
            "Rice/pathiri + curry. Log it in Fein Health after.",
            "Bed in 30 minutes. Screens down, lights low — sleep is when the weight builds.",
            "Morning weigh-in, before breakfast. Log it in Fein Health.",
            "Log last night's sleep in Fein Health, then breakfast by 8:30."};
    private static final int[][] TIMES = {
            {8, 30}, {11, 0}, {13, 0}, {17, 0}, {20, 30}, {22, 30}, {7, 30}, {7, 0}};
    private static final int WEIGH_INDEX = 6; // Sundays only (checked on fire)
    private static final int WAKE_INDEX = 7;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        int id = intent.getIntExtra(EXTRA_ID, 0);
        if (id == WEIGH_INDEX
                && Calendar.getInstance().get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY) {
            return;
        }
        // Skip a meal reminder if that meal is already logged today, and
        // the wake-up reminder if last night's sleep is already logged.
        boolean skip = false;
        if (id < 5 || id == WAKE_INDEX) {
            Db db = new Db(ctx);
            try {
                skip = id < 5
                        ? db.mealForSlot(Db.today(), Db.SLOT_KEYS[id]) != null
                        : db.sleepOn(Db.today()) != null;
            } finally {
                db.close();
            }
        }
        if (!skip) {
            show(ctx, id,
                    intent.getStringExtra(EXTRA_TITLE),
                    intent.getStringExtra(EXTRA_BODY));
        }
        // Meal alarms are one-shot at the smart-suggested time; re-arm the
        // next one (tomorrow, or shifted later today) after every fire.
        if (id < 5) apply(ctx);
    }

    private void show(Context ctx, int id, String title, String body) {
        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "Meal & sleep reminders", NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Reminders to eat by the clock and sleep on time");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 1000 + id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(ctx, CHANNEL)
                : new Notification.Builder(ctx);
        Notification n = b.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(2000 + id, n);
        } catch (SecurityException ignored) {
            // Notification permission not granted; nothing to do.
        }
    }

    private static String clockText(int minutes) {
        int h = minutes / 60;
        int m = minutes % 60;
        String ap = h >= 12 ? "PM" : "AM";
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return h12 + ":" + (m < 10 ? "0" : "") + m + " " + ap;
    }

    /**
     * (Re)schedule or cancel all reminders according to the setting.
     *
     * Meal reminders are one-shot alarms at today's smart-suggested time
     * (see Db.suggestedMinutes): if breakfast was logged late, the snack,
     * lunch and later reminders move later with it. A meal already logged,
     * or whose suggested time has passed, is armed for tomorrow at its
     * normal time. Sleep and weigh-in reminders repeat daily.
     * Called on app open/resume, after every meal save/delete, on boot,
     * and after a meal reminder fires.
     */
    public static void apply(Context ctx) {
        Db db = new Db(ctx);
        boolean on;
        int[] logged;
        int[] suggested;
        int bedTarget;
        int wakeTarget;
        try {
            on = "1".equals(db.getSetting("reminders", "1"));
            logged = db.loggedMinutes(Db.today());
            suggested = Db.suggestedMinutes(logged);
            bedTarget = Db.minutesOf(db.getSetting("bed_target", "23:00"));
            wakeTarget = Db.minutesOf(db.getSetting("wake_target", "07:00"));
            if (bedTarget < 0) bedTarget = 23 * 60;
            if (wakeTarget < 0) wakeTarget = 7 * 60;
        } finally {
            db.close();
        }
        // Dynamic daily times from the sleep targets.
        int[] dailyMinutes = new int[TITLES.length];
        for (int i = 0; i < TITLES.length; i++) {
            dailyMinutes[i] = TIMES[i][0] * 60 + TIMES[i][1];
        }
        dailyMinutes[5] = (bedTarget - 30 + 24 * 60) % (24 * 60); // wind down
        dailyMinutes[6] = (wakeTarget + 30) % (24 * 60);          // weigh-in
        dailyMinutes[7] = wakeTarget;                             // wake up
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < TITLES.length; i++) {
            boolean meal = i < 5;
            int triggerMinutes = meal ? suggested[i] : dailyMinutes[i];
            String body = BODIES[i];
            if (meal && suggested[i] != Db.SLOT_BASE_MINUTES[i]) {
                body += " Suggested time today: " + clockText(suggested[i])
                        + " (shifted, an earlier meal was late).";
            }
            Intent intent = new Intent(ctx, ReminderReceiver.class);
            intent.putExtra(EXTRA_ID, i);
            intent.putExtra(EXTRA_TITLE, TITLES[i]);
            intent.putExtra(EXTRA_BODY, body);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 3000 + i, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
            if (!on) continue;
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, triggerMinutes / 60);
            c.set(Calendar.MINUTE, triggerMinutes % 60);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            boolean todayUsable = !meal || logged[i] < 0;
            if (!todayUsable || c.getTimeInMillis() <= now + 30_000) {
                // Tomorrow at the normal planned time.
                c = Calendar.getInstance();
                c.add(Calendar.DAY_OF_YEAR, 1);
                int normal = meal ? Db.SLOT_BASE_MINUTES[i] : dailyMinutes[i];
                c.set(Calendar.HOUR_OF_DAY, normal / 60);
                c.set(Calendar.MINUTE, normal % 60);
                c.set(Calendar.SECOND, 0);
                c.set(Calendar.MILLISECOND, 0);
            }
            if (meal) {
                am.setWindow(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(),
                        15 * 60 * 1000L, pi);
            } else {
                am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(),
                        AlarmManager.INTERVAL_DAY, pi);
            }
        }
    }
}
