package app.revanced.extension.tv;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.service.notification.StatusBarNotification;
import android.util.Log;

/**
 * Makes YouTube's existing media notification visible enough for Android TV system UI.
 *
 * <p>YouTube already publishes a {@link Notification#CATEGORY_TRANSPORT} notification with a
 * MediaStyle template and Play/Pause/Stop actions. On the target TV it is posted on a notification
 * channel with {@code IMPORTANCE_LOW}, so the system may not show it as a media control surface.
 * This class locates that active transport notification and raises only that channel to
 * {@link NotificationManager#IMPORTANCE_DEFAULT}. It does not create a second MediaSession.
 */
public final class MediaSessionChannelAdjuster {
    private static final String TAG = "TvKeyHandler";
    private static boolean adjusted;

    private MediaSessionChannelAdjuster() {
    }

    public static void ensure(Activity activity) {
        if (adjusted || activity == null) {
            return;
        }

        try {
            final NotificationManager notificationManager =
                (NotificationManager) activity.getSystemService(Activity.NOTIFICATION_SERVICE);

            // YouTube's media notification channel is the same stable id on the supported
            // 20.40.45 target. Update it directly so the fix does not depend on the media
            // notification already being active when the first D-pad event arrives.
            updateChannel(notificationManager, "7");

            final StatusBarNotification[] active = notificationManager.getActiveNotifications();
            debug("MediaSessionChannelAdjuster activeCount=" + active.length);

            for (StatusBarNotification statusBarNotification : active) {
                final Notification notification = statusBarNotification.getNotification();
                debug("MediaSessionChannelAdjuster notification category="
                    + (notification == null ? null : notification.category));
                if (notification == null
                    || !Notification.CATEGORY_TRANSPORT.equals(notification.category)) {
                    continue;
                }

                final String channelId = notification.getChannelId();
                updateChannel(notificationManager, channelId);
                adjusted = true;
                return;
            }
        } catch (RuntimeException ignored) {
            debug("MediaSessionChannelAdjuster failed: " + ignored);
            // Channel/notification access is best-effort and must never break navigation.
        }
    }

    private static void updateChannel(NotificationManager manager, String channelId) {
        final NotificationChannel channel = manager.getNotificationChannel(channelId);
        if (channel == null || channel.getImportance() >= NotificationManager.IMPORTANCE_DEFAULT) {
            return;
        }

        final NotificationChannel updated = new NotificationChannel(
            channelId,
            channel.getName(),
            NotificationManager.IMPORTANCE_DEFAULT
        );
        updated.setDescription(channel.getDescription());
        updated.setGroup(channel.getGroup());
        updated.setSound(channel.getSound(), channel.getAudioAttributes());
        updated.enableVibration(channel.shouldVibrate());
        updated.setShowBadge(channel.canShowBadge());
        manager.createNotificationChannel(updated);
        debug("MediaSessionChannelAdjuster attempted channel update=" + channelId);
    }

    private static void debug(String message) {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, message);
        }
    }
}
