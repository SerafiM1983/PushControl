package com.serafimApp.pushcontrol.utils;

import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.PREF_IS_NOTIFIGATION_ENBLE;
import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.PREF_SEND_ERROR_REPORTS;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class ErrorReporter {
	private static final String TAG = "ErrorReporter";
	private static final String ENDPOINT =
			"https://kopilka-znanii.duckdns.org/api/apps/pushcontrol/errors";
	private static final String PENDING_KEY = "pending_error_reports";
	private static final int MAX_PENDING = 10;
	private static final int CONNECT_TIMEOUT_MS = 2500;
	private static final int READ_TIMEOUT_MS = 2500;
	private static final int CRASH_WAIT_MS = 3500;
	private static final int MAX_MESSAGE_LENGTH = 2000;
	private static final int MAX_STACK_TRACE_LENGTH = 20000;

	private static boolean installed = false;

	private ErrorReporter() {
	}

	public static synchronized void install(Application app) {
		if (installed) {
			return;
		}
		installed = true;

		final Thread.UncaughtExceptionHandler previous =
				Thread.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
			try {
				reportCrash(app, thread, throwable);
			} catch (Throwable ignored) {
				// Отчёт об ошибке не должен мешать завершению упавшего процесса.
			}
			if (previous != null) {
				previous.uncaughtException(thread, throwable);
			} else {
				android.os.Process.killProcess(android.os.Process.myPid());
				System.exit(1);
			}
		});

		flushPendingAsync(app);
	}

	public static void clearPending(Context context) {
		SharedPreferences prefs = prefs(context);
		prefs.edit().remove(PENDING_KEY).apply();
	}

	private static void reportCrash(Application app, Thread thread, Throwable throwable) {
		SharedPreferences prefs = prefs(app);
		if (!prefs.getBoolean(PREF_SEND_ERROR_REPORTS, true)) {
			return;
		}
		String payload = buildPayload(app, thread, throwable);
		if (payload == null) {
			return;
		}
		enqueue(app, payload);

		Thread sender = new Thread(() -> flushPending(app), "pushcontrol-error-sender");
		sender.setDaemon(true);
		sender.start();
		try {
			sender.join(CRASH_WAIT_MS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void flushPendingAsync(Application app) {
		Thread sender = new Thread(() -> flushPending(app), "pushcontrol-error-flusher");
		sender.setDaemon(true);
		sender.start();
	}

	private static void flushPending(Context context) {
		SharedPreferences prefs = prefs(context);
		if (!prefs.getBoolean(PREF_SEND_ERROR_REPORTS, true)) {
			return;
		}
		List<String> pending = readPending(prefs);
		for (String payload : pending) {
			if (!postJson(payload)) {
				break;
			}
			removePending(prefs, payload);
		}
	}

	private static String buildPayload(Application app, Thread thread, Throwable throwable) {
		try {
			JSONObject json = new JSONObject();
			json.put("source", "uncaught");
			json.put("message", truncate(throwable.toString(), MAX_MESSAGE_LENGTH));
			json.put("stackTrace", truncate(Log.getStackTraceString(throwable),
					MAX_STACK_TRACE_LENGTH));
			json.put("appVersion", appVersion(app));
			json.put("deviceModel", truncate(deviceModel(), 200));
			json.put("androidVersion",
					Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
			json.put("threadName", truncate(thread == null ? null : thread.getName(), 120));
			json.put("fatal", true);
			json.put("occurredAt", System.currentTimeMillis());
			return json.toString();
		} catch (Exception e) {
			return null;
		}
	}

	private static String appVersion(Application app) {
		try {
			PackageInfo info = app.getPackageManager()
					.getPackageInfo(app.getPackageName(), 0);
			return info.versionName == null ? "unknown" : info.versionName;
		} catch (Exception e) {
			return "unknown";
		}
	}

	private static String deviceModel() {
		String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
		String model = Build.MODEL == null ? "" : Build.MODEL.trim();
		if (manufacturer.isEmpty()) {
			return model;
		}
		if (model.toLowerCase().startsWith(manufacturer.toLowerCase())) {
			return model;
		}
		return manufacturer + " " + model;
	}

	private static String truncate(String value, int maxLength) {
		if (value == null) {
			return "";
		}
		return value.length() <= maxLength ? value : value.substring(0, maxLength);
	}

	private static SharedPreferences prefs(Context context) {
		return context.getSharedPreferences(PREF_IS_NOTIFIGATION_ENBLE, Context.MODE_PRIVATE);
	}

	private static void enqueue(Context context, String payload) {
		synchronized (ErrorReporter.class) {
			SharedPreferences prefs = prefs(context);
			List<String> pending = readPending(prefs);
			pending.add(payload);
			while (pending.size() > MAX_PENDING) {
				pending.remove(0);
			}
			writePending(prefs, pending);
		}
	}

	private static void removePending(SharedPreferences prefs, String payload) {
		synchronized (ErrorReporter.class) {
			List<String> pending = readPending(prefs);
			if (pending.remove(payload)) {
				writePending(prefs, pending);
			}
		}
	}

	private static List<String> readPending(SharedPreferences prefs) {
		List<String> result = new ArrayList<>();
		String raw = prefs.getString(PENDING_KEY, null);
		if (raw == null || raw.isEmpty()) {
			return result;
		}
		try {
			JSONArray array = new JSONArray(raw);
			for (int i = 0; i < array.length(); i++) {
				String item = array.optString(i, null);
				if (item != null && !item.isEmpty()) {
					result.add(item);
				}
			}
		} catch (Exception ignored) {
			prefs.edit().remove(PENDING_KEY).apply();
		}
		return result;
	}

	private static void writePending(SharedPreferences prefs, List<String> pending) {
		JSONArray array = new JSONArray();
		for (String item : pending) {
			array.put(item);
		}
		if (pending.isEmpty()) {
			prefs.edit().remove(PENDING_KEY).commit();
		} else {
			prefs.edit().putString(PENDING_KEY, array.toString()).commit();
		}
	}

	private static boolean postJson(String payload) {
		HttpURLConnection connection = null;
		try {
			URL url = new URL(ENDPOINT);
			connection = (HttpURLConnection) url.openConnection();
			connection.setRequestMethod("POST");
			connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
			connection.setReadTimeout(READ_TIMEOUT_MS);
			connection.setDoOutput(true);
			connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
			connection.setRequestProperty("Accept", "application/json");
			byte[] body = payload.getBytes(StandardCharsets.UTF_8);
			connection.setFixedLengthStreamingMode(body.length);
			try (OutputStream out = connection.getOutputStream()) {
				out.write(body);
			}
			int code = connection.getResponseCode();
			InputStream stream = code >= 400
					? connection.getErrorStream()
					: connection.getInputStream();
			if (stream != null) {
				try (InputStream in = stream) {
					byte[] buffer = new byte[256];
					while (in.read(buffer) != -1) {
						// Читаем ответ, чтобы соединение корректно завершилось.
					}
				}
			}
			return code >= 200 && code < 300;
		} catch (Exception e) {
			Log.d(TAG, "Не удалось отправить отчёт об ошибке: " + e.getMessage());
			return false;
		} finally {
			if (connection != null) {
				connection.disconnect();
			}
		}
	}
}
