package com.serafimApp.pushcontrol.NotificationControl;

import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.*;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import androidx.core.app.NotificationCompat;

import com.serafimApp.pushcontrol.DataBaze.DatabaseHelper;
import com.serafimApp.pushcontrol.DataBaze.NotificBD;
import com.serafimApp.pushcontrol.MainActivity;
import com.serafimApp.pushcontrol.R;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.USER_JPEG;

public class NotificationCatcherService extends NotificationListenerService {
	private static final int MAX_IMAGE_DIMENSION = 1024;
	private final ExecutorService executor = Executors.newSingleThreadExecutor();

	@Override
	public void onNotificationPosted(StatusBarNotification sbn) {
		if (sbn == null) return;
		// 2. Жесткий фильтр системного мусора (зарядка, скриншоты и т.д.)

		String packageName = sbn.getPackageName();
		if (packageName == null || packageName.equals("com.android.systemui") || packageName.equals("android")) {
			return;
		}

		Context context = getApplicationContext() != null ? getApplicationContext() : this;

		SharedPreferences prefs = context.getSharedPreferences(PREF_IS_NOTIFIGATION_ENBLE, Context.MODE_PRIVATE);
		if (!prefs.getBoolean(packageName, false)) {
			return;
		}

		Notification notification = sbn.getNotification();
		if (notification == null || notification.extras == null) {
			return;
		}

		Bundle extras = notification.extras;
		final String serverId = sbn.getKey() != null ? sbn.getKey() : "";
		final String notificationKey = sbn.getKey();
		final String title = extras.getString(Notification.EXTRA_TITLE, "");
		CharSequence textCharSequence = extras.getCharSequence(Notification.EXTRA_TEXT);
		final String text = textCharSequence != null ? textCharSequence.toString() : "";
		final boolean saveImages = prefs.getBoolean(USER_JPEG, false);
		final boolean hideOriginal = prefs.getBoolean(hideInShadeKey(packageName), false);
		final Context appContext = context;
		final String finalPackageName = packageName;

		executor.execute(() -> {
			try {
				byte[] imageBytes = saveImages ? extractImageBytes(appContext, extras) : null;
				NotificBD push = new NotificBD(finalPackageName, text, title, imageBytes, 0, serverId);

				DatabaseHelper dbHelper = new DatabaseHelper(appContext);
				try {
					if (push.getTitle().isEmpty()) {
						return;
					}
					long saveResult = dbHelper.insertNotification(push);
					if (saveResult < 0) {
						return;
					}
					if (saveResult > 0) {
						push.setId(saveResult);
						handleNotification(push);
						showPushControlSummaryNotification();
					}
					if (hideOriginal && notificationKey != null) {
						cancelNotification(notificationKey);
					}
				} finally {
					dbHelper.close();
				}
			} catch (Exception e) {
				e.printStackTrace();
			}
		});
	}

	private byte[] extractImageBytes(Context context, Bundle extras) {
		if (extras == null) return null;

		Object messagesObj = extras.get(Notification.EXTRA_MESSAGES);
		if (!(messagesObj instanceof Parcelable[])) return null;
		Parcelable[] messages = (Parcelable[]) messagesObj;
		if (messages.length == 0) return null;

		byte[] imageBytes = null;

		// СПЕЦИАЛЬНО ДЛЯ TELEGRAM, WHATSAPP И VIBER (MessagingStyle)
		Parcelable lastMessage = messages[messages.length - 1];
		if (lastMessage instanceof Bundle) {
			Bundle msgBundle = (Bundle) lastMessage;
			String mimeType = msgBundle.getString("dataMimeType", "");
			if (mimeType != null && mimeType.startsWith("image/")) {
				Object uriObj = msgBundle.get("dataUri");
				if (uriObj instanceof Uri) {
					imageBytes = decodeImageFromUri(context, (Uri) uriObj);
				}
			}
		}

		// МАКС и другие приложения: сканируем массив сообщений с конца к началу
		if (imageBytes == null) {
			for (int i = messages.length - 1; i >= 0; i--) {
				if (messages[i] instanceof Bundle) {
					Bundle msgBundle = (Bundle) messages[i];
					String type = msgBundle.getString("type", "");
					if (type != null && type.startsWith("image/")) {
						Object uriObj = msgBundle.get("uri");
						if (uriObj instanceof Uri) {
							imageBytes = decodeImageFromUri(context, (Uri) uriObj);
							if (imageBytes != null) break;
						}
					}
				}
			}
		}
		return imageBytes;
	}

