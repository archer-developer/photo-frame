# Photo Frame

Фоторамка из старого планшета (Lenovo TAB 2 A8-50LC, Android 5.1) на основе NAS Synology.
Показывает бесконечное слайдшоу из локального кеша, сама подтягивает новые фото с NAS,
пишет логи на NAS и обновляется удалённо.

Состоит из трёх модулей:

| Модуль | Назначение |
|---|---|
| `app` (`dev.photoframe`) | Слайдшоу + синхронизация фото + отчёты. Является домашним экраном (Home) |
| `updater` (`dev.photoframe.updater`) | Ищет новую версию `app` на NAS, ставит её, следит что `app` жив |
| `common` | TLS (Conscrypt), клиент File Station, журнал событий, обработчик падений |

Секреты в репозиторий не попадают: `.env` и ключ подписи лежат вне git.

## Как это работает

```
NAS (Synology)                                   планшет
/photo-frame/            фото (только чтение)  →  app: кеш files/photos, слайдшоу
/photo-frame/_app/       version.json + APK    →  updater: проверка раз в 15 мин
/home/frame-logs/frame/    ← логи и status.json ←  app
/home/frame-logs/updater/  ← логи и status.json ←  updater
```

- **Фото.** `app` зеркалирует папку `NAS_FOLDER` (подпапки поддерживаются, папки на `_` пропускаются).
  Новые файлы докачиваются, удалённые на NAS стираются. Раз в `SYNC_MINUTES` (60) и при каждом запуске.
  Ошибка синхронизации ничего не удаляет; повторы через 1, 2, 4, 8, 16 минут. Без сети рамка показывает кеш.
- **Логи.** События пишутся локально (JSON-lines, файл на день по UTC, хранятся 14 дней) и раз в
  `REPORT_MINUTES` (15) заливаются на NAS вместе с `status.json` (версия, батарея, сеть, число фото,
  результат последней синхронизации). Без сети копятся и уходят позже. Падения пишутся со стеком.
- **Обновления.** `updater` читает `version.json`, скачивает APK, сверяет SHA-256 и пакет/версию внутри APK,
  затем просит системный установщик. Кнопки «Установить»/«Готово» нажимает служба доступности,
  но только в окне установщика и только 3 минуты после запроса самого updater.
  Android не примет APK, подписанный другим ключом, поэтому подмена файла на NAS не опасна.
- **Устойчивость.** `app` — Home-приложение (кнопка «Домой» возвращает рамку, старт сразу после загрузки);
  после падения перезапускается сам; после обновления стартует по `MY_PACKAGE_REPLACED`;
  `updater` каждые 5 минут проверяет, что процесс `app` существует, и запускает его при необходимости.
