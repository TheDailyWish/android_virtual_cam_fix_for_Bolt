# VCAM - Virtual Camera Module

Xposed-модуль для подмены камеры в целевых приложениях (Bolt Courier, Telegram и др.)

## Функционал

- **Режим 1 — Жива підміна камери**: Камера замінюється відео. Фото береться з кадру відео
- **Режим 2 — Тільки підміна фото**: Оригінальна камера. При натисканні фото підставляється обране зображення
- **Гаряча заміна**: Зміна режиму та файлів без перезапуску цільового додатку
- **TCP IPC**: Передача файлів через TCP сокет (localhost:18294) для обходу scoped storage та SELinux
- **Автоконвертер фото**: Автоматичне масштабування фото під розширення камери цільового додатку
- **Визначення розширення камери**: Показує яке розширення вимагає камера цільового додатку

## Підтримка Camera API

- **Camera2 API** (CameraX/Jetpack) — Bolt Courier та інші сучасні додатки
- **Camera1 API** (android.hardware.Camera) — Telegram та інші

## На основі

Цей проект створено на основі наступних відкритих проектів:

- [Android-CamSwap-OpenSource](https://github.com/zensu357/Android-CamSwap-OpenSource) — автор [@zensu357](https://github.com/zensu357)
- [android_virtual_cam](https://github.com/w2016561536/android_virtual_cam) — автор [@w2016561536](https://github.com/w2016561536)

Додаткові джерела:
- [CameraHook](https://github.com/wangwei1237/CameraHook)
- [Android-VideoToImages](https://github.com/zhantong/Android-VideoToImages)

## Вимоги

- Android 11+ з Xposed Framework (LSPosed / Vector)
- Не потребує root для роботи модуля (тільки для встановлення фреймворку)

## Збірка

- Java 11
- Android SDK (compileSdk 31)
- `./gradlew assembleDebug`