	private byte[] decodeImageFromUri(Context context, Uri uri) {
		if (uri == null) return null;

		BitmapFactory.Options bounds = new BitmapFactory.Options();
		bounds.inJustDecodeBounds = true;
		try (InputStream is = context.getContentResolver().openInputStream(uri)) {
			if (is == null) return null;
			BitmapFactory.decodeStream(is, null, bounds);
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}

		if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIMENSION);

		try (InputStream is = context.getContentResolver().openInputStream(uri)) {
			if (is == null) return null;
			Bitmap bitmap = BitmapFactory.decodeStream(is, null, options);
			if (bitmap == null) return null;
			try {
				return bitmapToByteArray(bitmap);
			} finally {
				bitmap.recycle();
			}
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	private int calculateInSampleSize(int outWidth, int outHeight, int maxDimension) {
		int inSampleSize = 1;
		int maxSide = Math.max(outWidth, outHeight);
		while (maxSide / inSampleSize > maxDimension) {
			inSampleSize *= 2;
		}
		return Math.max(1, inSampleSize);
	}

	// Вспомогательный метод для перевода картинок в байты перед сохранением в SQLite
	private byte[] bitmapToByteArray(Bitmap bitmap) {
		if (bitmap == null) return null;
		ByteArrayOutputStream stream = new ByteArrayOutputStream();
		// Сжимаем в формат JPEG с качеством 75%, чтобы картинка весила немного и не тормозила БД
		bitmap.compress(Bitmap.CompressFormat.JPEG, 75, stream);
		return stream.toByteArray();
	}

	@Override
	public void onNotificationRemoved(StatusBarNotification sbn) {
	}

	@Override
	public void onDestroy() {
		executor.shutdown();
		super.onDestroy();
	}

	public void handleNotification(NotificBD push) {
		Intent intent = new Intent("NOTIFICATION_RECEIVED");
		intent.setPackage(getPackageName());
		intent.putExtra("package", push.getPackageName());
		intent.putExtra("title", push.getTitle());
		intent.putExtra("text", push.getText());
		intent.putExtra("id", push.getId());
		intent.putExtra("timestamp", currentTimestampUtc());
		sendBroadcast(intent);
	}

	private String currentTimestampUtc() {
		SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
		format.setTimeZone(TimeZone.getTimeZone("UTC"));
		return format.format(new Date());
	}

	private void showPushControlSummaryNotification() {
		NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

		// ВАЖНО: поменяли ID на v2, чтобы сбросить старый низкий приоритет в кэше телефона
		String channelId = "push_control_channel_v2";

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
				&& notificationManager.getNotificationChannel(channelId) == null) {
			NotificationChannel channel = new NotificationChannel(
					channelId,
					getString(R.string.notification_channel_name),
					NotificationManager.IMPORTANCE_DEFAULT
			);
			channel.setDescription(getString(R.string.notification_channel_description));
			notificationManager.createNotificationChannel(channel);
		}

		Intent intent = new Intent(this, MainActivity.class);
		intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);

		PendingIntent pendingIntent = PendingIntent.getActivity(
				this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
		);

		NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channelId)
				.setSmallIcon(R.drawable.ic_notification)
				.setContentTitle(getString(R.string.notification_summary_title))
				.setContentText(getString(R.string.notification_summary_text))
				// ВАЖНО: Поставили PRIORITY_DEFAULT вместо PRIORITY_LOW
				.setPriority(NotificationCompat.PRIORITY_DEFAULT)
				.setContentIntent(pendingIntent)
				.setAutoCancel(true);

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
				androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
						!= android.content.pm.PackageManager.PERMISSION_GRANTED) {
			return;
		}

		notificationManager.notify(NOTIFICATION_SUMMARY_ID, builder.build());
	}


}