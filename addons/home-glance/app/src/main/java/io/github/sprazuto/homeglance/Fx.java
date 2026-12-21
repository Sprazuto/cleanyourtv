package io.github.sprazuto.homeglance;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Exchange rates from frankfurter.dev — free, keyless, publishing the ECB reference rates
 * once a weekday. The chip always carries the rate's own date, so a weekend's Friday rate
 * is visibly dated instead of looking fresh.
 */
final class Fx {
    static final int COLOUR = 0xFFA5D6A7;
    /** Selectable pairs; "USDIDR" means 1 USD in IDR. The settings row cycles these. */
    static final String[] PAIRS = {"USDIDR", "EURIDR", "SGDIDR", "JPYIDR", "AUDIDR", "GBPIDR"};

    private Fx() {
    }

    static String url(String pair) {
        String p = pair == null || pair.length() < 6 ? "USDIDR" : pair;
        return "https://api.frankfurter.dev/v1/latest?from=" + p.substring(0, 3)
                + "&to=" + p.substring(3, 6);
    }

    /** The day's rate for the pair's quote, or NaN. */
    static double rate(String json, String pair) {
        try {
            JSONObject rates = new JSONObject(json).optJSONObject("rates");
            if (rates == null) return Double.NaN;
            return rates.optDouble(pair.substring(3, 6), Double.NaN);
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    /** The ECB publication date ("2026-12-18"), or "" — shown so stale rates read as stale. */
    static String date(String json) {
        try {
            return new JSONObject(json).optString("date", "");
        } catch (Exception e) {
            return "";
        }
    }

    /** "USD→IDR 18.420 · 18 Des" — base, counter, rate and the rate's own date. */
    static String text(String json, String pair) {
        double r = rate(json, pair);
        if (Double.isNaN(r) || pair.length() < 6) return null;
        String base = pair.substring(0, 3);
        String quote = pair.substring(3, 6);
        String day = date(json);
        String dayText = "";
        if (!day.isEmpty()) {
            try {
                dayText = " · " + DateTimeFormatter.ofPattern("d MMM", new Locale("id"))
                        .format(LocalDate.parse(day));
            } catch (Exception ignored) {
            }
        }
        return base + "→" + quote + " " + format(r) + dayText;
    }

    /** Thousands-grouped with an Indonesian dot; trims to 2 decimals when needed. */
    static String format(double rate) {
        if (rate >= 1000) {
            return String.format(Locale.US, "%,.0f", rate).replace(',', '.');
        }
        return String.format(Locale.US, "%,.2f", rate).replace(',', '.');
    }
}
