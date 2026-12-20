package com.fein.health;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Fein Health — a personal tracker for eating, sleeping and weight.
 * Built only for Fein: Kerala meal plan (3 meals + 2 snacks), sleep log,
 * weekly weight/BMI, water, meal reminders, and in-app updates from Fein's GitHub. No account; health data never leaves the phone.
 */
public class MainActivity extends Activity {

    // Palette: near-black green, soft green accent, gold secondary.
    static final int BG = Color.parseColor("#0B0F0E");
    static final int CARD = Color.parseColor("#151B19");
    static final int CARD2 = Color.parseColor("#1C2421");
    static final int ACCENT = Color.parseColor("#3DDC97");
    static final int GOLD = Color.parseColor("#D6A84B");
    static final int TEXT = Color.parseColor("#F2F0E9");
    static final int MUTED = Color.parseColor("#9AA5A0");
    static final int DANGER = Color.parseColor("#E57373");

    private Db db;
    private LinearLayout content;
    private final List<Button> tabButtons = new ArrayList<>();
    private String tab = "today";
    private String foodDate;

    interface MsCallback {
        void onPicked(long ms);
    }

    interface TimeCallback {
        void onTime(String hhmm);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        db = new Db(this);
        foodDate = Db.today();
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(18), dp(16), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(bottomNav());
        setContentView(root);

