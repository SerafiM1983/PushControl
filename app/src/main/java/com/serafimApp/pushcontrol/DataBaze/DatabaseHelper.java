package com.serafimApp.pushcontrol.DataBaze;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.*;

import com.serafimApp.pushcontrol.LogCat;

import java.util.ArrayList;
import java.util.List;

public class DatabaseHelper extends SQLiteOpenHelper {
	LogCat logCat = new LogCat(false); // Отключен лог
	// Настройки базы данных
	private static final String DATABASE_NAME = "notifications.db";
	private static final int DATABASE_VERSION = 2;
	private final Context context;

	// Названия таблицы и столбцов
	public static final String TABLE_NAME = "captured_notifications";
	public static final String COLUMN_ID = "_id";
	public static final String COLUMN_PACKAGE = "package_name";
	public static final String COLUMN_TITLE = "title";
	public static final String COLUMN_TEXT = "text";
	public static final String COLUMN_TIMESTAMP = "timestamp";
	public static final String COLUMN_IMAGE = "notification_image";
	public static final String COLUMN_SERVER_ID = "server_id";
	private static final String[] LIST_COLUMNS = {
			COLUMN_ID, COLUMN_PACKAGE, COLUMN_TITLE, COLUMN_TEXT, COLUMN_TIMESTAMP
	};

	// SQL-запрос для создания таблицы
	private static final String TABLE_CREATE =
			"CREATE TABLE " + TABLE_NAME + " (" +
					COLUMN_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
					COLUMN_PACKAGE + " TEXT, " +
					COLUMN_SERVER_ID + " TEXT," +
					COLUMN_TITLE + " TEXT, " +
					COLUMN_TEXT + " TEXT, " +
					COLUMN_TIMESTAMP + " DATETIME DEFAULT CURRENT_TIMESTAMP, " +
					COLUMN_IMAGE + " BLOB, " +
					// Умная уникальность: защищает и от повторов системных пушей, и от дублей внутри чатов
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
		// Создаем индекс для быстрого поиска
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


	/**
	 * Метод для сохранения уведомления в базу данных
	 */
	/**
	 * Сохраняет уведомление в базу данных.
	 * @return ID новой строки (> 0) при вставке; 0 при дубле (картинка/заголовок обновлены);
	 *         -1 при ошибке.
	 */
	public long insertNotification(NotificBD push) {
		SQLiteDatabase db = this.getWritableDatabase();
		ContentValues values = new ContentValues();

		values.put(COLUMN_PACKAGE, push.getPackageName());
		values.put(COLUMN_SERVER_ID, push.getServerId());
		values.put(COLUMN_TITLE, push.getTitle());
		values.put(COLUMN_TEXT, push.getText());
		values.put(COLUMN_IMAGE, push.getImage());

		long newRowId = db.insertWithOnConflict(TABLE_NAME, null, values, SQLiteDatabase.CONFLICT_IGNORE);
		if (newRowId != -1) {
			logCat.logShow(DATABASE_HELPER, "Уведомление успешно сохранено в SQLite. ID строки: " + newRowId);
			return newRowId;
		}

		// Дубль по UNIQUE(package_name, server_id, text): обновляем картинку и заголовок
		// (иконка/вложение могло догрузиться позже).
		ContentValues updateValues = new ContentValues();
		if (push.getTitle() != null) {
			updateValues.put(COLUMN_TITLE, push.getTitle());
		}
		if (push.getImage() != null) {
			updateValues.put(COLUMN_IMAGE, push.getImage());
		}
		if (updateValues.size() > 0) {
			int updated = db.update(
					TABLE_NAME,
					updateValues,
					COLUMN_PACKAGE + " = ? AND " + COLUMN_SERVER_ID + " = ? AND " + COLUMN_TEXT + " = ?",
					new String[]{push.getPackageName(), push.getServerId(), push.getText()}
			);
			if (updated > 0) {
				return 0;
			}
		}

		logCat.logShow(DATABASE_HELPER, "Ошибка при сохранении уведомления в SQLite");
		return -1;
	}

