import com.fein.health.Db;
import com.fein.health.Updater;

/** Plain-main tests for Db's pure helpers. Run by build.sh before packaging. */
public class LogicTest {
    private static int checks = 0;

    private static void eq(Object actual, Object expected, String label) {
        checks++;
        if (!String.valueOf(actual).equals(String.valueOf(expected))) {
            throw new AssertionError(label + ": expected " + expected + " got " + actual);
        }
    }

    private static void near(double actual, double expected, double tol, String label) {
        checks++;
        if (Math.abs(actual - expected) > tol) {
            throw new AssertionError(label + ": expected ~" + expected + " got " + actual);
        }
    }

    public static void main(String[] args) {
        long hour = 3600_000L;
        eq(Db.sleepMinutes(0, 8 * hour), 480L, "8h sleep");
        eq(Db.sleepMinutes(1000, 1000), 0L, "zero sleep");
        eq(Db.sleepMinutes(2000, 1000), 0L, "wake before bed");
        eq(Db.fmtDuration(480), "8h", "fmt 8h");
        eq(Db.fmtDuration(465), "7h 45m", "fmt 7h45");
        eq(Db.fmtDuration(45), "45m", "fmt 45m");
        near(Db.bmi(35, 168), 12.4, 0.05, "bmi start");
        near(Db.bmi(50, 168), 17.7, 0.05, "bmi target");
        eq(Db.bmiLabel(12.4), "underweight", "bmi label low");
        eq(Db.bmiLabel(21), "healthy range", "bmi label ok");
        eq(Db.validWeight(35.5), true, "valid weight");
        eq(Db.validWeight(5), false, "invalid weight low");
        eq(Db.validWeight(500), false, "invalid weight high");
        eq(Db.adherencePercent(5), 100, "adherence full");
        eq(Db.adherencePercent(3), 60, "adherence 3/5");
        eq(Db.adherencePercent(9), 100, "adherence capped");
        eq(Db.slotIndex("lunch"), 2, "slot lunch");
        eq(Db.slotIndex("nope"), 5, "slot fallback extra");
        eq(Db.addDays("2026-12-31", 1), "2027-01-01", "addDays year rollover");
        eq(Db.addDays("2026-03-01", -1), "2026-02-28", "addDays month back");
        eq(Db.SLOT_KEYS.length, Db.SLOT_NAMES.length, "slot arrays aligned");
        eq(Db.SLOT_KEYS.length, Db.SLOT_HINTS.length, "hint arrays aligned");
        eq(Db.SLOT_KEYS.length, Db.SLOT_REMINDERS.length, "reminder arrays aligned");
        // Smart schedule: nothing logged -> planned times.
        int[] s0 = Db.suggestedMinutes(new int[]{-1, -1, -1, -1, -1});
        eq(Db.hhmmOf(s0[0]), "08:30", "plan breakfast");
        eq(Db.hhmmOf(s0[4]), "20:30", "plan dinner");
        // Breakfast 2h late (10:30): snack 12:00, lunch 13:30, then back on plan.
        int[] s1 = Db.suggestedMinutes(new int[]{630, -1, -1, -1, -1});
        eq(Db.hhmmOf(s1[1]), "12:00", "late breakfast shifts snack");
        eq(Db.hhmmOf(s1[2]), "13:30", "late breakfast shifts lunch");
        eq(Db.hhmmOf(s1[3]), "17:00", "evening snack rejoins plan");
        eq(Db.hhmmOf(s1[4]), "20:30", "dinner rejoins plan");
        // Breakfast very late (11:30): snack 13:00, lunch 14:30, snack2 17:00.
        int[] s2 = Db.suggestedMinutes(new int[]{690, -1, -1, -1, -1});
        eq(Db.hhmmOf(s2[1]), "13:00", "very late breakfast snack");
        eq(Db.hhmmOf(s2[2]), "14:30", "very late breakfast lunch");
        eq(Db.hhmmOf(s2[3]), "17:00", "very late breakfast snack2");
        // Lunch late (15:00): evening snack 17:30, dinner still 20:30.
        int[] s3 = Db.suggestedMinutes(new int[]{510, 660, 900, -1, -1});
        eq(Db.hhmmOf(s3[3]), "17:30", "late lunch shifts snack2");
        eq(Db.hhmmOf(s3[4]), "20:30", "late lunch dinner on plan");
        // Evening snack at 20:00: dinner capped at 21:30, not 22:00.
        int[] s4 = Db.suggestedMinutes(new int[]{510, 660, 780, 1200, -1});
        eq(Db.hhmmOf(s4[4]), "21:30", "dinner capped");
        // Early breakfast never pulls later meals earlier.
        int[] s5 = Db.suggestedMinutes(new int[]{390, -1, -1, -1, -1});
        eq(Db.hhmmOf(s5[1]), "11:00", "early breakfast keeps snack time");
        eq(Db.minutesOf("13:45"), 825, "minutesOf");
        eq(Db.minutesOf("junk"), -1, "minutesOf invalid");
        eq(Db.targetSleepMinutes(23 * 60, 7 * 60), 480, "sleep target 11pm-7am = 8h");
        eq(Db.targetSleepMinutes(22 * 60 + 30, 6 * 60 + 30), 480, "sleep target shifted");
        eq(Db.targetSleepMinutes(0, 8 * 60), 480, "sleep target midnight-8am");
        eq(Updater.isNewer(3, 2), true, "update newer");
        eq(Updater.isNewer(2, 2), false, "update same");
        eq(Updater.isNewer(1, 2), false, "update older");
        eq(Db.hhmmFrom12(12, 0, false), "00:00", "12 AM = midnight");
        eq(Db.hhmmFrom12(12, 30, true), "12:30", "12 PM = noon");
        eq(Db.hhmmFrom12(1, 5, true), "13:05", "1 PM");
        eq(Db.hhmmFrom12(11, 0, true), "23:00", "11 PM bedtime");
        eq(Db.hhmmFrom12(7, 0, false), "07:00", "7 AM wake");
        eq(Db.hhmmFrom12(8, 30, true), "20:30", "8:30 PM dinner");
        System.out.println("LogicTest: " + checks + " checks passed");
    }
}
