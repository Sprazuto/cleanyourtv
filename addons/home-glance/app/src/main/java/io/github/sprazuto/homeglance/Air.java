package io.github.sprazuto.homeglance;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Air quality from Open-Meteo's free, keyless air-quality API (CAMS data): the US AQI plus
 * PM2.5 for the saved position. The label follows the US EPA bands, in Indonesian.
 */
final class Air {
    static final int COLOUR = 0xFF66BB6A;

    private Air() {
    }

    static String url(double lat, double lon) {
        return String.format(Locale.US,
                "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f"
                        + "&current=us_aqi,pm2_5", lat, lon);
    }

    /** The current US AQI, or -1. */
    static int aqi(String json) {
        try {
            JSONObject current = new JSONObject(json).optJSONObject("current");
            return current == null ? -1 : current.optInt("us_aqi", -1);
        } catch (Exception e) {
            return -1;
        }
    }

    /** Current PM2.5 in µg/m³, or NaN. */
    static double pm25(String json) {
        try {
            JSONObject current = new JSONObject(json).optJSONObject("current");
            return current == null ? Double.NaN : current.optDouble("pm2_5", Double.NaN);
        } catch (Exception e) {
            return Double.NaN;
        }
    }

    /** US AQI bands: 0–50 Baik, 51–100 Sedang, 101–150 Sensitif, 151–200 Tidak sehat,
     * 201–300 Sangat tidak sehat, 301+ Berbahaya. */
    static String label(int aqi) {
        if (aqi < 0) return "";
        if (aqi <= 50) return "Baik";
        if (aqi <= 100) return "Sedang";
        if (aqi <= 150) return "Sensitif";
        if (aqi <= 200) return "Tidak sehat";
        if (aqi <= 300) return "Sangat tidak sehat";
        return "Berbahaya";
    }

    /** "AQI 95 · Sedang" for the chip, or null without a reading. */
    static String text(String json) {
        int aqi = aqi(json);
        return aqi < 0 ? null : "AQI " + aqi + " · " + label(aqi);
    }
}