- **TLS.** На Android 5.1 нет TLS 1.3 и корней ISRG (Let's Encrypt). Подключаем Conscrypt и кладём
  корни ISRG X1/X2 в приложение. Проверка сертификата и имени хоста остаётся включённой.

## Подготовка NAS

1. Пользователь (в примере `photo-frame`) с правом **только чтения** на общую папку с фото и доступом к File Station.
2. Подпапка `_app` в этой общей папке, куда вы кладёте релизы (запись у вашего аккаунта, не у планшета).
3. У пользователя должна быть запись в своей домашней папке (`/home/frame-logs/...` создаётся автоматически).
4. 2FA для этого пользователя отключена. Порт HTTPS доступен из интернета.

## Конфигурация (`.env` в корне, не коммитится)

```
NAS_URL=https://nas.example.com:5001
NAS_USER=photo-frame
NAS_PASSWORD=...
NAS_FOLDER=/photo-frame          # общая папка с фото
SLIDE_SECONDS=30                 # смена слайда
SYNC_MINUTES=60                  # синхронизация фото
LOG_FOLDER=/home/frame-logs      # куда писать логи (относительно NAS)
REPORT_MINUTES=15                # заливка логов и status.json
APP_FOLDER=/photo-frame/_app     # релизы
UPDATE_MINUTES=15                # проверка обновлений
```

Значения вшиваются в оба APK при сборке. **Пароль нельзя менять без физического доступа к планшету**:
после этого ни `app`, ни `updater` не смогут войти, а обновить их удалённо будет нечем.

## Ключ подписи

Лежит вне репозитория: `~/.photoframe-keys/photoframe-release.jks` и `keystore.properties`.
Создан один раз (`keytool -genkeypair ... -keyalg RSA -keysize 4096`). **Сделайте резервную копию.**
Потеря ключа означает, что приложения на планшете больше нельзя обновить, только удалить и поставить заново.

## Сборка и выпуск релиза

Нужны: JDK 11, Android SDK (platform 33, build-tools 33.0.1), Gradle 7.6.x, `rsvg-convert` для иконок.

```sh
GRADLE=/path/to/gradle-7.6.4/bin/gradle ./scripts/make-release.sh
```

Скрипт собирает и подписывает оба APK и создаёт папку `release/`:
`frame-<versionCode>.apk`, `version.json`, `updater.apk`.

Чтобы выпустить новую версию `app`:

1. Поднимите `versionCode` (и `versionName`) в `app/build.gradle`. Он должен строго расти.
2. `./scripts/make-release.sh`.
3. Скопируйте на NAS в `APP_FOLDER` файлы `frame-N.apk` и затем `version.json` (в таком порядке).
4. Через ~15 минут updater подхватит версию. Ускорить: открыть Frame Updater и нажать «Обновить».

Битую версию лечат выпуском новой с большим `versionCode` (автоотката нет).
Сам `updater` удалённо не обновляется: ставится по USB (`adb install -r release/updater.apk`).

Иконки: `scripts/make-icons.sh` рисует `icons-src/*.svg` во все размеры.

## Первичная настройка планшета (по USB)

```sh
adb install release/updater.apk
adb install release/frame-N.apk
adb shell am start -n dev.photoframe.updater/.StatusActivity

# служба доступности для автоподтверждения установки
adb shell settings put secure enabled_accessibility_services dev.photoframe.updater/dev.photoframe.updater.AutoInstallService
adb shell settings put secure accessibility_enabled 1
adb shell settings put secure install_non_market_apps 1

# без этого Play Protect перехватывает установки окнами подтверждения
adb shell settings put global package_verifier_enable 0
adb shell settings put global verifier_verify_adb_installs 0
adb shell pm hide com.android.vending

# экран не гаснет при зарядке, Wi-Fi не засыпает
adb shell settings put global stay_on_while_plugged_in 3
adb shell settings put global wifi_sleep_policy 2
```

Затем нажать «Домой» и выбрать **Photo Frame → Всегда**. Графический ключ/блокировку экрана отключить.
Вернуть скрытое приложение: `adb shell pm unhide <пакет>`; список скрытых пакетов в `hidden-packages.txt`.

На Android 5.1 `adb shell` не может выключать приложения (`pm disable-user`), но может скрывать (`pm hide`)
и удалять для пользователя (`pm uninstall -k --user 0`, **необратимо без сброса**).

## Диагностика

- **Экран Frame Updater** (иконка с обновлением): установленная версия, версия на сервере,
  состояние службы доступности, результат последней проверки, журнал (время UTC).
- **На NAS:** `/home/frame-logs/<app>/<app>-YYYY-MM-DD.log` и `status.json`
  (если `status.json` давно не обновлялся, рамка выключена или без сети).
- **События:** `sync_ok`/`sync_fail`, `crash`, `watchdog_start_frame`, `update_check`,
  `install_requested`, `update_ok`/`update_failed`, `decode_fail`, `report_fail`.
- **По USB:** `adb logcat -s FrameLog:V`.

Типичные причины, если обновление не ставится: выключена служба доступности (видно на экране updater
и в `status.json` updater), включился Play Protect / вернулся Play Store, `versionCode` не больше установленного,
SHA-256 в `version.json` не совпадает с файлом (сначала APK, потом `version.json`).

## Ограничения

- Android 5.1: updater может работать только через системное окно установки, поэтому служба доступности обязательна.
- Автоматического отката и оповещения о «молчащей» рамке нет.
- Форматы фото: JPG, PNG, WebP, BMP, GIF (HEIC не поддерживается).
- Планшет должен стоять на зарядке.
