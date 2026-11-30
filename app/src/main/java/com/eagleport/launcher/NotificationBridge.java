package com.eagleport.launcher;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;

/** Android owns notification contents. Nothing is written to disk or sent off-device. */
public final class NotificationBridge extends NotificationListenerService {

  interface Observer {
    void changed();
  }

  private static volatile NotificationBridge connected;
  private static final Set<Observer> observers = new CopyOnWriteArraySet<>();

  static void observe(Observer observer) {
    observers.add(observer);
  }

  static void unobserve(Observer observer) {
    observers.remove(observer);
  }

  private static void signal() {
    for (Observer observer : observers) observer.changed();
  }

  static boolean granted(Context c) {
    if (!supported(c)) return false;
    NotificationManager manager = (NotificationManager) c.getSystemService(
      Context.NOTIFICATION_SERVICE
    );
    ComponentName own = new ComponentName(c, NotificationBridge.class);
    if (android.os.Build.VERSION.SDK_INT >= 27) return (
      manager != null && manager.isNotificationListenerAccessGranted(own)
    );
    String listeners = android.provider.Settings.Secure.getString(
      c.getContentResolver(),
      "enabled_notification_listeners"
    );
    if (listeners != null) for (String value : listeners.split(":"))
      if (own.equals(ComponentName.unflattenFromString(value))) return true;
    return false;
  }

  static boolean supported(Context c) {
    android.app.ActivityManager manager =
      (android.app.ActivityManager) c.getSystemService(
        Context.ACTIVITY_SERVICE
      );
    return (
      android.os.Build.VERSION.SDK_INT > 29 ||
      manager == null ||
      !manager.isLowRamDevice()
    );
  }

  static boolean ready() {
    return connected != null;
  }

  static List<StatusBarNotification> active() {
    NotificationBridge service = connected;
    if (service == null) return Collections.emptyList();
    try {
      StatusBarNotification[] all = service.getActiveNotifications();
      if (all == null) return Collections.emptyList();
      List<StatusBarNotification> list = new ArrayList<>(Arrays.asList(all));
      list.sort((a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
      return list;
    } catch (SecurityException e) {
      return Collections.emptyList();
    }
  }

  static void dismiss(String key) {
    NotificationBridge service = connected;
    if (service != null) try {
      service.cancelNotification(key);
    } catch (SecurityException ignored) {}
  }

  static void release() {
    NotificationBridge service = connected;
    if (service != null) service.requestUnbind();
  }

  @Override
  public void onListenerConnected() {
    super.onListenerConnected();
    if (
      !supported(this) || !new Prefs(this).bool("feature_notifications", false)
    ) {
      requestUnbind();
      return;
    }
    connected = this;
    signal();
  }

  @Override
  public void onListenerDisconnected() {
    connected = null;
    signal();
    super.onListenerDisconnected();
  }

  @Override
  public void onNotificationPosted(StatusBarNotification n) {
    signal();
  }

  @Override
  public void onNotificationRemoved(StatusBarNotification n) {
    signal();
  }

  @Override
  public void onDestroy() {
    if (connected == this) connected = null;
    signal();
    super.onDestroy();
  }
}