        ReminderReceiver.apply(this);
        maybeAskNotificationPermission();
        showTab("today");
        if ("1".equals(db.getSetting("auto_update", "1"))) {
            checkUpdates(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (db != null) ReminderReceiver.apply(this);
        if (content != null) showTab(tab);
    }

    private void maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED
                && "1".equals(db.getSetting("reminders", "1"))) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }
    }

    // ================= navigation =================
    private View bottomNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(CARD);
        nav.setPadding(dp(6), dp(6), dp(6), dp(10));
        String[][] tabs = {{"today", "Today"}, {"food", "Food"}, {"sleep", "Sleep"},
                {"weight", "Weight"}, {"more", "More"}};
        for (String[] t : tabs) {
            final String key = t[0];
            Button b = new Button(this);
            b.setText(t[1]);
            b.setTextSize(13);
            b.setAllCaps(false);
            b.setBackgroundColor(Color.TRANSPARENT);
            b.setOnClickListener(v -> showTab(key));
            b.setTag(key);
            tabButtons.add(b);
            nav.addView(b, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return nav;
    }

    private void showTab(String key) {
        tab = key;
        for (Button b : tabButtons) {
            boolean sel = key.equals(b.getTag());
            b.setTextColor(sel ? ACCENT : MUTED);
            b.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        content.removeAllViews();
        View v;
        switch (key) {
            case "food":
                v = foodView();
                break;
            case "sleep":
                v = sleepView();
                break;
            case "weight":
                v = weightView();
                break;
            case "more":
                v = moreView();
                break;
            default:
                v = todayView();
        }
        content.addView(v);
    }

    private void refresh() {
        showTab(tab);
    }

    // ================= small UI helpers =================
    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), CARD2);
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private Button primaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#06251A"));
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ACCENT);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        return b;
    }

    private Button ghostButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD2);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        return b;
    }

    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setText(value == null ? "" : value);
        e.setTextColor(TEXT);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD2);
        bg.setCornerRadius(dp(10));
        e.setBackground(bg);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        e.setLayoutParams(lp);
        return e;
    }

    private void spacer(LinearLayout parent, int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        parent.addView(v);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private String name() {
        return db.getSetting("name", "Fein");
    }

    private double heightCm() {
        return db.getDoubleSetting("height_cm", 168);
    }

    private String fmtTimeMs(long ms) {
        return new SimpleDateFormat("EEE d MMM, h:mm a", Locale.US)
                .format(new java.util.Date(ms));
    }

    private String fmtClock(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            int h = Integer.parseInt(p[0]);
            int m = Integer.parseInt(p[1]);
            String ap = h >= 12 ? "PM" : "AM";
            int h12 = h % 12 == 0 ? 12 : h % 12;
            return h12 + ":" + String.format(Locale.US, "%02d", m) + " " + ap;
        } catch (Exception e) {
            return hhmm;
        }
    }

    private String nowHhmm() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // ================= TODAY =================
    private View todayView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        String today = Db.today();

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        page.addView(text(greet + ", " + name(), 24, TEXT, true));
        page.addView(text(Db.prettyDate(today) + "  ·  eat by the clock, sleep on time",
                13, MUTED, false));
        spacer(page, 16);

        // Summary row: weight / sleep / water
        LinearLayout summary = row();
        summary.setGravity(Gravity.TOP);
        List<Db.Weight> weights = db.allWeights();
        Db.Sleep lastSleep = db.sleepOn(today);
        if (lastSleep == null) {
            List<Db.Sleep> recent = db.recentSleep(1);
            if (!recent.isEmpty()) lastSleep = recent.get(0);
        }
        summary.addView(summaryCard("Weight",
                weights.isEmpty() ? "—"
                        : String.format(Locale.US, "%.1f kg", weights.get(weights.size() - 1).kg),
                weights.isEmpty() ? "log your start"
                        : "BMI " + String.format(Locale.US, "%.1f",
                        Db.bmi(weights.get(weights.size() - 1).kg, heightCm()))),
                weightParams());
        summary.addView(summaryCard("Sleep",
                lastSleep == null ? "—" : Db.fmtDuration(lastSleep.minutes()),
                lastSleep == null ? "not logged" : "last night"),
                weightParams());
        int water = db.waterOn(today);
        int waterTarget = (int) db.getDoubleSetting("water_target", 8);
        summary.addView(summaryCard("Water", water + "/" + waterTarget, "glasses"),
                weightParams());
        page.addView(summary);

        // Water quick adjust
        LinearLayout waterCard = card();
        LinearLayout wr = row();
        wr.addView(text("Water today", 16, TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button minus = ghostButton("−");
        Button plus = primaryButton("+ Glass");
        minus.setOnClickListener(v -> {
            db.addWater(today, -1);
            refresh();
        });
        plus.setOnClickListener(v -> {
            db.addWater(today, 1);
            refresh();
        });
        wr.addView(minus);
        spacerH(wr, 8);
        wr.addView(plus);
        waterCard.addView(wr);
        page.addView(waterCard);

        // Meals checklist
        int logged = db.plannedMealsLogged(today);
        LinearLayout mealsCard = card();
        mealsCard.addView(text("Today's food  ·  " + logged + "/5", 17, TEXT, true));
        spacer(mealsCard, 4);
        mealsCard.addView(text(scheduleNote(today), 12, MUTED, false));
        spacer(mealsCard, 8);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(5);
        bar.setProgress(logged);
        bar.getProgressDrawable().setTint(ACCENT);
        mealsCard.addView(bar);
        spacer(mealsCard, 6);
        for (int i = 0; i < 5; i++) {
            mealsCard.addView(slotRow(today, i));
        }
        page.addView(mealsCard);

        // Quick actions
        LinearLayout actions = row();
        Button logSleep = ghostButton("Log sleep");
        logSleep.setOnClickListener(v -> sleepDialog(null));
        Button logWeight = ghostButton("Log weight");
        logWeight.setOnClickListener(v -> weightDialog(null));
        Button extra = ghostButton("Extra food");
        extra.setOnClickListener(v -> mealDialog(today, "extra", null));
        actions.addView(logSleep, weightParams());
        spacerH(actions, 8);
        actions.addView(logWeight, weightParams());
        spacerH(actions, 8);
        actions.addView(extra, weightParams());
        page.addView(actions);
        spacer(page, 14);
        page.addView(text("Small steps daily. Weight gain target: about 0.25–0.5 kg a week, "
                + "once eating is consistent.", 12, MUTED, false));
        return page;
    }

    private LinearLayout.LayoutParams weightParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(4);
        lp.leftMargin = dp(4);
        return lp;
    }

    private void spacerH(LinearLayout parent, int w) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(w), 1));
        parent.addView(v);
    }

    private View summaryCard(String label, String value, String sub) {
        LinearLayout c = card();
        c.setPadding(dp(12), dp(12), dp(12), dp(12));
        c.addView(text(label, 12, MUTED, false));
        c.addView(text(value, 19, TEXT, true));
        c.addView(text(sub, 11, MUTED, false));
        return c;
    }

    /** One-line explanation of today's (possibly shifted) meal schedule. */
    private String scheduleNote(String date) {
        int[] loggedMin = db.loggedMinutes(date);
        int[] suggested = Db.suggestedMinutes(loggedMin);
        int nowMin = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60
                + Calendar.getInstance().get(Calendar.MINUTE);
        for (int i = 0; i < 5; i++) {
            if (loggedMin[i] >= 0) continue;
            String when = fmtClock(Db.hhmmOf(suggested[i]));
            boolean shifted = suggested[i] != Db.SLOT_BASE_MINUTES[i];
            if (date.equals(Db.today()) && nowMin >= suggested[i]) {
                return Db.SLOT_NAMES[i] + " is due now (suggested " + when + "). "
                        + "Eat, then log it — the rest of the day will adjust.";
            }
            return "Next: " + Db.SLOT_NAMES[i] + " at " + when
                    + (shifted ? " — shifted later because an earlier meal was late. "
                    + "Later meals ease back to the normal clock." :
                    ". 3 meals + 2 snacks, protein in every meal.");
        }
        return "All 5 done today. Solid day — that's how the weight goes up.";
    }

    private View slotRow(String date, int slotIdx) {
        String key = Db.SLOT_KEYS[slotIdx];
        Db.Meal meal = db.mealForSlot(date, key);
        int suggested = db.suggestedMinutesFor(date)[slotIdx];
        LinearLayout r = row();
        r.setPadding(0, dp(10), 0, dp(10));

        TextView check = text(meal != null ? "✓" : "○", 20,
                meal != null ? ACCENT : MUTED, true);
        check.setWidth(dp(34));
        r.addView(check);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(text(Db.SLOT_NAMES[slotIdx], 15, TEXT, true));
        String sub;
        if (meal != null) {
            sub = fmtClock(meal.time) + (meal.food.isEmpty() ? "" : " · " + meal.food)
                    + (meal.protein ? "  ·  protein ✓" : "");
        } else {
            int nowMin = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60
                    + Calendar.getInstance().get(Calendar.MINUTE);
            boolean shifted = suggested != Db.SLOT_BASE_MINUTES[slotIdx];
            String when = date.equals(Db.today()) && nowMin >= suggested
                    ? "Due now (suggested " + fmtClock(Db.hhmmOf(suggested)) + ")"
                    : "Suggested " + fmtClock(Db.hhmmOf(suggested))
                    + (shifted ? " · shifted, earlier meal was late" : "");
            sub = when + "\n" + Db.SLOT_HINTS[slotIdx];
        }
        mid.addView(text(sub, 12, MUTED, false));
        r.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button b = meal != null ? ghostButton("Edit") : primaryButton("Log");
        b.setOnClickListener(v -> mealDialog(date, key, meal));
        r.addView(b);
        return r;
    }

    // ================= FOOD =================
    private View foodView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(text("Food", 24, TEXT, true));
        spacer(page, 10);

        LinearLayout nav = row();
        Button prev = ghostButton("‹ Prev");
        prev.setOnClickListener(v -> {
            foodDate = Db.addDays(foodDate, -1);
            refresh();
        });
        Button next = ghostButton("Next ›");
        next.setOnClickListener(v -> {
            if (!foodDate.equals(Db.today())) {
                foodDate = Db.addDays(foodDate, 1);
                refresh();
            }
        });
        TextView dateLabel = text(
                foodDate.equals(Db.today()) ? "Today" : Db.prettyDate(foodDate),
                15, TEXT, true);
        dateLabel.setGravity(Gravity.CENTER);
        nav.addView(prev);
        nav.addView(dateLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nav.addView(next);
        page.addView(nav);
        spacer(page, 12);

        int logged = db.plannedMealsLogged(foodDate);
        int proteinMeals = 0;
        for (Db.Meal m : db.mealsOn(foodDate)) if (m.protein) proteinMeals++;
        LinearLayout stats = card();
        stats.addView(text(logged + "/5 planned meals  ·  " + Db.adherencePercent(logged)
                + "%  ·  protein in " + proteinMeals + " meal(s)", 14, TEXT, true));
        spacer(stats, 4);
        stats.addView(text("Water: " + db.waterOn(foodDate) + " glasses", 12, MUTED, false));
        page.addView(stats);

        LinearLayout slots = card();
        for (int i = 0; i < 5; i++) slots.addView(slotRow(foodDate, i));
        page.addView(slots);

        List<Db.Meal> extras = new ArrayList<>();
        for (Db.Meal m : db.mealsOn(foodDate)) {
            if ("extra".equals(m.slot)) extras.add(m);
        }
        if (!extras.isEmpty()) {
            LinearLayout ex = card();
            ex.addView(text("Extra food", 15, TEXT, true));
            for (Db.Meal m : extras) {
                TextView t = text(fmtClock(m.time) + " · "
                        + (m.food.isEmpty() ? "(no detail)" : m.food)
                        + (m.protein ? "  ·  protein ✓" : ""), 13, MUTED, false);
                t.setPadding(0, dp(8), 0, dp(8));
                t.setOnClickListener(v -> mealDialog(foodDate, "extra", m));
                ex.addView(t);
            }
            page.addView(ex);
        }
        Button addExtra = primaryButton("+ Add extra food");
        addExtra.setOnClickListener(v -> mealDialog(foodDate, "extra", null));
        page.addView(addExtra);
        spacer(page, 16);

        // Last 7 days adherence
        LinearLayout week = card();
        week.addView(text("Last 7 days", 15, TEXT, true));
        spacer(week, 6);
        for (int i = 6; i >= 0; i--) {
            String d = Db.addDays(Db.today(), -i);
            int n = db.plannedMealsLogged(d);
            LinearLayout r = row();
            r.setPadding(0, dp(4), 0, dp(4));
            TextView day = text(i == 0 ? "Today" : Db.prettyDate(d).substring(0, 11),
                    12, MUTED, false);
            day.setWidth(dp(110));
            r.addView(day);
            StringBuilder dots = new StringBuilder();
            for (int k = 0; k < 5; k++) dots.append(k < n ? "● " : "○ ");
            r.addView(text(dots.toString().trim(), 13, n == 5 ? ACCENT : GOLD, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(text(n + "/5", 12, MUTED, false));
            week.addView(r);
        }
        page.addView(week);
        return page;
    }

    // ================= SLEEP =================
    private View sleepView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(text("Sleep", 24, TEXT, true));
        page.addView(text("Sleep is when muscle actually builds. Aim for 7–9 hours.",
                13, MUTED, false));
        spacer(page, 14);

        String bedT = db.getSetting("bed_target", "23:00");
        String wakeT = db.getSetting("wake_target", "07:00");
        int targetMins = Db.targetSleepMinutes(Db.minutesOf(bedT), Db.minutesOf(wakeT));
        LinearLayout target = card();
        target.addView(text("Your sleep target", 16, TEXT, true));
        spacer(target, 4);
        target.addView(text("Bed " + fmtClock(bedT) + "  →  wake " + fmtClock(wakeT)
                + "  (" + Db.fmtDuration(targetMins) + ")\n"
                + "Wind-down reminder 30 min before bed, wake-up reminder at "
                + fmtClock(wakeT) + ". Same times every day matters more than "
                + "the exact hour — keep the gap at 8 hours if you shift them.",
                12, MUTED, false));
        spacer(target, 10);
        Button editTarget = ghostButton("Change sleep / wake times");
        editTarget.setOnClickListener(v -> sleepTargetDialog());
        target.addView(editTarget);
        page.addView(target);

        List<Db.Sleep> recent = db.recentSleep(14);
        if (!recent.isEmpty()) {
            long total = 0;
            int count = Math.min(7, recent.size());
            List<Double> hours = new ArrayList<>();
            for (int i = count - 1; i >= 0; i--) {
                hours.add(recent.get(i).minutes() / 60.0);
            }
            for (int i = 0; i < count; i++) total += recent.get(i).minutes();
            LinearLayout stats = card();
            stats.addView(text("Average (last " + count + " nights): "
                    + Db.fmtDuration(total / count), 15, TEXT, true));
            spacer(stats, 8);
            BarChartView chart = new BarChartView(this, hours, 9.0, "h");
            chart.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(130)));
            stats.addView(chart);
            page.addView(stats);
        }

        Button log = primaryButton("+ Log last night's sleep");
        log.setOnClickListener(v -> sleepDialog(null));
        page.addView(log);
        spacer(page, 14);

        if (recent.isEmpty()) {
            page.addView(text("No sleep logged yet. Tap the button above tomorrow morning — "
                    + "or log last night now if you remember.", 13, MUTED, false));
        }
        for (Db.Sleep s : recent) {
            LinearLayout c = card();
            LinearLayout r = row();
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(text(Db.fmtDuration(s.minutes()) + "  ·  " + Db.prettyDate(s.date),
                    15, TEXT, true));
            String sub = "Bed " + fmtTimeMs(s.bedMs) + " → wake " + fmtTimeMs(s.wakeMs);
            if (s.quality > 0) sub += "  ·  quality " + s.quality + "/5";
            if (!s.note.isEmpty()) sub += "\n" + s.note;
            mid.addView(text(sub, 12, MUTED, false));
            r.addView(mid, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button edit = ghostButton("Edit");
            edit.setOnClickListener(v -> sleepDialog(s));
            r.addView(edit);
            c.addView(r);
            page.addView(c);
        }
        return page;
    }

    // ================= WEIGHT =================
    private View weightView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(text("Weight", 24, TEXT, true));
        page.addView(text("Weigh once a week, morning, before breakfast. "
                + "Daily numbers jump around — the weekly trend is what matters.",
                13, MUTED, false));
        spacer(page, 14);

        List<Db.Weight> weights = db.allWeights();
        double target = db.getDoubleSetting("target_kg", 50);
        if (!weights.isEmpty()) {
            Db.Weight first = weights.get(0);
            Db.Weight last = weights.get(weights.size() - 1);
            double bmi = Db.bmi(last.kg, heightCm());
            LinearLayout stats = card();
            stats.addView(text(String.format(Locale.US, "%.1f kg", last.kg)
                    + "  ·  BMI " + String.format(Locale.US, "%.1f", bmi)
                    + " (" + Db.bmiLabel(bmi) + ")", 17, TEXT, true));
            spacer(stats, 4);
            double change = last.kg - first.kg;
            stats.addView(text("Since start (" + Db.prettyDate(first.date) + "): "
                    + String.format(Locale.US, "%+.1f kg", change)
                    + "  ·  target " + String.format(Locale.US, "%.0f kg", target),
                    12, MUTED, false));
            if (target > first.kg) {
                spacer(stats, 8);
                ProgressBar bar = new ProgressBar(this, null,
                        android.R.attr.progressBarStyleHorizontal);
                bar.setMax(100);
                int pct = (int) Math.round(100.0 * (last.kg - first.kg) / (target - first.kg));
                bar.setProgress(Math.max(0, Math.min(100, pct)));
                bar.getProgressDrawable().setTint(GOLD);
                stats.addView(bar);
                stats.addView(text(Math.max(0, pct) + "% of the way from "
                        + String.format(Locale.US, "%.1f", first.kg) + " to "
                        + String.format(Locale.US, "%.0f kg", target), 11, MUTED, false));
            }
            if (weights.size() >= 2) {
                spacer(stats, 10);
                List<Double> vals = new ArrayList<>();
                for (Db.Weight w : weights) vals.add(w.kg);
                LineChartView chart = new LineChartView(this, vals, target);
                chart.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));
                stats.addView(chart);
                stats.addView(text("Gold dashed line = target. Green = your weight.",
                        11, MUTED, false));
            }
            page.addView(stats);
        } else {
            LinearLayout c = card();
            c.addView(text("No weight logged yet.", 15, TEXT, true));
            spacer(c, 4);
            c.addView(text("Log your starting weight to begin the chart. "
                    + "Your height (" + String.format(Locale.US, "%.0f", heightCm())
                    + " cm) and target (" + String.format(Locale.US, "%.0f", target)
                    + " kg) are set in More → Profile.", 12, MUTED, false));
            page.addView(c);
        }

        Button log = primaryButton("+ Log weight");
        log.setOnClickListener(v -> weightDialog(null));
        page.addView(log);
        spacer(page, 14);

        for (int i = weights.size() - 1; i >= 0; i--) {
            Db.Weight w = weights.get(i);
            LinearLayout c = card();
            LinearLayout r = row();
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(text(String.format(Locale.US, "%.1f kg", w.kg)
                    + "  ·  " + Db.prettyDate(w.date), 15, TEXT, true));
            if (!w.note.isEmpty()) mid.addView(text(w.note, 12, MUTED, false));
            r.addView(mid, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button edit = ghostButton("Edit");
            edit.setOnClickListener(v -> weightDialog(w));
            r.addView(edit);
            c.addView(r);
            page.addView(c);
        }
        return page;
    }

    // ================= MORE =================
    private View moreView() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(text("More", 24, TEXT, true));
        spacer(page, 14);

        LinearLayout profile = card();
        profile.addView(text("Profile", 16, TEXT, true));
        spacer(profile, 4);
        profile.addView(text(name() + "  ·  height "
                + String.format(Locale.US, "%.0f", heightCm()) + " cm  ·  target "
                + String.format(Locale.US, "%.0f", db.getDoubleSetting("target_kg", 50))
                + " kg  ·  water " + (int) db.getDoubleSetting("water_target", 8)
                + " glasses/day", 13, MUTED, false));
        spacer(profile, 10);
        Button editProfile = ghostButton("Edit profile");
        editProfile.setOnClickListener(v -> profileDialog());
        profile.addView(editProfile);
        page.addView(profile);

        LinearLayout reminders = card();
        LinearLayout rr = row();
        LinearLayout rmid = new LinearLayout(this);
        rmid.setOrientation(LinearLayout.VERTICAL);
        rmid.addView(text("Meal & sleep reminders", 16, TEXT, true));
        rmid.addView(text("Normal times: 7 AM wake up · 8:30 AM breakfast · 11 AM snack · "
                + "1 PM lunch · 5 PM snack · 8:30 PM dinner · 10:30 PM wind down · "
                + "bed 11 PM · Sunday 7:30 AM weigh-in. "
                + "If a meal is late, the next meals and their reminders shift later "
                + "automatically, then ease back to the normal clock. Dinner is never "
                + "pushed past 9:30 PM.",
                12, MUTED, false));
        rr.addView(rmid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked("1".equals(db.getSetting("reminders", "1")));
        sw.setOnCheckedChangeListener((btn, on) -> {
            db.setSetting("reminders", on ? "1" : "0");
            ReminderReceiver.apply(this);
            if (on) maybeAskNotificationPermission();
            toast(on ? "Reminders on" : "Reminders off");
        });
        rr.addView(sw);
        reminders.addView(rr);
        page.addView(reminders);

        LinearLayout updates = card();
        updates.addView(text("App updates", 16, TEXT, true));
        spacer(updates, 4);
        updates.addView(text("Current version: " + Updater.currentVersionName(this)
                + ". Updates come from your own GitHub repo "
                + "(seenByYx/fein-health) — the app only downloads the new "
                + "version file, your health data never leaves this phone.",
                12, MUTED, false));
        spacer(updates, 10);
        LinearLayout ur = row();
        TextView autoLabel = text("Check automatically when app opens", 13, TEXT, false);
        ur.addView(autoLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch autoSw = new Switch(this);
        autoSw.setChecked("1".equals(db.getSetting("auto_update", "1")));
        autoSw.setOnCheckedChangeListener((btn, on) -> {
            db.setSetting("auto_update", on ? "1" : "0");
            toast(on ? "Auto update check on" : "Auto update check off");
        });
        ur.addView(autoSw);
        updates.addView(ur);
        spacer(updates, 8);
        Button checkBtn = primaryButton("Check for updates");
        checkBtn.setOnClickListener(v -> checkUpdates(true));
        updates.addView(checkBtn);
        page.addView(updates);

        LinearLayout data = card();
        data.addView(text("Your data", 16, TEXT, true));
        spacer(data, 4);
        data.addView(text("Everything is stored only on this phone, no account. "
                + "Internet is used only to check for and download app updates.",
                12, MUTED, false));
        spacer(data, 10);
        Button export = ghostButton("Export / share my data (CSV)");
        export.setOnClickListener(v -> shareText("Fein Health export", db.exportCsv()));
        data.addView(export);
        spacer(data, 8);
        Button wipe = ghostButton("Delete all logged data");
        wipe.setTextColor(DANGER);
        wipe.setOnClickListener(v -> confirmWipe());
        data.addView(wipe);
        page.addView(data);

        LinearLayout about = card();
        about.addView(text("About", 16, TEXT, true));
        spacer(about, 4);
        about.addView(text("Fein Health v1.2.2 — made only for " + name() + ".\n\n"
                + "Plan: 3 Kerala meals + 2 snacks daily, protein every meal, "
                + "water through the day, 7–9 hours sleep, weigh weekly. "
                + "Target gain about 0.25–0.5 kg/week once eating is consistent.\n\n"
                + "Important: a doctor check comes first to rule out causes of "
                + "low weight. If eating this much feels impossible, or weight "
                + "doesn't move in 3–4 weeks, tell the doctor. This app tracks; "
                + "it doesn't diagnose.", 12, MUTED, false));
        page.addView(about);
        return page;
    }

    // ================= in-app updates =================
    private void checkUpdates(boolean manual) {
        if (manual) toast("Checking for updates…");
        Updater.checkAsync(this, (info, error) -> {
            if (isFinishing()) return;
            if (error != null) {
                if (manual) {
                    new AlertDialog.Builder(this)
                            .setTitle("Couldn't check for updates")
                            .setMessage("Reason: " + error + ".\n\n"
                                    + "Make sure the phone is online. If this keeps "
                                    + "happening, ask Muse — the update repo may "
                                    + "not be published yet.")
                            .setPositiveButton("OK", null)
                            .show();
                }
                return;
            }
            if (Updater.isNewer(info.versionCode, Updater.currentVersionCode(this))) {
                String msg = "Version " + info.versionName + " is available "
                        + "(you have " + Updater.currentVersionName(this) + ").";
                if (!info.notes.isEmpty()) msg += "\n\n" + info.notes;
                msg += "\n\nYour logged data stays exactly as it is.";
                new AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage(msg)
                        .setPositiveButton("Download & install",
                                (d, w) -> downloadAndInstall(info))
                        .setNegativeButton("Later", null)
                        .show();
            } else if (manual) {
                new AlertDialog.Builder(this)
                        .setTitle("You're up to date")
                        .setMessage("Fein Health " + Updater.currentVersionName(this)
                                + " is the latest version.")
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    private void downloadAndInstall(Updater.Info info) {
        if (Build.VERSION.SDK_INT >= 26
                && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                    .setTitle("One permission needed")
                    .setMessage("Android needs your OK for Fein Health to install "
                            + "its own updates. Tap Open settings, turn on "
                            + "\"Allow from this source\", come back and tap "
                            + "Check for updates again.")
                    .setPositiveButton("Open settings", (d, w) -> {
                        Intent i = new Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(i);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle("Downloading update…")
                .setMessage("Version " + info.versionName + ", about 41 KB.")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            try {
                java.io.File apk = Updater.download(this, info);
                runOnUiThread(() -> {
                    progress.dismiss();
                    try {
                        Updater.install(this, apk);
                        toast("Confirm the install to finish updating");
                    } catch (Exception e) {
                        toast("Install couldn't start: " + e.getMessage());
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    progress.dismiss();
                    new AlertDialog.Builder(this)
                            .setTitle("Download failed")
                            .setMessage("Reason: " + e.getMessage()
                                    + "\n\nCheck the connection and try again.")
                            .setPositiveButton("OK", null)
                            .show();
                });
            }
        }).start();
    }

    private void sleepTargetDialog() {
        final String[] bed = {db.getSetting("bed_target", "23:00")};
        final String[] wake = {db.getSetting("wake_target", "07:00")};
        LinearLayout body = dialogBody();
        body.addView(text("Suggested: bed 11:00 PM, wake 7:00 AM (8 hours). "
                + "If you shift them, keep the 8-hour gap and stay consistent.",
                12, MUTED, false));
        spacer(body, 8);
        Button bedBtn = ghostButton("Bed time: " + fmtClock(bed[0]));
        Button wakeBtn = ghostButton("Wake time: " + fmtClock(wake[0]));
        TextView dur = text("", 13, ACCENT, true);
        Runnable updateDur = () -> dur.setText("Sleep length: "
                + Db.fmtDuration(Db.targetSleepMinutes(
                Db.minutesOf(bed[0]), Db.minutesOf(wake[0]))));
        bedBtn.setOnClickListener(v -> pickTime("Bed time", bed[0], hhmm -> {
            bed[0] = hhmm;
            bedBtn.setText("Bed time: " + fmtClock(bed[0]));
            updateDur.run();
        }));
        wakeBtn.setOnClickListener(v -> pickTime("Wake time", wake[0], hhmm -> {
            wake[0] = hhmm;
            wakeBtn.setText("Wake time: " + fmtClock(wake[0]));
            updateDur.run();
        }));
        body.addView(bedBtn);
        spacer(body, 8);
        body.addView(wakeBtn);
        spacer(body, 8);
        body.addView(dur);
        updateDur.run();
        new AlertDialog.Builder(this)
                .setTitle("Sleep / wake target")
                .setView(body)
                .setPositiveButton("Save", (d, w) -> {
                    db.setSetting("bed_target", bed[0]);
                    db.setSetting("wake_target", wake[0]);
                    ReminderReceiver.apply(this);
                    toast("Bed " + fmtClock(bed[0]) + ", wake " + fmtClock(wake[0])
                            + " — reminders updated");
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ================= dialogs =================
    private LinearLayout dialogBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(8), dp(20), dp(4));
        return body;
    }

    private void mealDialog(String date, String slot, Db.Meal existing) {
        int idx = Db.slotIndex(slot);
        LinearLayout body = dialogBody();
        body.addView(text(Db.SLOT_HINTS[idx], 12, MUTED, false));
        EditText food = input("What did you eat?", existing != null ? existing.food : "");
        body.addView(food);
        final String[] time = {existing != null ? existing.time : nowHhmm()};
        Button timeBtn = ghostButton("Time: " + fmtClock(time[0]));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        timeBtn.setLayoutParams(tlp);
        timeBtn.setOnClickListener(v -> pickTime("Meal time", time[0], hhmm -> {
            time[0] = hhmm;
            timeBtn.setText("Time: " + fmtClock(time[0]));
        }));
        body.addView(timeBtn);
        CheckBox protein = new CheckBox(this);
        protein.setText("Had protein (egg / chicken / dal / kadala / peanuts)");
        protein.setTextColor(TEXT);
        protein.setChecked(existing != null && existing.protein);
        protein.setPadding(0, dp(8), 0, 0);
        body.addView(protein);
        EditText note = input("Note (optional)", existing != null ? existing.note : "");
        body.addView(note);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle((existing != null ? "Edit " : "Log ") + Db.SLOT_NAMES[idx]
                        + (date.equals(Db.today()) ? "" : " · " + Db.prettyDate(date)))
                .setView(body)
                .setPositiveButton("Save", (d, w) -> {
                    Db.Meal m = existing != null ? existing : new Db.Meal();
                    m.date = date;
                    m.slot = slot;
                    m.time = time[0];
                    m.food = food.getText().toString();
                    m.protein = protein.isChecked();
                    m.note = note.getText().toString();
                    db.saveMeal(m);
                    ReminderReceiver.apply(this);
                    toast(Db.SLOT_NAMES[idx] + " logged ✓");
                    refresh();
                })
                .setNegativeButton("Cancel", null);
        if (existing != null) {
            b.setNeutralButton("Delete", (d, w) -> {
                db.deleteMeal(existing.id);
                ReminderReceiver.apply(this);
                toast("Deleted");
                refresh();
            });
        }
        b.show();
    }

    private void sleepDialog(Db.Sleep existing) {
        Calendar wake = Calendar.getInstance();
        wake.set(Calendar.HOUR_OF_DAY, 7);
        wake.set(Calendar.MINUTE, 0);
        wake.set(Calendar.SECOND, 0);
        if (wake.getTimeInMillis() > System.currentTimeMillis()) {
            wake.add(Calendar.DAY_OF_YEAR, -1);
        }
        final long[] bedMs = {existing != null ? existing.bedMs
                : wake.getTimeInMillis() - 8L * 3600 * 1000};
        final long[] wakeMs = {existing != null ? existing.wakeMs : wake.getTimeInMillis()};

        LinearLayout body = dialogBody();
        Button bedBtn = ghostButton("Went to bed: " + fmtTimeMs(bedMs[0]));
        Button wakeBtn = ghostButton("Woke up: " + fmtTimeMs(wakeMs[0]));
        TextView dur = text("", 13, ACCENT, true);
        Runnable updateDur = () -> dur.setText("Duration: "
                + Db.fmtDuration(Db.sleepMinutes(bedMs[0], wakeMs[0])));
        bedBtn.setOnClickListener(v -> pickDateTime(bedMs[0], ms -> {
            bedMs[0] = ms;
            bedBtn.setText("Went to bed: " + fmtTimeMs(ms));
            updateDur.run();
        }));
        wakeBtn.setOnClickListener(v -> pickDateTime(wakeMs[0], ms -> {
            wakeMs[0] = ms;
            wakeBtn.setText("Woke up: " + fmtTimeMs(ms));
            updateDur.run();
        }));
        body.addView(bedBtn);
        spacer(body, 8);
        body.addView(wakeBtn);
        spacer(body, 8);
        body.addView(dur);
        updateDur.run();

        body.addView(text("Sleep quality", 12, MUTED, false));
        Spinner quality = new Spinner(this);
        String[] labels = {"Not rated", "1 · rough", "2 · poor", "3 · okay",
                "4 · good", "5 · great"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels);
        quality.setAdapter(adapter);
        quality.setSelection(existing != null ? existing.quality : 0);
        body.addView(quality);
        EditText note = input("Note (optional)", existing != null ? existing.note : "");
        body.addView(note);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(existing != null ? "Edit sleep" : "Log sleep")
                .setView(body)
                .setPositiveButton("Save", (d, w) -> {
                    long mins = Db.sleepMinutes(bedMs[0], wakeMs[0]);
                    if (mins <= 0 || mins > 24 * 60) {
                        toast("Check the times — wake-up must be after bedtime (under 24h).");
                        return;
                    }
                    Db.Sleep s = existing != null ? existing : new Db.Sleep();
                    s.bedMs = bedMs[0];
                    s.wakeMs = wakeMs[0];
                    Calendar c = Calendar.getInstance();
                    c.setTimeInMillis(wakeMs[0]);
                    s.date = Db.fmtDate(c);
                    s.quality = quality.getSelectedItemPosition();
                    s.note = note.getText().toString();
                    db.saveSleep(s);
                    toast("Slept " + Db.fmtDuration(mins) + " ✓");
                    refresh();
                })
                .setNegativeButton("Cancel", null);
        if (existing != null) {
            b.setNeutralButton("Delete", (d, w) -> {
                db.deleteSleep(existing.id);
                toast("Deleted");
                refresh();
            });
        }
        b.show();
    }

    private void weightDialog(Db.Weight existing) {
        LinearLayout body = dialogBody();
        EditText kg = input("Weight in kg (e.g. 35.5)",
                existing != null ? String.format(Locale.US, "%.1f", existing.kg) : "");
        kg.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        body.addView(kg);
        final String[] date = {existing != null ? existing.date : Db.today()};
        Button dateBtn = ghostButton("Date: " + Db.prettyDate(date[0]));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        dateBtn.setLayoutParams(dlp);
        dateBtn.setOnClickListener(v -> {
            Calendar c = Db.parseDate(date[0]);
            new DatePickerDialog(this, (view, y, mo, da) -> {
                Calendar picked = Calendar.getInstance();
                picked.set(y, mo, da);
                date[0] = Db.fmtDate(picked);
                dateBtn.setText("Date: " + Db.prettyDate(date[0]));
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH),
                    c.get(Calendar.DAY_OF_MONTH)).show();
        });
        body.addView(dateBtn);
        EditText note = input("Note (optional)", existing != null ? existing.note : "");
        body.addView(note);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(existing != null ? "Edit weight" : "Log weight")
                .setView(body)
                .setPositiveButton("Save", (d, w) -> {
                    double val;
                    try {
                        val = Double.parseDouble(kg.getText().toString().trim());
                    } catch (Exception e) {
                        toast("Enter your weight in kg, like 35.5");
                        return;
                    }
                    if (!Db.validWeight(val)) {
                        toast("That weight looks off — check and try again.");
                        return;
                    }
                    Db.Weight wt = existing != null ? existing : new Db.Weight();
                    wt.date = date[0];
                    wt.kg = val;
                    wt.note = note.getText().toString();
                    db.saveWeight(wt);
                    toast(String.format(Locale.US, "%.1f kg logged ✓", val));
                    refresh();
                })
                .setNegativeButton("Cancel", null);
        if (existing != null) {
            b.setNeutralButton("Delete", (d, w) -> {
                db.deleteWeight(existing.id);
                toast("Deleted");
                refresh();
            });
        }
        b.show();
    }

    private void profileDialog() {
        LinearLayout body = dialogBody();
        EditText nameIn = input("Your name", name());
        body.addView(nameIn);
        EditText heightIn = input("Height in cm",
                String.format(Locale.US, "%.0f", heightCm()));
        heightIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        body.addView(heightIn);
        EditText targetIn = input("Target weight in kg",
                String.format(Locale.US, "%.0f", db.getDoubleSetting("target_kg", 50)));
        targetIn.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        body.addView(targetIn);
        EditText waterIn = input("Water target (glasses/day)",
                String.valueOf((int) db.getDoubleSetting("water_target", 8)));
        waterIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        body.addView(waterIn);

        new AlertDialog.Builder(this)
                .setTitle("Edit profile")
                .setView(body)
                .setPositiveButton("Save", (d, w) -> {
                    String n = nameIn.getText().toString().trim();
                    if (!n.isEmpty()) db.setSetting("name", n);
                    saveNumberSetting("height_cm", heightIn, 100, 230);
                    saveNumberSetting("target_kg", targetIn, 25, 200);
                    saveNumberSetting("water_target", waterIn, 1, 30);
                    toast("Profile saved");
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveNumberSetting(String key, EditText field, double min, double max) {
        try {
            double v = Double.parseDouble(field.getText().toString().trim());
            if (v >= min && v <= max) db.setSetting(key, String.valueOf(v));
        } catch (Exception ignored) {
        }
    }

    private void confirmWipe() {
        new AlertDialog.Builder(this)
                .setTitle("Delete all logged data?")
                .setMessage("Meals, sleep, weight and water history will be erased "
                        + "from this phone. This cannot be undone. "
                        + "Export first if you want a copy.")
                .setPositiveButton("Delete everything", (d, w) -> {
                    db.wipeAllData();
                    toast("All logged data deleted");
                    refresh();
                })
                .setNegativeButton("Keep my data", null)
                .show();
    }

    /**
     * Custom time picker with big AM/PM buttons. The stock Android
     * TimePickerDialog AM/PM toggle is tiny and unreliable on many phones,
     * which made switching AM/PM confusing.
     */
    private void pickTime(String title, String initialHhmm, TimeCallback cb) {
        int h24 = 12;
        int minute = 0;
        try {
            String[] p = initialHhmm.split(":");
            h24 = Integer.parseInt(p[0]);
            minute = Integer.parseInt(p[1]);
        } catch (Exception ignored) {
        }
        final boolean[] pm = {h24 >= 12};
        int h12 = h24 % 12 == 0 ? 12 : h24 % 12;

        LinearLayout body = dialogBody();
        TextView preview = text("", 26, ACCENT, true);
        preview.setGravity(Gravity.CENTER);
        body.addView(preview);
        spacer(body, 6);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        NumberPicker hourPicker = new NumberPicker(this);
        hourPicker.setMinValue(1);
        hourPicker.setMaxValue(12);
        hourPicker.setValue(h12);
        hourPicker.setWrapSelectorWheel(true);

        TextView colon = text(":", 24, TEXT, true);
        colon.setPadding(dp(4), 0, dp(4), 0);

        NumberPicker minutePicker = new NumberPicker(this);
        minutePicker.setMinValue(0);
        minutePicker.setMaxValue(59);
        minutePicker.setValue(minute);
        minutePicker.setWrapSelectorWheel(true);
        minutePicker.setFormatter(v -> String.format(Locale.US, "%02d", v));

        LinearLayout ampm = new LinearLayout(this);
        ampm.setOrientation(LinearLayout.VERTICAL);
        Button amBtn = ghostButton("AM");
        Button pmBtn = ghostButton("PM");
        LinearLayout.LayoutParams ampmLp = new LinearLayout.LayoutParams(
                dp(76), ViewGroup.LayoutParams.WRAP_CONTENT);
        ampmLp.leftMargin = dp(14);
        amBtn.setLayoutParams(ampmLp);
        LinearLayout.LayoutParams pmLp = new LinearLayout.LayoutParams(
                dp(76), ViewGroup.LayoutParams.WRAP_CONTENT);
        pmLp.leftMargin = dp(14);
        pmLp.topMargin = dp(8);
        pmBtn.setLayoutParams(pmLp);
        ampm.addView(amBtn);
        ampm.addView(pmBtn);

        Runnable refresh = () -> {
            styleAmPm(amBtn, !pm[0]);
            styleAmPm(pmBtn, pm[0]);
            preview.setText(fmtClock(Db.hhmmFrom12(
                    hourPicker.getValue(), minutePicker.getValue(), pm[0])));
        };
        amBtn.setOnClickListener(v -> {
            pm[0] = false;
            refresh.run();
        });
        pmBtn.setOnClickListener(v -> {
            pm[0] = true;
            refresh.run();
        });
        hourPicker.setOnValueChangedListener((picker, oldV, newV) -> refresh.run());
        minutePicker.setOnValueChangedListener((picker, oldV, newV) -> refresh.run());

        row.addView(hourPicker);
        row.addView(colon);
        row.addView(minutePicker);
        row.addView(ampm);
        body.addView(row);
        spacer(body, 4);
        TextView hint = text("Scroll hour and minute, tap AM or PM.",
                12, MUTED, false);
        hint.setGravity(Gravity.CENTER);
        body.addView(hint);
        refresh.run();

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(body)
                .setPositiveButton("Set time", (d, w) -> cb.onTime(
                        Db.hhmmFrom12(hourPicker.getValue(),
                                minutePicker.getValue(), pm[0])))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void styleAmPm(Button b, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(selected ? ACCENT : CARD2);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setTextColor(selected ? Color.parseColor("#06251A") : TEXT);
        b.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private void pickDateTime(long initialMs, MsCallback cb) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(initialMs);
        new DatePickerDialog(this, (view, y, mo, da) -> {
            String initial = String.format(Locale.US, "%02d:%02d",
                    c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
            pickTime("Time", initial, hhmm -> {
                String[] p = hhmm.split(":");
                Calendar picked = Calendar.getInstance();
                picked.set(y, mo, da, Integer.parseInt(p[0]),
                        Integer.parseInt(p[1]), 0);
                picked.set(Calendar.MILLISECOND, 0);
                cb.onPicked(picked.getTimeInMillis());
            });
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void shareText(String title, String body) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, title);
        send.putExtra(Intent.EXTRA_TEXT, body);
        startActivity(Intent.createChooser(send, title));
    }

    // ================= charts =================
    static class LineChartView extends View {
        private final List<Double> values;
        private final double target;

        LineChartView(android.content.Context ctx, List<Double> values, double target) {
            super(ctx);
            this.values = values;
            this.target = target;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (values.isEmpty()) return;
            float w = getWidth();
            float h = getHeight();
            float padL = 44f, padR = 16f, padT = 18f, padB = 26f;
            double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
            for (double v : values) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
            min = Math.min(min, target);
            max = Math.max(max, target);
            double span = Math.max(2.0, max - min);
            min -= span * 0.1;
            max += span * 0.1;

            Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
            grid.setColor(CARD2);
            grid.setStrokeWidth(2f);
            Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
            label.setColor(MUTED);
            label.setTextSize(26f);

            // target dashed line
            float targetY = yFor(target, min, max, h, padT, padB);
            Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
            dash.setColor(GOLD);
            dash.setStrokeWidth(3f);
            dash.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{12f, 10f}, 0));
            canvas.drawLine(padL, targetY, w - padR, targetY, dash);
            canvas.drawText(String.format(Locale.US, "%.0f", target), 2, targetY + 9, label);

            canvas.drawLine(padL, h - padB, w - padR, h - padB, grid);
            canvas.drawText(String.format(Locale.US, "%.0f", min), 2, h - padB + 9, label);

            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(ACCENT);
            line.setStrokeWidth(5f);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            Path path = new Path();
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(ACCENT);
            int n = values.size();
            for (int i = 0; i < n; i++) {
                float x = n == 1 ? (padL + w - padR) / 2f
                        : padL + (w - padL - padR) * i / (n - 1f);
                float y = yFor(values.get(i), min, max, h, padT, padB);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            canvas.drawPath(path, line);
            for (int i = 0; i < n; i++) {
                float x = n == 1 ? (padL + w - padR) / 2f
                        : padL + (w - padL - padR) * i / (n - 1f);
                float y = yFor(values.get(i), min, max, h, padT, padB);
                canvas.drawCircle(x, y, i == n - 1 ? 9f : 6f, dot);
            }
        }

        private float yFor(double v, double min, double max,
                           float h, float padT, float padB) {
            double frac = (v - min) / (max - min);
            return (float) (h - padB - frac * (h - padT - padB));
        }
    }

    static class BarChartView extends View {
        private final List<Double> values;
        private final double maxScale;
        private final String unit;

        BarChartView(android.content.Context ctx, List<Double> values,
                     double maxScale, String unit) {
            super(ctx);
            this.values = values;
            this.maxScale = maxScale;
            this.unit = unit;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (values.isEmpty()) return;
            float w = getWidth();
            float h = getHeight();
            float padB = 30f, padT = 34f;
            int n = values.size();
            float slot = w / n;
            float barW = Math.min(64f, slot * 0.55f);
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
            label.setColor(MUTED);
            label.setTextSize(26f);
            label.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i++) {
                double v = values.get(i);
                float frac = (float) Math.max(0, Math.min(1, v / maxScale));
                float barH = frac * (h - padT - padB);
                float cx = slot * i + slot / 2f;
                bar.setColor(v >= 7 ? ACCENT : GOLD);
                canvas.drawRoundRect(cx - barW / 2f, h - padB - barH,
                        cx + barW / 2f, h - padB, 10f, 10f, bar);
                canvas.drawText(String.format(Locale.US, "%.1f%s", v, unit),
                        cx, h - padB - barH - 10f, label);
            }
        }
    }
}