	/**
	 * Метод для получения уведомлений конкретного приложения
	 */
	public List<NotificBD> getNotificationsByPackage(String packageName) {
		List<NotificBD> list = new ArrayList<>();
		SQLiteDatabase db = this.getReadableDatabase();

		// Запрос с условием WHERE по имени пакета. Сортировка от новых к старым.
		// Картинки не читаем здесь: они подгружаются лениво через getNotificationImage(id).
		Cursor cursor = db.query(
				TABLE_NAME,
				LIST_COLUMNS,
				COLUMN_PACKAGE + " = ?",
				new String[]{packageName},
				null, null,
				COLUMN_ID + " DESC"
		);

		if (cursor != null) {
			// КЭШИРУЕМ ИНДЕКСЫ КОЛОНОК ОДИН РАЗ ДО ЦИКЛА (Это сильно ускорит работу)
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
					Long id = cursor.getLong(idIdx);
					NotificBD notification = new NotificBD(pkg, text, title, null, id);
					notification.setTimestamp(cursor.getString(timestampIdx));
					list.add(notification);
				} while (cursor.moveToNext());
			}
			cursor.close();
		}
		return list;
	}

	/**
	 * Метод для получения вообще всех сохраненных уведомлений
	 */
	public List<NotificBD> getAllNotifications() {
		List<NotificBD> list = new ArrayList<>();
		SQLiteDatabase db = this.getReadableDatabase();

		// Картинки не читаем: для общей ленты они не отображаются,
		// а для чата подгружаются лениво через getNotificationImage(id).
		Cursor cursor = db.query(TABLE_NAME, LIST_COLUMNS, null, null, null, null, COLUMN_ID + " DESC");

		if (cursor.moveToFirst()) {
			int pkgIdx = cursor.getColumnIndexOrThrow(COLUMN_PACKAGE);
			int titleIdx = cursor.getColumnIndexOrThrow(COLUMN_TITLE);
			int textIdx = cursor.getColumnIndexOrThrow(COLUMN_TEXT);
			int idIdx = cursor.getColumnIndexOrThrow(COLUMN_ID);
			int timestampIdx = cursor.getColumnIndexOrThrow(COLUMN_TIMESTAMP);
			do {
				String pkg = cursor.getString(pkgIdx);
				String title = cursor.getString(titleIdx);
				String text = cursor.getString(textIdx);
				Long id = cursor.getLong(idIdx);
				NotificBD notification = new NotificBD(pkg, text, title, null, id);
				notification.setTimestamp(cursor.getString(timestampIdx));
				list.add(notification);
			} while (cursor.moveToNext());
		}
		cursor.close();
		return list;
	}

	public byte[] getNotificationImage(long id) {
		SQLiteDatabase db = this.getReadableDatabase();
		Cursor cursor = db.query(
				TABLE_NAME,
				new String[]{COLUMN_IMAGE},
				COLUMN_ID + " = ?",
				new String[]{String.valueOf(id)},
				null, null, null
		);
		try {
			if (cursor != null && cursor.moveToFirst()) {
				return cursor.getBlob(0);
			}
			return null;
		} finally {
			if (cursor != null) cursor.close();
		}
	}

	/**
	 * Метод для удаления
	 */
	public void deleteItem(long id) {
		SQLiteDatabase db = this.getWritableDatabase();
		db.delete(TABLE_NAME, COLUMN_ID + " = ?", new String[]{String.valueOf(id)});
		SharedPreferences prefDel = context.getSharedPreferences(DELETE_COUNT_DB, Context.MODE_PRIVATE);
		int currentCount = prefDel.getInt(KEY_DELETE_COUNT, 0);
		currentCount++; // Увеличиваем на 1
		// 2. Проверяем, набралось ли 50 удалений
		if (currentCount >= 50) {
			// Набралось! Запускаем сжатие в фоновом потоке на отдельном соединении,
			// чтобы не использовать общий SQLiteDatabase из других потоков.
			final Context appContext = context;
			new Thread(() -> {
				SQLiteDatabase vacuumDb = null;
				try {
					vacuumDb = SQLiteDatabase.openDatabase(
							appContext.getDatabasePath(DATABASE_NAME).getPath(),
							null,
							SQLiteDatabase.OPEN_READWRITE
					);
					vacuumDb.execSQL("VACUUM");
				} catch (Exception e) {
					logCat.logShow(DATABASE_HELPER, "Ошибка VACUUM = " + e);
				} finally {
					if (vacuumDb != null) {
						vacuumDb.close();
					}
				}
			}).start();
			// Сбрасываем счетчик в 0
			prefDel.edit().putInt(KEY_DELETE_COUNT, 0).apply();
		} else {
			// Еще не набралось — просто сохраняем новое число обратно в SharedPreferences
			prefDel.edit().putInt(KEY_DELETE_COUNT, currentCount).apply();
		}
	}

	// Удалить абсолютно все уведомления из таблицы
	public void clearAllNotifications() {
		SQLiteDatabase db = this.getWritableDatabase();
		db.delete(TABLE_NAME, null, null);
	}

	// Удалить уведомления только конкретного приложения
	public void clearNotificationsByPackage(String packageName) {
		SQLiteDatabase db = this.getWritableDatabase();
		db.delete(TABLE_NAME,  COLUMN_PACKAGE + " = ?", new String[]{packageName});
	}
}
