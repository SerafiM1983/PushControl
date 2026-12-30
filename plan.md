# plan.md — План улучшения PushControl (инкрементальный подход)

> Составлен на основе полного разбора исходников 2026-08-22. Выбран **инкрементальный** путь:
> точечный слой Repository + вынос Ads/Permissions + чистка мёртвого кода. Java и SQLiteHelper
> сохраняются, поведение не меняется, риск минимален. См. также `AGENTS.md` (карта проекта).

---

## Фаза 0 — Репозиторий и VCS
**Файлы:** `.gitignore`, консоль.
1. В `.gitignore` добавить:
   ```
   **/build/
   app/release/
   *.log
   ```
2. `git rm --cached -r app/release` — убрать APK (12 МБ) и `*.dm`/`output-metadata.json` из индекса (файлы на диске остаются).
3. Убрать дубликат `local.properties` (в корневом `.gitignore` указан дважды: `/local.properties` и `local.properties`).

---

## Фаза 1 — Стабилизация (критичные баги)
**1. NPE в сервисе** — `NotificationControl/NotificationCatcherService.java:160-168`
Заменить блок перед `push.getTitle()`:
```java
DatabaseHelper dbHelper = new DatabaseHelper(context);
try {
    if (push == null || push.getTitle().isEmpty()) {
        dbHelper.close();
        return;
    }
    if (!dbHelper.insertNotification(push)) return;
    ...
```

**2. Удаление по `id=0`** — `DataBaze/DatabaseHelper.java` + `ui/home/HomeFragment.java`
- Сделать `insertNotification` возвращающим `long` (использовать уже имеющийся `newRowId`):
  `return newRowId;` при успехе, `return -1;` при ошибке.
- В сервисе (`NotificationCatcherService.java:171`) получать `long id = dbHelper.insertNotification(push);`
  и сохранять в объект: `push.setId(id);` до broadcast.
- В `HomeFragment.NotificationReceiver` (`HomeFragment.java:317`) либо создавать объект с реальным id,
  либо (проще и надёжнее) по приходу broadcast перечитывать список из БД. Иначе swipe-to-delete
  вызывает `deleteItem(0)` и не удаляет запись из БД (осиротевшие строки).

**3. `nav_settings` недостижим** — `ui/home/HomeFragment.java:255-259`
В `onMenuItemSelected` для `R.id.nav_settings` заменить пустой блок на навигацию:
```java
} else if (id == R.id.nav_settings) {
    Navigation.findNavController(requireView()).navigate(R.id.nav_settings);
    return true;
}
```

**4. Версия в About** — `res/values/strings.xml:24`
Убрать хардкод «1.2»; в `ui/curtain/BoutTheAppsFragment` подставлять `BuildConfig.VERSION_NAME`
(через `String.format` или замену плейсхолдера). Сейчас `versionName = "1.1"`.

---

## Фаза 2 — Архитектурный фундамент (точечно)
**A. Слой `NotificationRepository`** (новый файл `DataBaze/NotificationRepository.java`)
- Инкапсулирует `DatabaseHelper`: методы `insert(NotificBD)`, `getByPackage(String)`, `getAll()`,
  `delete(long)`, `clearAll()`, `clearByPackage(String)`.
- Каждый метод открывает и **закрывает** DB в `try/finally` (закрывает утечки
  `DatabaseHelper.java:127,169`).
- Сервис и фрагменты вызывают репозиторий вместо прямого `DatabaseHelper`.

**B. `AdManager`** (новый `ui/AdManager.java` или `utils/AdManager.java`)
- Скрыть инициализацию/загрузку баннера и interstitial; убрать мёртвое поле
  `AD_UNIT_ID = "demo-interstitial-yandex"` из `BoutTheAppsFragment.java:32`.
- Фрагменты вызывают `adManager.loadBanner(binding.banner)` / `adManager.showInterstitial(...)`.

**C. `PermissionHelper`** (новый `utils/PermissionHelper.java`)
- Вынести запутанную логику `MainActivity.java:274-328` (проверка listener + POST_NOTIFICATIONS,
  диалоги). `MainActivity` только вызывает `permissionHelper.ensurePermissions()`.

**D. Чистка мёртвого кода**
- Удалить `MainActivity.NotificationReceiver` (дублирует приёмник `HomeFragment`, ничего не делает).
- Удалить `ui/home/HomeViewModel.java` (не используется) и зависимости `lifecycle.viewmodel/livedata`,
  если больше нигде не нужны.
- Удалить `FragmentSetting.launchAppPicker()` (`FragmentSetting.java:114-116`).
- Исправить `NotificBD.toString()` (`NotificBD.java:89`) — выводить `image.length`,
  а не `Arrays.toString(image)` (сейчас сыплет BLOB в логи).

---

## Фаза 3 — Лёгкая оптимизация данных (без Room)
- Оставляем `SQLiteOpenHelper`, но чиним миграцию: либо поднять `DATABASE_VERSION` до 2
  (текущая схема уже содержит `COLUMN_IMAGE`), либо удалить мёртвый блок `onUpgrade`
  (`DatabaseHelper.java:62-77`).
- Чтение ленты (`HomeFragment.java:96,107`) вынести из `onCreateView` в фоновый поток
  (аналогично `FragmentSetting`, через `new Thread` + `Handler`), обновляя адаптер на главном.
- Опционально: в `NotificationRepository` добавить `LiveData<List<NotificBD>>` и подписать
  `HomeFragment` вместо ручного broadcast + `notifyItemInserted`. Broadcast оставить как триггер
  перезагрузки.

---

## Фаза 4 — Перечисление приложений
- `AndroidManifest.xml:12-24` `<queries>` ограничивает видимость (только Telegram/WhatsApp/VK/Gmail/Play).
  Заменить на перебор через `PackageManager` + launcher-`Intent`
  (`Intent.ACTION_MAIN` / `CATEGORY_LAUNCHER`), чтобы в список выбора попадали ВСЕ пользовательские
  приложения. Это чинит реальный функциональный пробел (многие приложения сейчас не видны).

---

## Порядок выполнения (рекомендуется)
1. Фаза 0 → коммит (чисто VCS).
2. Фаза 1 (4 фикса) → коммит «stabilization».
3. Фаза 2.A → 2.B → 2.C → 2.D (каждый шаг маленький, проверяем сборку).
4. Фаза 3 (миграция + off-main reads).
5. Фаза 4 (app enumeration).

Каждый шаг компилируем и минимально инвазивен — откатывать легко.

---

## Чеклист файлов для правок
- `.gitignore` — добавить `**/build/`, `app/release/`, `*.log`.
- `NotificationControl/NotificationCatcherService.java` — null-guard + возврат реального id.
- `DataBaze/DatabaseHelper.java` — `insertNotification` возвращает `long`; чистка `onUpgrade`.
- `DataBaze/NotificBD.java` — `toString()` без дампа BLOB.
- `ui/home/HomeFragment.java` — фикс `nav_settings`; перечитывание/реальный id; off-main read.
- `ui/home/HomeViewModel.java` — удалить (мёртвый код).
- `ui/settings/FragmentSetting.java` — удалить `launchAppPicker`.
- `ui/curtain/BoutTheAppsFragment.java` — убрать `AD_UNIT_ID`; версия из `BuildConfig`.
- `MainActivity.java` — удалить внутренний `NotificationReceiver`; вынести пермишены в `PermissionHelper`.
- `AndroidManifest.xml` — переработать `<queries>`.
- Новые: `DataBaze/NotificationRepository.java`, `utils/AdManager.java`, `utils/PermissionHelper.java`.
