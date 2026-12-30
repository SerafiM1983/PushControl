package com.serafimApp.pushcontrol.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PermissionHelperTest {

	@Test
	public void detectsOwnListenerInSingleEntry() {
		String listeners = "com.serafimApp.pushcontrol/com.serafimApp.pushcontrol.NotificationControl.NotificationCatcherService";
		assertTrue(PermissionHelper.isListenerEnabled(listeners, "com.serafimApp.pushcontrol"));
	}

	@Test
	public void detectsOwnListenerAmongMultipleEntries() {
		String listeners = "com.android.systemui/.Service:"
				+ "com.serafimApp.pushcontrol/com.serafimApp.pushcontrol.NotificationControl.NotificationCatcherService:"
				+ "com.example.other/.Listener";
		assertTrue(PermissionHelper.isListenerEnabled(listeners, "com.serafimApp.pushcontrol"));
	}

	@Test
	public void doesNotMatchPackagePrefixOfAnotherPackage() {
		String listeners = "com.serafimApp.pushcontrol.pro/com.serafimApp.pushcontrol.pro.Listener";
		assertFalse(PermissionHelper.isListenerEnabled(listeners, "com.serafimApp.pushcontrol"));
	}

	@Test
	public void rejectsNullEmptyAndMissingEntries() {
		assertFalse(PermissionHelper.isListenerEnabled(null, "com.serafimApp.pushcontrol"));
		assertFalse(PermissionHelper.isListenerEnabled("", "com.serafimApp.pushcontrol"));
		assertFalse(PermissionHelper.isListenerEnabled("com.example.other/.Listener", "com.serafimApp.pushcontrol"));
		assertFalse(PermissionHelper.isListenerEnabled("com.serafimApp.pushcontrol/", null));
	}
}
