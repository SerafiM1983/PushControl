package com.serafimApp.pushcontrol.DataBaze;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.*;

import com.serafimApp.pushcontrol.LogCat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class DatabaseHelper extends SQLiteOpenHelper {
	LogCat logCat = new LogCat(false);
	private static final String DATABASE_NAME = "notifications.db";
	private static final int DATABASE_VERSION = 3;
	private final Context context;

	public static final String TABLE_NAME = "captured_notifications";
	public static final String COLUMN_ID = "_id";
	public static final String COLUMN_PACKAGE = "package_name";
	public static final String COLUMN_TITLE = "title";
	public static final String COLUMN_TEXT = "text";
	public static final String COLUMN_TIMESTAMP = "timestamp";
	public static final String COLUMN_IMAGE = "notification_image";
	public static final String COLUMN_IMAGE_PATH = "image_path";
	public static final String COLUMN_SERVER_ID = "server_id";

	private static final String IMAGE_DIR_NAME = "notification_images";
	private static final int MAX_STORED_NOTIFICATIONS = 1000;
	private static final int MAX_AGE_DAYS = 30;
	private static final long VACUUM_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000;

	private static final String[] LIST_COLUMNS = {
			COLUMN_ID, COLUMN_PACKAGE, COLUMN_TITLE, COLUMN_TEXT, COLUMN_TIMESTAMP
	};

	private static final String TABLE_CREATE =
			"CREATE TABLE " + TABLE_NAME + " (" +
					COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
					COLUMN_PACKAGE + " TEXT, " +
					COLUMN_SERVER_ID + " TEXT," +
					COLUMN_TITLE + " TEXT, " +
					COLUMN_TEXT + " TEXT, " +
					COLUMN_TIMESTAMP + " DATETIME DEFAULT CURRENT_TIMESTAMP, " +
					COLUMN_IMAGE + " BLOB, " +
					COLUMN_IMAGE_PATH + " TEXT, " +
					"UNIQUE(" + COLUMN_PACKAGE + ", " + COLUMN_SERVER_ID + ", " + COLUMN_TEXT + ")" +
					");";

	public DatabaseHelper(Context context) {
		super(context, DATABASE_NAME, null, DATABASE_VERSION);
		Context appContext = context.getApplicationContext();
		this.context = appContext != null ? appContext : context;
	}

	@Override
	public void onCreate(SQLiteDatabase db) {
		db.execSQL(TABLE_CREATE);
		db.execSQL("CREATE INDEX IF NOT EXISTS idx_package ON " + TABLE_NAME + " (" + COLUMN_PACKAGE + ");");
		logCat.logShow(DATABASE_HELPER, "Таблица базы данных успешно созданна");
	}

	@Override
	public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
		if (oldVersion < 2) {
			addColumnIfMissing(db, COLUMN_SERVER_ID, "TEXT");
			addColumnIfMissing(db, COLUMN_IMAGE, "BLOB");
			try {
				db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_unique ON " + TABLE_NAME +
						" (" + COLUMN_PACKAGE + ", " + COLUMN_SERVER_ID + ", " + COLUMN_TEXT + ");");
			} catch (Exception e) {
				logCat.logShow(DATABASE_HELPER, "Ошибка при создании уникального индекса: " + e.getMessage());
			}
		}
		if (oldVersion < 3) {
			addColumnIfMissing(db, COLUMN_IMAGE_PATH, "TEXT");
			migrateBlobImagesToFiles(db);
		}
	}

	private void addColumnIfMissing(SQLiteDatabase db, String columnName, String columnType) {
		boolean exists = false;
		Cursor cursor = null;
		try {
			cursor = db.rawQuery("PRAGMA table_info(" + TABLE_NAME + ")", null);
			int nameIdx = cursor.getColumnIndex("name");
			while (nameIdx >= 0 && cursor.moveToNext()) {
				if (columnName.equals(cursor.getString(nameIdx))) {
					exists = true;
					break;
				}
			}
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка чтения схемы БД: " + e.getMessage());
		} finally {
			if (cursor != null) cursor.close();
		}
		if (!exists) {
			try {
				db.execSQL("ALTER TABLE " + TABLE_NAME + " ADD COLUMN " + columnName + " " + columnType + ";");
			} catch (Exception e) {
				logCat.logShow(DATABASE_HELPER, "Ошибка добавления колонки " + columnName + ": " + e.getMessage());
			}
		}
	}

	private void migrateBlobImagesToFiles(SQLiteDatabase db) {
		List<Long> ids = new ArrayList<>();
		Cursor cursor = null;
		try {
			cursor = db.query(TABLE_NAME, new String[]{COLUMN_ID}, COLUMN_IMAGE + " IS NOT NULL",
					null, null, null, null);
			while (cursor.moveToNext()) {
				ids.add(cursor.getLong(0));
			}
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка миграции картинок: " + e.getMessage());
			return;
		} finally {
			if (cursor != null) cursor.close();
		}

		for (Long id : ids) {
			byte[] blob = null;
			Cursor imageCursor = null;
			try {
				imageCursor = db.query(TABLE_NAME, new String[]{COLUMN_IMAGE}, COLUMN_ID + " = ?",
						new String[]{String.valueOf(id)}, null, null, null);
				if (imageCursor.moveToFirst()) {
					blob = imageCursor.getBlob(0);
				}
			} catch (Exception e) {
				logCat.logShow(DATABASE_HELPER, "Ошибка чтения BLOB при миграции: " + e.getMessage());
			} finally {
				if (imageCursor != null) imageCursor.close();
			}

			ContentValues values = new ContentValues();
			String savedName = (blob != null && blob.length > 0)
					? saveImageFile(blob, "legacy_" + id + ".jpg")
					: null;
			if (savedName != null) {
				values.put(COLUMN_IMAGE_PATH, savedName);
			}
			values.putNull(COLUMN_IMAGE);
			db.update(TABLE_NAME, values, COLUMN_ID + " = ?", new String[]{String.valueOf(id)});
		}
	}

	private File getImageDir() {
		File dir = new File(context.getFilesDir(), IMAGE_DIR_NAME);
		if (!dir.exists()) {
			dir.mkdirs();
		}
		return dir;
	}

	private String saveImageFile(byte[] bytes, String preferredName) {
		if (bytes == null || bytes.length == 0) {
			return null;
		}
		String fileName = (preferredName != null && !preferredName.trim().isEmpty())
				? new File(preferredName).getName()
				: UUID.randomUUID().toString() + ".jpg";
		File file = new File(getImageDir(), fileName);
		try (FileOutputStream out = new FileOutputStream(file)) {
			out.write(bytes);
			out.flush();
			return fileName;
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка сохранения картинки: " + e.getMessage());
			file.delete();
			return null;
		}
	}

	private byte[] readImageFile(String fileName) {
		if (fileName == null || fileName.isEmpty()
				|| fileName.contains("/") || fileName.contains("\\")) {
			return null;
		}
		File file = new File(getImageDir(), fileName);
		if (!file.exists()) {
			return null;
		}
		try (FileInputStream in = new FileInputStream(file);
		     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[8192];
			int read;
			while ((read = in.read(buffer)) != -1) {
				out.write(buffer, 0, read);
			}
			return out.toByteArray();
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка чтения картинки: " + e.getMessage());
			return null;
		}
	}

	private void deleteImageFile(String fileName) {
		if (fileName == null || fileName.isEmpty()
				|| fileName.contains("/") || fileName.contains("\\")) {
			return;
		}
		File file = new File(getImageDir(), fileName);
		if (file.exists()) {
			file.delete();
		}
	}

	private void deleteImageFiles(List<String> files) {
		for (String file : files) {
			deleteImageFile(file);
		}
	}

	private void deleteAllImageFiles() {
		File dir = getImageDir();
		File[] files = dir.listFiles();
		if (files == null) return;
		for (File file : files) {
			if (file.isFile()) {
				file.delete();
			}
		}
	}

	private String findImagePath(SQLiteDatabase db, String selection, String[] selectionArgs) {
		Cursor cursor = null;
		try {
			cursor = db.query(TABLE_NAME, new String[]{COLUMN_IMAGE_PATH}, selection,
					selectionArgs, null, null, null);
			if (cursor.moveToFirst()) {
				return cursor.isNull(0) ? null : cursor.getString(0);
			}
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка чтения пути картинки: " + e.getMessage());
		} finally {
			if (cursor != null) cursor.close();
		}
		return null;
	}

	/**
	 * Сохраняет уведомление в базу данных.
	 * @return ID новой строки (> 0) при вставке; 0 при дубле (картинка/заголовок обновлены);
	 *         -1 при ошибке.
	 */
	public long insertNotification(NotificBD push) {
		if (push == null) {
			return -1;
		}
		SQLiteDatabase db = this.getWritableDatabase();
		String newImageName = saveImageFile(push.getImage(), null);

		ContentValues values = new ContentValues();
		values.put(COLUMN_PACKAGE, push.getPackageName());
		values.put(COLUMN_SERVER_ID, push.getServerId());
		values.put(COLUMN_TITLE, push.getTitle());
		values.put(COLUMN_TEXT, push.getText());
		if (newImageName != null) {
			values.put(COLUMN_IMAGE_PATH, newImageName);
		}

		long newRowId = db.insertWithOnConflict(TABLE_NAME, null, values, SQLiteDatabase.CONFLICT_IGNORE);
		if (newRowId != -1) {
			logCat.logShow(DATABASE_HELPER, "Уведомление успешно сохранено в SQLite. ID строки: " + newRowId);
			pruneOldNotifications(db);
			return newRowId;
		}

		String where = COLUMN_PACKAGE + " = ? AND " + COLUMN_SERVER_ID + " = ? AND " + COLUMN_TEXT + " = ?";
		String[] whereArgs = new String[]{push.getPackageName(), push.getServerId(), push.getText()};

		ContentValues updateValues = new ContentValues();
		if (push.getTitle() != null) {
			updateValues.put(COLUMN_TITLE, push.getTitle());
		}
		String oldImageName = null;
		if (newImageName != null) {
			oldImageName = findImagePath(db, where, whereArgs);
			updateValues.put(COLUMN_IMAGE_PATH, newImageName);
			updateValues.putNull(COLUMN_IMAGE);
		}
		if (updateValues.size() > 0) {
			int updated = db.update(TABLE_NAME, updateValues, where, whereArgs);
			if (updated > 0) {
				if (newImageName != null && oldImageName != null && !oldImageName.equals(newImageName)) {
					deleteImageFile(oldImageName);
				}
				return 0;
			}
		}

		if (newImageName != null) {
			deleteImageFile(newImageName);
		}
		logCat.logShow(DATABASE_HELPER, "Ошибка при сохранении уведомления в SQLite");
		return -1;
	}

	private void pruneOldNotifications(SQLiteDatabase db) {
		try {
			String expiredWhere = COLUMN_TIMESTAMP + " < datetime('now', '-" + MAX_AGE_DAYS + " days')";
			List<String> expiredFiles = new ArrayList<>();
			Cursor expiredCursor = db.query(TABLE_NAME, new String[]{COLUMN_IMAGE_PATH},
					expiredWhere, null, null, null, null);
			try {
				while (expiredCursor.moveToNext()) {
					if (!expiredCursor.isNull(0)) {
						expiredFiles.add(expiredCursor.getString(0));
					}
				}
			} finally {
				expiredCursor.close();
			}
			db.delete(TABLE_NAME, expiredWhere, null);
			deleteImageFiles(expiredFiles);

			List<String> excessFiles = new ArrayList<>();
			Cursor excessCursor = db.rawQuery(
					"SELECT " + COLUMN_IMAGE_PATH + " FROM " + TABLE_NAME +
							" ORDER BY " + COLUMN_ID + " DESC LIMIT -1 OFFSET " + MAX_STORED_NOTIFICATIONS,
					null);
			try {
				while (excessCursor.moveToNext()) {
					if (!excessCursor.isNull(0)) {
						excessFiles.add(excessCursor.getString(0));
					}
				}
			} finally {
				excessCursor.close();
			}
			db.delete(TABLE_NAME,
					COLUMN_ID + " IN (SELECT " + COLUMN_ID + " FROM " + TABLE_NAME +
							" ORDER BY " + COLUMN_ID + " DESC LIMIT -1 OFFSET " + MAX_STORED_NOTIFICATIONS + ")",
					null);
			deleteImageFiles(excessFiles);
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка очистки старых уведомлений: " + e.getMessage());
		}
	}

	private List<NotificBD> queryNotifications(String selection, String[] selectionArgs, int limit, int offset) {
		List<NotificBD> list = new ArrayList<>();
		SQLiteDatabase db = this.getReadableDatabase();
		String limitClause = limit > 0
				? String.valueOf(limit) + " OFFSET " + Math.max(0, offset)
				: null;
		Cursor cursor = db.query(
				TABLE_NAME,
				LIST_COLUMNS,
				selection,
				selectionArgs,
				null, null,
				COLUMN_ID + " DESC",
				limitClause
		);

		if (cursor != null) {
			int pkgIdx = cursor.getColumnIndexOrThrow(COLUMN_PACKAGE);
			int titleIdx = cursor.getColumnIndexOrThrow(COLUMN_TITLE);
			int textIdx = cursor.getColumnIndexOrThrow(COLUMN_TEXT);
			int idIdx = cursor.getColumnIndexOrThrow(COLUMN_ID);
			int timestampIdx = cursor.getColumnIndexOrThrow(COLUMN_TIMESTAMP);
			if (cursor.moveToFirst()) {
				do {
					String pkg = cursor.getString(pkgIdx);
					String title = cursor.getString(titleIdx);
					String text = cursor.getString(textIdx);
					long id = cursor.getLong(idIdx);
					NotificBD notification = new NotificBD(pkg, text, title, null, id);
					notification.setTimestamp(cursor.getString(timestampIdx));
					list.add(notification);
				} while (cursor.moveToNext());
			}
			cursor.close();
		}
		return list;
	}

	public List<NotificBD> getNotificationsByPackage(String packageName) {
		return queryNotifications(COLUMN_PACKAGE + " = ?", new String[]{packageName}, -1, 0);
	}

	public List<NotificBD> getNotificationsByPackage(String packageName, int limit, int offset) {
		return queryNotifications(COLUMN_PACKAGE + " = ?", new String[]{packageName}, limit, offset);
	}

	public List<NotificBD> getAllNotifications() {
		return queryNotifications(null, null, -1, 0);
	}

	public List<NotificBD> getAllNotifications(int limit, int offset) {
		return queryNotifications(null, null, limit, offset);
	}

	public List<NotificBD> searchNotifications(String query, String packageName, int limit, int offset) {
		String normalizedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
		List<NotificBD> source = packageName != null
				? getNotificationsByPackage(packageName)
				: getAllNotifications();
		List<NotificBD> filtered = new ArrayList<>();
		if (normalizedQuery.isEmpty()) {
			filtered.addAll(source);
		} else {
			for (NotificBD notification : source) {
				String title = notification.getTitle() == null
						? "" : notification.getTitle().toLowerCase(Locale.ROOT);
				String text = notification.getText() == null
						? "" : notification.getText().toLowerCase(Locale.ROOT);
				if (title.contains(normalizedQuery) || text.contains(normalizedQuery)) {
					filtered.add(notification);
				}
			}
		}
		int from = Math.min(Math.max(0, offset), filtered.size());
		int to = limit > 0 ? Math.min(from + limit, filtered.size()) : filtered.size();
		return new ArrayList<>(filtered.subList(from, to));
	}

	public byte[] getNotificationImage(long id) {
		SQLiteDatabase db = this.getReadableDatabase();
		Cursor cursor = db.query(
				TABLE_NAME,
				new String[]{COLUMN_IMAGE_PATH, COLUMN_IMAGE},
				COLUMN_ID + " = ?",
				new String[]{String.valueOf(id)},
				null, null, null
		);
		try {
			if (cursor != null && cursor.moveToFirst()) {
				String path = cursor.isNull(0) ? null : cursor.getString(0);
				if (path != null && !path.isEmpty()) {
					byte[] fileBytes = readImageFile(path);
					if (fileBytes != null && fileBytes.length > 0) {
						return fileBytes;
					}
				}
				if (!cursor.isNull(1)) {
					return cursor.getBlob(1);
				}
			}
			return null;
		} finally {
			if (cursor != null) cursor.close();
		}
	}

	public void deleteItem(long id) {
		SQLiteDatabase db = this.getWritableDatabase();
		String where = COLUMN_ID + " = ?";
		String[] whereArgs = new String[]{String.valueOf(id)};
		String imagePath = findImagePath(db, where, whereArgs);
		db.delete(TABLE_NAME, where, whereArgs);
		deleteImageFile(imagePath);
	}

	public void clearAllNotifications() {
		SQLiteDatabase db = this.getWritableDatabase();
		db.delete(TABLE_NAME, null, null);
		deleteAllImageFiles();
	}

	public void clearNotificationsByPackage(String packageName) {
		SQLiteDatabase db = this.getWritableDatabase();
		String where = COLUMN_PACKAGE + " = ?";
		String[] whereArgs = new String[]{packageName};
		List<String> files = new ArrayList<>();
		Cursor cursor = null;
		try {
			cursor = db.query(TABLE_NAME, new String[]{COLUMN_IMAGE_PATH}, where, whereArgs,
					null, null, null);
			while (cursor.moveToNext()) {
				if (!cursor.isNull(0)) {
					files.add(cursor.getString(0));
				}
			}
		} catch (Exception e) {
			logCat.logShow(DATABASE_HELPER, "Ошибка чтения картинок при очистке: " + e.getMessage());
		} finally {
			if (cursor != null) cursor.close();
		}
		db.delete(TABLE_NAME, where, whereArgs);
		deleteImageFiles(files);
	}

	public static void scheduleVacuumIfDue(Context context) {
		if (context == null) return;
		final Context appContext = context.getApplicationContext() != null
				? context.getApplicationContext() : context;
		File dbFile = appContext.getDatabasePath(DATABASE_NAME);
		if (!dbFile.exists()) return;

		SharedPreferences prefs = appContext.getSharedPreferences(DELETE_COUNT_DB, Context.MODE_PRIVATE);
		long lastVacuum = prefs.getLong(KEY_LAST_VACUUM, 0L);
		long now = System.currentTimeMillis();
		if (lastVacuum > 0 && now - lastVacuum < VACUUM_INTERVAL_MS) {
			return;
		}
		prefs.edit().putLong(KEY_LAST_VACUUM, now).apply();
		runVacuum(appContext);
	}

	public static void runVacuum(final Context context) {
		if (context == null) return;
		final Context appContext = context.getApplicationContext() != null
				? context.getApplicationContext() : context;
		new Thread(() -> {
			SQLiteDatabase vacuumDb = null;
			try {
				File dbFile = appContext.getDatabasePath(DATABASE_NAME);
				if (!dbFile.exists()) return;
				vacuumDb = SQLiteDatabase.openDatabase(
						dbFile.getPath(),
						null,
						SQLiteDatabase.OPEN_READWRITE
				);
				vacuumDb.execSQL("VACUUM");
			} catch (Exception e) {
				new LogCat(false).logShow(DATABASE_HELPER, "Ошибка VACUUM = " + e);
			} finally {
				if (vacuumDb != null) {
					vacuumDb.close();
				}
			}
		}, "db-vacuum").start();
	}
}
