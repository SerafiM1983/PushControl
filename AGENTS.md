# AGENTS.md — Project Map: PushControl

> Android app (Java) that captures notifications via `NotificationListenerService`, stores them
> locally in SQLite, and shows them in an in-app feed grouped by app. Contains Yandex ads.

## Tech stack
- Language: **Java 11** (no Kotlin).
- Build: **Gradle Kotlin DSL** (`build.gradle.kts`), AGP via version catalog (`libs.*`).
- `compileSdk = 36`, `minSdk = 26`, `targetSdk = 36`, `versionCode = 8`, `versionName = 1.1`.
- Jetpack: `Navigation Component`, `ViewBinding`, `Lifecycle` (ViewModel/LiveData).
- Ads: `com.yandex.android:mobileads:7.12.0` (banner + interstitial).
- Data: `SQLite` (`SQLiteOpenHelper`) + `SharedPreferences`.

## Package map (`app/src/main/java/com/serafimApp/pushcontrol/`)
| Path | Role |
|------|------|
| `MainActivity.java` | Single host Activity. Drawer + Navigation Component, permission checks, dynamic drawer menu of selected apps. |
| `LogCat.java` | No-op debug logger (flag-gated, currently off). |
| `Constans/PreferencesConstants.java` | All `SharedPreferences` keys, ad unit IDs, broadcast keys. |
| `NotificationControl/NotificationCatcherService.java` | `NotificationListenerService`. Filters by per-app flag, parses text/images, writes DB, broadcasts `NOTIFICATION_RECEIVED`, optionally cancels original, shows summary notification. |
| `DataBaze/DatabaseHelper.java` | `SQLiteOpenHelper`. Table `captured_notifications`, CRUD, VACUUM counter. |
| `DataBaze/NotificBD.java` | POJO model for a captured notification. |
| `ui/home/HomeFragment.java` | Feed list (general or per-app). Swipe-to-delete, search, menu, ad banner, live receiver. |
| `ui/home/HomeViewModel.java` | Unused/near-empty ViewModel (dead). |
| `ui/home/NotificationsAdapter.java` | RecyclerView adapter for notifications (icon header vs image attachment). |
| `ui/settings/FragmentSetting.java` | App selection list (toggles per-app capture). |
| `ui/settings/AppsAdapter.java` | Adapter with per-app switch + search filter. |
| `ui/settings/AppModel.java` | App list item model. |
| `ui/settings/ListPush.java` | Enumerates installed (non-system) apps. |
| `ui/curtain/BoutTheAppsFragment.java` | "About" screen + interstitial ad. |
| `ui/curtain/SetingUserFragment.java` | User prefs: save images, hide original notifications. |
| `Dialog/DialogPermission.java` | Permission explanation dialog. |
| `Dialog/DialogAppsLoads.java` | Loading dialog while scanning apps. |

## Resources
- `res/navigation/mobile_navigation.xml` — nav graph (home, bout_app, setting_user, settings).
- `res/menu/main.xml` — toolbar overflow (settings, clear chat, clear all).
- `res/menu/activity_main_drawer.xml` — only `dynamic_apps_croup` group (filled at runtime).
- `res/layout/*` — `activity_main`, `fragment_home`, `fragment_settings`, etc.
- `res/values*/strings.xml` — EN + `values-ru` localization.

## Conventions / gotchas for agents
- Per-app capture enabled flag is stored as `prefs.getBoolean(packageName, false)` under `PREF_IS_NOTIFIGATION_ENBLE` ("PUSH_CONTROL"). Key = raw package name.
- Broadcast action between service and UI: `"NOTIFICATION_RECEIVED"`.
- `USER_JPEG` (save images), `USER_SBN_SHOV` (hide original notifications) are user toggles.
- `isGeneralFeed` in `HomeFragment` is **inverted** (true = inside a specific app chat). Be careful.
- Code is in Russian (comments + some identifiers). Keep new code consistent or English.
