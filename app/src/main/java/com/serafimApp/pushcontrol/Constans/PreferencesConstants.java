package com.serafimApp.pushcontrol.Constans;

public abstract class PreferencesConstants {
	public static final String PREF_IS_NOTIFIGATION_ENBLE = "PUSH_CONTROL";
	public static final String PACKAGE_NAME = "PACKAGE_NAME";
	public static final String SELECTED_PACKAGE = "SELECTED_PACKAGE";
	public static final String SELECTED_APP_NAME = "SELECTED_APP_NAME";
	public static final String DELETE_COUNT_DB = "DbPrefs";
	public static final String KEY_LAST_VACUUM = "last_vacuum_time";
	// Константы BroadcastReceiver

	// Константы LogCat
	public static final String EXEPTION = "exeption";
	public static final String DATABASE_HELPER = "database_helper";
	public static final String HOME_FRAGMENT = "home_fragment";

	// Константы Яндекс рекламы
	public static final String ID_1 = "R-M-19407785-1";
	public static final String ID_2 = "R-M-19407785-2";

	// Константы Яндекс рекламы test
	//public static final String ID_1 = "demo-interstitial-yandex";
	//public static final String ID_2 = "demo-interstitial-yandex";

	// Константы меню настроек
	public static final String USER_JPEG = "user_jpeg";
	public static final String PREF_SEND_ERROR_REPORTS = "send_error_reports";
	public static final String PREF_HIDE_IN_SHADE_SUFFIX = "_hide_in_shade";
	public static final int NOTIFICATION_SUMMARY_ID = 999;

	public static String hideInShadeKey(String packageName) {
		return packageName + PREF_HIDE_IN_SHADE_SUFFIX;
	}



}
