package com.serafimApp.pushcontrol.utils;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;

import com.serafimApp.pushcontrol.Dialog.DialogPermission;
import com.serafimApp.pushcontrol.R;

/**
 * Инкапсулирует проверку и запрос разрешений (Notification Listener + POST_NOTIFICATIONS),
 * скрывая запутанную логику диалогов из {@code MainActivity}.
 */
public class PermissionHelper {

    public static boolean isNotificationListenerEnabled(Context context) {
        String enabledListeners = Settings.Secure.getString(
                context.getContentResolver(),
                "enabled_notification_listeners"
        );
        return isListenerEnabled(enabledListeners, context.getPackageName());
    }

    static boolean isListenerEnabled(String enabledListeners, String packageName) {
        if (enabledListeners == null || enabledListeners.isEmpty()
                || packageName == null || packageName.isEmpty()) {
            return false;
        }
        String prefix = packageName + "/";
        for (String listener : enabledListeners.split(":")) {
            if (listener.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static void ensurePermissions(AppCompatActivity activity, FragmentManager fm) {
        if (!isNotificationListenerEnabled(activity)) {
            // 1. Просим включить Notification Listener
            DialogPermission dialog1 = new DialogPermission();
            dialog1.dialogNotificationListenerPermission(fm, buttonId -> {
                if (buttonId == R.id.app_permission_ok) {
                    activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                } else if (buttonId == R.id.app_permission_off) {
                    if (!isNotificationListenerEnabled(activity)) {
                        // 2. Если listener всё ещё выключен — ведём в детали приложения
                        DialogPermission dialog2 = new DialogPermission();
                        dialog2.dialogPostNotificationPermission(fm, btn2 -> {
                            if (btn2 == R.id.app_permission_ok) {
                                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                intent.setData(Uri.fromParts("package", activity.getPackageName(), null));
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                activity.startActivity(intent);
                            }
                        });
                    }
                }
            });
        } else if (ContextCompat.checkSelfPermission(activity, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            // Listener включён, но нет разрешения на показ уведомлений
            ActivityCompat.requestPermissions(activity,
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 101);
        }
    }
}
