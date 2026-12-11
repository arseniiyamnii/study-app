# Учёба — Android-обёртка

APK на [Capacitor 7](https://capacitorjs.com/), который открывает список учебных приложений
<https://arseniiyamnii.github.io/study-app/> (папка `docs/`). Список при запуске сразу открывает
последнее приложение, например <https://arseniiyamnii.github.io/greek-trainer/>.
Вся логика живёт на сайте: обновления выходят через GitHub Pages, APK пересобирается
только при изменениях нативной части.

Скачать: раздел [Releases](../../releases).

## Что делает нативная часть

- **Озвучка.** В Android WebView нет Web Speech API. `android/app/src/main/assets/tts-shim.js`
  внедряется до загрузки страницы и подменяет `speechSynthesis` / `SpeechSynthesisUtterance`
  поверх плагина `Speech` (свой, с той же схемой вызовов, что `@capacitor-community/text-to-speech`,
  который остаётся запасным). Сайт ничего не меняет.
- **Речь.** Плагин `Speech` (`Capacitor.Plugins.Speech`): `speak`/`stop`/`getSupportedVoices`;
  громкостью и аудиофокусом приложение не управляет;
  `recognize({lang})` → `{matches}` — распознавание речи (SpeechRecognizer, разрешение RECORD_AUDIO),
  события `listen` (`ready`/`speech`/`end`), `stopRecognize`, `recognizeAvailable`.
- **Напоминания.** `@capacitor/local-notifications`; расписание и тексты задаёт сайт.
- **Виджет.** `StudyWidget` + плагин `Widget` (`update({data})`): сайт присылает норму дня и блоки Anki,
  виджет рисует значок с числом «сколько осталось» и цветом от зелёного к красному (дедлайн 23:50),
  счётчики AnkiDroid читает сам раз в полчаса. 1×1 — значок, шире — разбивка по блокам.
- **HTTP без CORS.** Плагин `NativeHttp` (`Capacitor.Plugins.NativeHttp.request`) —
  для синхронизации с AnkiWeb, который не отдаёт CORS-заголовки.
- **AnkiDroid и файлы.** Плагин `Content` (`Capacitor.Plugins.Content`): `query`/`update`/`insert`
  к ContentProvider (API AnkiDroid `content://com.ichi2.anki.flashcards/...`, разрешение
  `com.ichi2.anki.permission.READ_WRITE_DATABASE` через `requestAnkiPermission`), `appInfo`,
  `launch` (открыть приложение или отправить intent, например `com.ichi2.anki.DO_SYNC`),
  `saveFile` (диалог «Сохранить как») и `shareFile` (меню «Отправить»). Данные файлов — base64.
- **Кнопка «Назад».** Спрашивает страницу (`window.onNativeBack`, иначе `history.back()`
  если открыт не главный экран), иначе закрывает приложение.
- **Потянуть вниз, чтобы обновить.** Перед перезагрузкой вызывает
  `window.__beforeNativeReload()`, чтобы страница успела сохранить данные.

## Сборка

```sh
npm install
npx cap sync android
cd android
JAVA_HOME=~/opt/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Адрес сайта — `server.url` в `capacitor.config.json`.

## Отладка на телефоне

```sh
adb forward tcp:9333 localabstract:webview_devtools_remote_$(adb shell pidof io.github.arseniiyamnii.study)
node --experimental-websocket tools/cdp.mjs "return location.href"
node --experimental-websocket tools/tap.mjs "#selector"
```
