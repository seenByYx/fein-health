package com.fein.health;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Local-only storage for Fein Health. Everything lives in one SQLite
 * database on the phone; the app has no INTERNET permission.
 */
public class Db extends SQLiteOpenHelper {

    private static final String NAME = "fein_health.db";
    private static final int VERSION = 1;

    public Db(Context ctx) {
        super(ctx, NAME, null, VERSION);
    }

    // ---------- meal slots: Fein's 3 meals + 2 snacks ----------
    public static final String[] SLOT_KEYS =
            {"breakfast", "snack1", "lunch", "snack2", "dinner", "extra"};
    public static final String[] SLOT_NAMES =
            {"Breakfast", "Mid-morning snack", "Lunch", "Evening snack", "Dinner", "Extra food"};
    public static final String[] SLOT_HINTS = {
            "Pathiri + egg/chicken curry, or puttu + kadala + banana",
            "2 bananas + a handful of roasted peanuts",
            "Big plate rice + chicken/dal + thoran + boiled egg",
            "Pazham pori, peanut sandwich, or egg + banana",
            "Rice/pathiri + curry, a little smaller than lunch",
            "Anything extra you ate"};
    /** Default reminder times (hour, minute) per slot; -1 = no reminder. */
    public static final int[][] SLOT_REMINDERS =
            {{8, 30}, {11, 0}, {13, 0}, {17, 0}, {20, 30}, {-1, -1}};

    public static int slotIndex(String key) {
        for (int i = 0; i < SLOT_KEYS.length; i++) {
            if (SLOT_KEYS[i].equals(key)) return i;
        }
        return SLOT_KEYS.length - 1;
    }

    // ---------- row types ----------
    public static class Meal {
        public long id;
        public String date, slot, time, food, note;
        public boolean protein;
    }

    public static class Sleep {
        public long id;
        public String date;        // wake-up date, yyyy-MM-dd
        public long bedMs, wakeMs;
        public int quality;        // 1..5, 0 = not rated
        public String note;

        public long minutes() {
            return sleepMinutes(bedMs, wakeMs);
        }
    }

    public static class Weight {
        public long id;
        public String date;
        public double kg;
        public String note;
    }

    // ---------- pure helpers (unit-tested in tests/LogicTest.java) ----------
    public static long sleepMinutes(long bedMs, long wakeMs) {
        if (wakeMs <= bedMs) return 0;
        return (wakeMs - bedMs) / 60000L;
    }

    public static String fmtDuration(long minutes) {
        long h = minutes / 60;
        long m = minutes % 60;
        if (h == 0) return m + "m";
        if (m == 0) return h + "h";
        return h + "h " + m + "m";
    }

    public static double bmi(double kg, double heightCm) {
        if (kg <= 0 || heightCm <= 0) return 0;
        double m = heightCm / 100.0;
        return kg / (m * m);
    }

    public static String bmiLabel(double bmi) {
        if (bmi <= 0) return "";
        if (bmi < 18.5) return "underweight";
        if (bmi < 25) return "healthy range";
        if (bmi < 30) return "overweight";
        return "obese range";
    }

    /** 12-hour picker values to stored 24-hour "HH:mm". */
    public static String hhmmFrom12(int hour12, int minute, boolean pm) {
        int h = hour12 % 12;
        if (pm) h += 12;
        return String.format(java.util.Locale.US, "%02d:%02d", h, minute);
    }

    /** Planned sleep length from bed/wake targets (handles crossing midnight). */
    public static int targetSleepMinutes(int bedMinutes, int wakeMinutes) {
        int diff = wakeMinutes - bedMinutes;
        if (diff <= 0) diff += 24 * 60;
        return diff;
    }

    public static boolean validWeight(double kg) {
        return kg >= 20 && kg <= 250;
    }

    /** Meals logged out of the 5 planned slots, as a 0..100 percentage. */
    public static int adherencePercent(int plannedMealsLogged) {
        int capped = Math.max(0, Math.min(5, plannedMealsLogged));
        return capped * 20;
    }

    // ---------- smart meal schedule ----------
    /** Planned time per planned slot, minutes after midnight. */
    public static final int[] SLOT_BASE_MINUTES = {8 * 60 + 30, 11 * 60, 13 * 60,
            17 * 60, 20 * 60 + 30};
    /**
     * Minimum gap before each slot, measured from the previous slot's actual
     * (or suggested) time. Index 0 is unused. Gaps are shorter than the
     * planned spacing so a late meal shifts the rest of the day only as much
     * as needed, then the schedule gradually rejoins the clock.
     */
    public static final int[] SLOT_MIN_GAP = {0, 90, 90, 150, 120};
    /** Dinner is never suggested later than this, to protect sleep. */
    public static final int DINNER_LATEST_MINUTES = 21 * 60 + 30;

