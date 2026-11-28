# Gravity Desk

![Android 17](https://img.shields.io/badge/Android-17-4b5563?style=flat-square)
![ColorOS 17](https://img.shields.io/badge/ColorOS-17-4b5563?style=flat-square)
![Требуется root](https://img.shields.io/badge/Root-%D0%BD%D1%83%D0%B6%D0%B5%D0%BD-645334?style=flat-square)
![Модуль LSPosed](https://img.shields.io/badge/LSPosed-%D0%BC%D0%BE%D0%B4%D1%83%D0%BB%D1%8C-3d5ca5?style=flat-square)

Наклоняйте телефон, и значки на рабочем столе ColorOS покатятся к краю экрана, отскакивая друг от друга. Gravity Desk переносит на Android идею джейлбрейк-твика для iPhone. [Graviboard Конрада Крамера](https://conradkramer.com/)

**Gravity Desk и этот репозиторий сделаны чисто for fun.** Вся задумка — потрясти телефон и посмотреть, как полетят значки.

<table>
  <tr>
    <th>Меню Gravity Desk</th>
    <th>До запуска</th>
    <th>Физика включена</th>
  </tr>
  <tr>
    <td valign="top"><a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" alt="Меню Gravity Desk с кнопкой пробного запуска и настройками встряхивания и гравитации" width="252"></a></td>
    <td valign="top"><a href="docs/screenshots/desktop-before.png"><img src="docs/screenshots/desktop-before.png" alt="Рабочий стол ColorOS со значками на исходной сетке" width="238"></a></td>
    <td valign="top"><a href="docs/screenshots/desktop-physics.png"><img src="docs/screenshots/desktop-physics.png" alt="Тот же рабочий стол ColorOS со сдвинутыми и повёрнутыми значками" width="238"></a></td>
  </tr>
</table>

Два кадра рабочего стола восстановлены по снимкам одной страницы. Вместо значков на них однотонные кубики без подписей.

[Скачать Gravity Desk 1.0.0](https://github.com/S3lfuve/GravityDesk/releases/download/v1.0.0/GravityDesk.apk) · [Как установить](#установка)

## Что умеет

- Значки, папки, ярлыки и виджеты на открытой странице реагируют на наклон телефона, вращаются и сталкиваются. Для виджетов и дока есть отдельные переключатели.
- В Gravity Desk можно настроить гравитацию, отскок, трение и скорость возврата. Круговая стрелка рядом с числом возвращает значение по умолчанию.
- Эффект можно попробовать кнопкой **«Тестировать физику»**. Для запуска с рабочего стола предусмотрено встряхивание, его чувствительность и длительность настраиваются.
- Повторное встряхивание или короткое касание возвращает значки на места. Порядок значков сохраняется, а системный скриншот показывает их положение в момент снимка.

## Совместимость

Проверено на **OnePlus 15T (PLZ110)** с **Android 17 / ColorOS 17** и **LSPosed 2.2.1 (7912)**. Модуль рассчитан на конкретную сборку **Oplus Launcher 17.3.12 (170030012)** и сверяет контрольную сумму APK лаунчера. Совпадение номера версии после обновления прошивки само по себе не гарантирует совместимость.

Требуются **root-доступ на телефоне** и рабочий **LSPosed**. Доступ Gravity Desk к лаунчеру настраивается через область действия в LSPosed.

## Установка

1. Возьмите файл **GravityDesk.apk** из раздела **Releases** и установите его.
2. Откройте **LSPosed → Модули**, включите **Gravity Desk** и отметьте **Oplus Launcher** (`com.android.launcher`).
3. Перезапустите лаунчер или перезагрузите телефон.
4. Откройте **Gravity Desk**, включите физику и нажмите **«Тестировать физику»**.

Чтобы отключить эффект, выключите физику в приложении. Чтобы отключить сам модуль, снимите флажок Gravity Desk в LSPosed и перезапустите лаунчер.

## Сборка из исходников

В Termux укажите переменную `ANDROID_JAR` с путём к `android.jar` из Android SDK 35. Запустите `sh build-termux.sh` из корня проекта. Скрипт соберёт `GravityDesk.apk`.

Проверки физики, встряхивания и возврата значков запускаются командой `sh tests/check-core.sh`.
