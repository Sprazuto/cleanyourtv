package io.github.shiruiliu.floatingclock;

import android.app.Notification;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Watches the TV's notifications so the pill can rotate the newest worthwhile one. Binding and
 * permission are Android's: the service only starts receiving once the owner grants notification
 * access (a settings row deep-links there, and the README documents the adb one-liner).
 *
 * Filtering keeps the pill honest: our own notice, group summaries, and bare ongoing/system
 * notices (services, status, progress spinners) never appear; a fresh notification always outranks
 * an ongoing one so a "ready to cast" does not pin the slot forever. Privacy: messaging-style and
 * message/social/email categories show only the app name, never message text; everything else is
 * emoji-stripped and clipped short.
 */
public class NotifyService extends NotificationListenerService {

    /** What the pill draws: the small text, plus the notification key so island mode sees "new". */
    static final class Note {
        final String text;
        final long postMs;
        final String key;

        Note(String text, long postMs, String key) {
            this.text = text;
            this.postMs = postMs;
            this.key = key;
        }
    }

    /** The current pick for the pill; null when nothing worth showing is up. */
    private static volatile Note current;

    /** The pill reads this every frame; null means the slot skips notifications this round. */
    static Note current() {
        return current;
    }

    private static void publish(Note note) {
        current = note;
    }

    /** True when this app already sits in the system's enabled-listeners list. */
    static boolean enabled(Context ctx) {
        String flat = android.provider.Settings.Secure.getString(ctx.getContentResolver(),
                "enabled_notification_listeners");
        return flat != null && flat.contains(ctx.getPackageName() + "/");
    }

    private final Map<String, Note> notes = new LinkedHashMap<>();
    private final Map<String, Boolean> ongoing = new LinkedHashMap<>();
    private final Map<String, String> labels = new LinkedHashMap<>();

    @Override
    public void onListenerConnected() {
        notes.clear();
        ongoing.clear();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) keep(sbn);
            }
        } catch (RuntimeException notBoundYet) {
            // Active list is unavailable until the binding settles; posts will fill it in.
        }
        elect();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        keep(sbn);
        elect();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        notes.remove(sbn.getKey());
        ongoing.remove(sbn.getKey());
        elect();
    }

    /** The newest fresh notification wins; only when none exists does an ongoing one show. */
    private void elect() {
        Note best = null, bestOngoing = null;
        for (Map.Entry<String, Note> e : notes.entrySet()) {
            if (Boolean.TRUE.equals(ongoing.get(e.getKey()))) {
                if (bestOngoing == null || e.getValue().postMs > bestOngoing.postMs) {
                    bestOngoing = e.getValue();
                }
            } else if (best == null || e.getValue().postMs > best.postMs) {
                best = e.getValue();
            }
        }
        publish(best != null ? best : bestOngoing);
    }

    /** Filters a notification into a Note, or drops it from the map when it is not worth a slot. */
    private void keep(StatusBarNotification sbn) {
        String key = sbn.getKey();
        Notification n = sbn.getNotification();
        String text = text(sbn, n);
        if (sbn.getPackageName().equals(getPackageName())
                || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || useless(n)
                || text.isEmpty()) {
            notes.remove(key);
            ongoing.remove(key);
            return;
        }
        notes.put(key, new Note(text, sbn.getPostTime(), key));
        ongoing.put(key, sbn.isOngoing());
    }

    /** Notices that are machinery, not news: services, status, bare progress bars. */
    private static boolean useless(Notification n) {
        String cat = n.category;
        if (Notification.CATEGORY_SERVICE.equals(cat)
                || Notification.CATEGORY_STATUS.equals(cat)
                || Notification.CATEGORY_SYSTEM.equals(cat)
                || Notification.CATEGORY_PROGRESS.equals(cat)) {
            return true;
        }
        return false;
    }

    /** The line for the pill: the app name for private content, else "title — body" cleaned. */
    private String text(StatusBarNotification sbn, Notification n) {
        if (privateContent(n)) return Emoji.clip(label(sbn.getPackageName()), 18);
        CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        if (title == null) title = n.extras.getCharSequence(Notification.EXTRA_TITLE_BIG);
        CharSequence body = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        String t = Emoji.strip(title), b = Emoji.strip(body);
        String line;
        if (t.isEmpty() && b.isEmpty()) line = label(sbn.getPackageName());
        else if (b.isEmpty() || b.equals(t)) line = t;
        else if (t.isEmpty()) line = b;
        else line = t + " — " + b;
        return Emoji.clip(line, 96);
    }

    /** Messages and social content stay private: the pill shows who wrote, never what. */
    private static boolean privateContent(Notification n) {
        String cat = n.category;
        if ("msg".equals(cat) // Notification.CATEGORY_MESSAGE, deprecated name
                || Notification.CATEGORY_EMAIL.equals(cat)
                || Notification.CATEGORY_SOCIAL.equals(cat)) {
            return true;
        }
        // A MessagingStyle conversation carries its lines in EXTRA_MESSAGES.
        return n.extras != null && n.extras.containsKey(Notification.EXTRA_MESSAGES);
    }

    private String label(String pkg) {
        String cached = labels.get(pkg);
        if (cached != null) return cached;
        String name = pkg;
        try {
            ApplicationInfo app = getPackageManager().getApplicationInfo(pkg, 0);
            CharSequence label = getPackageManager().getApplicationLabel(app);
            if (label != null && label.length() > 0) name = label.toString();
        } catch (PackageManager.NameNotFoundException gone) {
            // keep the package name
        }
        labels.put(pkg, name);
        return name;
    }
}
