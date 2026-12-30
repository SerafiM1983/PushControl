package com.serafimApp.pushcontrol;

import android.app.Application;

import com.serafimApp.pushcontrol.utils.ErrorReporter;

public class PushControlApp extends Application {
	@Override
	public void onCreate() {
		super.onCreate();
		ErrorReporter.install(this);
	}
}
