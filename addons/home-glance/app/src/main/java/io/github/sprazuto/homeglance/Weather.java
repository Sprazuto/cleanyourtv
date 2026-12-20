package io.github.sprazuto.homeglance;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Open-Meteo, free and keyless: a geocoding lookup turns the city's name into a position, and the forecast
 * endpoint answers the current temperature and a WMO weather code. Pure Java, so the unit tests run on the JVM.
 */
final class Weather {
    static final int COLOUR = 0xFF42A5F5;

    private Weather() {
    }

    static String geocodeUrl(String city) {
        return "https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&name="
                + URLEncoder.encode(city, StandardCharsets.UTF_8);
    }

    static String forecastUrl(double lat, double lon) {
        return String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,weather_code&timezone=auto", lat, lon);
    }

    /** The first result's position, or null when the name matched nothing. */
    static double[] geocode(String json) {
        try {
            JSONArray results = new JSONObject(json).optJSONArray("results");
            if (results == null || results.length() == 0) return null;
            JSONObject first = results.getJSONObject(0);
            return new double[] {first.getDouble("latitude"), first.getDouble("longitude")};
        } catch (Exception e) {
            return null;
        }
    }

    /** "26°C · Berawan", or null when the answer held no current block. */
    static String current(String json) {
        try {
            JSONObject current = new JSONObject(json).optJSONObject("current");
            if (current == null) return null;
            int celsius = (int) Math.round(current.getDouble("temperature_2m"));
            return celsius + "°C · " + describe(current.optInt("weather_code", -1));
        } catch (Exception e) {
            return null;
        }
    }

    /** WMO weather codes, in Indonesian; the handful the API can send. */
    static String describe(int code) {
        switch (code) {
            case 0: return "Cerah";
            case 1: return "Sebagian besar cerah";
            case 2: return "Berawan sebagian";
            case 3: return "Berawan";
            case 45:
            case 48: return "Berkabut";
            case 51:
            case 53:
            case 55: return "Gerimis";
            case 56:
            case 57: return "Gerimis beku";
            case 61:
            case 63:
            case 65: return "Hujan";
            case 66:
            case 67: return "Hujan beku";
            case 71:
            case 73:
            case 75:
            case 77: return "Salju";
            case 80:
            case 81:
            case 82: return "Hujan lokal";
            case 85:
            case 86: return "Salju lokal";
            case 95: return "Badai petir";
            case 96:
            case 99: return "Badai petir es";
            default: return "Cuaca";
        }
    }
}