    public static int minutesOf(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception e) {
            return -1;
        }
    }

    public static String hhmmOf(int minutes) {
        int m = Math.max(0, Math.min(23 * 60 + 59, minutes));
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    /**
     * Suggested time (minutes after midnight) for each of the 5 planned
     * slots. {@code loggedMinutes[i]} is the actual logged time for slot i,
     * or -1 if not logged yet.
     *
     * Rules: a logged meal keeps its actual time; an unlogged meal stays at
     * its planned time unless the previous meal was late enough that the
     * minimum gap pushes it later; dinner is capped at 21:30. Early meals
     * never pull later meals earlier — eating stays spread across the day.
     *
     * Example: breakfast logged 10:30 instead of 8:30 gives snack 12:00,
     * lunch 13:30, evening snack 17:00 (back on plan), dinner 20:30.
     */
    public static int[] suggestedMinutes(int[] loggedMinutes) {
        int[] out = new int[5];
        int prev = -1;
        for (int i = 0; i < 5; i++) {
            int logged = loggedMinutes != null && i < loggedMinutes.length
                    ? loggedMinutes[i] : -1;
            if (logged >= 0) {
                out[i] = logged;
            } else {
                int t = SLOT_BASE_MINUTES[i];
                if (prev >= 0) t = Math.max(t, prev + SLOT_MIN_GAP[i]);
                if (i == 4) t = Math.min(t, DINNER_LATEST_MINUTES);
                out[i] = t;
            }
            prev = out[i];
        }
        return out;
    }

    // ---------- date helpers ----------
    public static String today() {
        return fmtDate(Calendar.getInstance());
    }

    public static String fmtDate(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    public static Calendar parseDate(String yyyyMmDd) {
        Calendar c = Calendar.getInstance();
        try {
            String[] p = yyyyMmDd.split("-");
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]),
                    0, 0, 0);
            c.set(Calendar.MILLISECOND, 0);
        } catch (Exception ignored) {
        }
        return c;
    }

    public static String addDays(String yyyyMmDd, int days) {
        Calendar c = parseDate(yyyyMmDd);
        c.add(Calendar.DAY_OF_YEAR, days);
        return fmtDate(c);
    }

    public static String prettyDate(String yyyyMmDd) {
        Calendar c = parseDate(yyyyMmDd);
        return new SimpleDateFormat("EEE, d MMM yyyy", Locale.US).format(c.getTime());
    }

    // ---------- schema ----------
    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE meals(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "date TEXT NOT NULL, slot TEXT NOT NULL, time TEXT NOT NULL,"
                + "food TEXT NOT NULL DEFAULT '', protein INTEGER NOT NULL DEFAULT 0,"
                + "note TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE sleep(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "date TEXT NOT NULL, bed_ms INTEGER NOT NULL, wake_ms INTEGER NOT NULL,"
                + "quality INTEGER NOT NULL DEFAULT 0, note TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE weight(id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "date TEXT NOT NULL, kg REAL NOT NULL, note TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE water(date TEXT PRIMARY KEY, glasses INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT NOT NULL)");
        // Fein's starting profile (all editable in the app).
        putSetting(db, "name", "Fein");
        putSetting(db, "height_cm", "168");
        putSetting(db, "target_kg", "50");
        putSetting(db, "water_target", "8");
        putSetting(db, "reminders", "1");
        putSetting(db, "bed_target", "23:00");
        putSetting(db, "wake_target", "07:00");
        putSetting(db, "auto_update", "1");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // v1: nothing yet. Future versions must migrate, never drop user data.
    }

    // ---------- settings ----------
    private void putSetting(SQLiteDatabase db, String key, String value) {
        ContentValues v = new ContentValues();
        v.put("key", key);
        v.put("value", value);
        db.insertWithOnConflict("settings", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void setSetting(String key, String value) {
        putSetting(getWritableDatabase(), key, value);
    }

    public String getSetting(String key, String fallback) {
        Cursor c = getReadableDatabase().query("settings", new String[]{"value"},
                "key=?", new String[]{key}, null, null, null);
        try {
            return c.moveToFirst() ? c.getString(0) : fallback;
        } finally {
            c.close();
        }
    }

    public double getDoubleSetting(String key, double fallback) {
        try {
            return Double.parseDouble(getSetting(key, ""));
        } catch (Exception e) {
            return fallback;
        }
    }

    // ---------- meals ----------
    public long saveMeal(Meal m) {
        ContentValues v = new ContentValues();
        v.put("date", m.date);
        v.put("slot", m.slot);
        v.put("time", m.time);
        v.put("food", m.food == null ? "" : m.food.trim());
        v.put("protein", m.protein ? 1 : 0);
        v.put("note", m.note == null ? "" : m.note.trim());
        SQLiteDatabase db = getWritableDatabase();
        if (m.id > 0) {
            db.update("meals", v, "id=?", new String[]{String.valueOf(m.id)});
            return m.id;
        }
        return db.insert("meals", null, v);
    }

    public void deleteMeal(long id) {
        getWritableDatabase().delete("meals", "id=?", new String[]{String.valueOf(id)});
    }

    public List<Meal> mealsOn(String date) {
        List<Meal> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("meals", null, "date=?",
                new String[]{date}, null, null, "time ASC, id ASC");
        try {
            while (c.moveToNext()) {
                Meal m = new Meal();
                m.id = c.getLong(c.getColumnIndexOrThrow("id"));
                m.date = c.getString(c.getColumnIndexOrThrow("date"));
                m.slot = c.getString(c.getColumnIndexOrThrow("slot"));
                m.time = c.getString(c.getColumnIndexOrThrow("time"));
                m.food = c.getString(c.getColumnIndexOrThrow("food"));
                m.protein = c.getInt(c.getColumnIndexOrThrow("protein")) == 1;
                m.note = c.getString(c.getColumnIndexOrThrow("note"));
                out.add(m);
            }
        } finally {
            c.close();
        }
        return out;
    }

    /** First logged meal for a planned slot on a date, or null. */
    public Meal mealForSlot(String date, String slot) {
        for (Meal m : mealsOn(date)) {
            if (slot.equals(m.slot)) return m;
        }
        return null;
    }

    /** Actual logged minutes per planned slot for a date (-1 = not logged). */
    public int[] loggedMinutes(String date) {
        int[] out = {-1, -1, -1, -1, -1};
        for (Meal m : mealsOn(date)) {
            int i = slotIndex(m.slot);
            if (i < 5 && out[i] < 0) out[i] = minutesOf(m.time);
        }
        return out;
    }

    /** Suggested minutes per planned slot for a date, smart-shifted. */
    public int[] suggestedMinutesFor(String date) {
        return suggestedMinutes(loggedMinutes(date));
    }

    /** How many of the 5 planned slots have at least one meal logged. */
    public int plannedMealsLogged(String date) {
        boolean[] seen = new boolean[5];
        for (Meal m : mealsOn(date)) {
            int i = slotIndex(m.slot);
            if (i < 5) seen[i] = true;
        }
        int n = 0;
        for (boolean b : seen) if (b) n++;
        return n;
    }

    // ---------- sleep ----------
    public long saveSleep(Sleep s) {
        ContentValues v = new ContentValues();
        v.put("date", s.date);
        v.put("bed_ms", s.bedMs);
        v.put("wake_ms", s.wakeMs);
        v.put("quality", s.quality);
        v.put("note", s.note == null ? "" : s.note.trim());
        SQLiteDatabase db = getWritableDatabase();
        if (s.id > 0) {
            db.update("sleep", v, "id=?", new String[]{String.valueOf(s.id)});
            return s.id;
        }
        return db.insert("sleep", null, v);
    }

    public void deleteSleep(long id) {
        getWritableDatabase().delete("sleep", "id=?", new String[]{String.valueOf(id)});
    }

    public List<Sleep> recentSleep(int limit) {
        List<Sleep> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("sleep", null, null, null,
                null, null, "wake_ms DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) out.add(readSleep(c));
        } finally {
            c.close();
        }
        return out;
    }

    /** Sleep whose wake-up date is the given date (latest one), or null. */
    public Sleep sleepOn(String wakeDate) {
        Cursor c = getReadableDatabase().query("sleep", null, "date=?",
                new String[]{wakeDate}, null, null, "wake_ms DESC", "1");
        try {
            return c.moveToFirst() ? readSleep(c) : null;
        } finally {
            c.close();
        }
    }

    private Sleep readSleep(Cursor c) {
        Sleep s = new Sleep();
        s.id = c.getLong(c.getColumnIndexOrThrow("id"));
        s.date = c.getString(c.getColumnIndexOrThrow("date"));
        s.bedMs = c.getLong(c.getColumnIndexOrThrow("bed_ms"));
        s.wakeMs = c.getLong(c.getColumnIndexOrThrow("wake_ms"));
        s.quality = c.getInt(c.getColumnIndexOrThrow("quality"));
        s.note = c.getString(c.getColumnIndexOrThrow("note"));
        return s;
    }

    // ---------- weight ----------
    public long saveWeight(Weight w) {
        ContentValues v = new ContentValues();
        v.put("date", w.date);
        v.put("kg", w.kg);
        v.put("note", w.note == null ? "" : w.note.trim());
        SQLiteDatabase db = getWritableDatabase();
        if (w.id > 0) {
            db.update("weight", v, "id=?", new String[]{String.valueOf(w.id)});
            return w.id;
        }
        return db.insert("weight", null, v);
    }

    public void deleteWeight(long id) {
        getWritableDatabase().delete("weight", "id=?", new String[]{String.valueOf(id)});
    }

    /** Oldest first, for charting. */
    public List<Weight> allWeights() {
        List<Weight> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("weight", null, null, null,
                null, null, "date ASC, id ASC");
        try {
            while (c.moveToNext()) {
                Weight w = new Weight();
                w.id = c.getLong(c.getColumnIndexOrThrow("id"));
                w.date = c.getString(c.getColumnIndexOrThrow("date"));
                w.kg = c.getDouble(c.getColumnIndexOrThrow("kg"));
                w.note = c.getString(c.getColumnIndexOrThrow("note"));
                out.add(w);
            }
        } finally {
            c.close();
        }
        return out;
    }

    // ---------- water ----------
    public int waterOn(String date) {
        Cursor c = getReadableDatabase().query("water", new String[]{"glasses"},
                "date=?", new String[]{date}, null, null, null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public int addWater(String date, int delta) {
        int now = Math.max(0, waterOn(date) + delta);
        ContentValues v = new ContentValues();
        v.put("date", date);
        v.put("glasses", now);
        getWritableDatabase().insertWithOnConflict("water", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
        return now;
    }

    // ---------- export / reset ----------
    public String exportCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("Fein Health export\n\nMEALS\ndate,slot,time,food,protein,note\n");
        Cursor c = getReadableDatabase().query("meals", null, null, null,
                null, null, "date ASC, time ASC");
        try {
            while (c.moveToNext()) {
                sb.append(csv(c.getString(1))).append(',')
                        .append(csv(c.getString(2))).append(',')
                        .append(csv(c.getString(3))).append(',')
                        .append(csv(c.getString(4))).append(',')
                        .append(c.getInt(5) == 1 ? "yes" : "no").append(',')
                        .append(csv(c.getString(6))).append('\n');
            }
        } finally {
            c.close();
        }
        SimpleDateFormat dt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        sb.append("\nSLEEP\nwake_date,bed,wake,duration,quality,note\n");
        for (Sleep s : recentSleep(10000)) {
            sb.append(s.date).append(',')
                    .append(dt.format(new java.util.Date(s.bedMs))).append(',')
                    .append(dt.format(new java.util.Date(s.wakeMs))).append(',')
                    .append(fmtDuration(s.minutes())).append(',')
                    .append(s.quality).append(',')
                    .append(csv(s.note)).append('\n');
        }
        sb.append("\nWEIGHT\ndate,kg,note\n");
        for (Weight w : allWeights()) {
            sb.append(w.date).append(',')
                    .append(String.format(Locale.US, "%.1f", w.kg)).append(',')
                    .append(csv(w.note)).append('\n');
        }
        sb.append("\nWATER\ndate,glasses\n");
        Cursor wc = getReadableDatabase().query("water", null, null, null,
                null, null, "date ASC");
        try {
            while (wc.moveToNext()) {
                sb.append(wc.getString(0)).append(',').append(wc.getInt(1)).append('\n');
            }
        } finally {
            wc.close();
        }
        return sb.toString();
    }

    private static String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return '"' + s.replace("\"", "\"\"") + '"';
        }
        return s;
    }

    public void wipeAllData() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("meals", null, null);
        db.delete("sleep", null, null);
        db.delete("weight", null, null);
        db.delete("water", null, null);
    }
}
