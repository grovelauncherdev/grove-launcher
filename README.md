# Grove

Grove запускает Minecraft: Java Edition и держит сборки в порядке: аккаунты, загрузчики, Java, моды с Modrinth, логи и разбор падений. Окно собрано на HTML/CSS/JS внутри JCEF, ядро написано на Java 21.

## Что умеет

### Аккаунты

- Microsoft: вход по device code, цепочка Xbox Live и XSTS, токен Minecraft, профиль, скин и плащ, обновление сессии.
- Смена скина Microsoft прямо в лаунчере: выбор PNG, предпросмотр на 3D-модели, Classic или Slim и сброс к стандартному.
- Ely.by: официальный authserver, вход по логину и паролю, refresh, validate, invalidate и authlib-injector для запуска игры.
- Офлайн: ник и UUID версии 3 по правилу `OfflinePlayer:<ник>`.
- Несколько аккаунтов, быстрое переключение, выход и повторный вход.
- Токены лежат в `accounts.vault` и шифруются AES-GCM. Ключ хранится в Windows Credential Manager, macOS Keychain или Linux Secret Service. Если системная связка недоступна, Grove пишет предупреждение и переходит на файл `.vault.key`.

### Сборки и запуск

- Vanilla, Fabric, Quilt, Forge и NeoForge.
- Официальные манифесты Mojang, общий кэш версий, библиотек и ассетов.
- Изоляция: у каждой сборки своя папка `game`, свой контент и настройки.
- Память, разрешение, полноэкранный режим, JVM-аргументы и отдельный путь к Java для каждой сборки.
- Поиск установленных Java, скачивание Temurin через Adoptium и проверка версии перед запуском.
- Остановка игры из лаунчера и поток логов в реальном времени.

### Контент

- Каталог Modrinth: моды, ресурспаки, шейдеры и датапаки.
- Моды подбираются под версию игры и загрузчик, обязательные зависимости ставятся сразу.
- Ресурспаки и шейдеры ложатся в свои папки сборки, датапаки можно ставить в конкретный мир.
- Включение, выключение и удаление контента.
- Импорт сторонних файлов из папок сборки.

### Сборки Modrinth

- Каталог готовых сборок: поиск, фильтр по загрузчику и версии Minecraft.
- Установка `.mrpack` с Modrinth: Grove ставит загрузчик, скачивает моды с проверкой SHA-1 и SHA-512 и распаковывает `overrides` и `client-overrides`.
- Импорт `.mrpack` из файла и экспорт своей сборки обратно в `.mrpack`.

### Логи и падения

Grove читает `latest.log` и отчёты о крашах, затем объясняет причину простыми словами: не хватило памяти, неподходящая Java, проблема с OpenGL, дубликаты модов, конфликт зависимостей, ошибка mixin, отсутствующий класс. Если игру остановили вручную, ложного сообщения о краше не будет.

### Обновления

Grove проверяет последний релиз на GitHub, скачивает подходящий `.exe` или `.msi` и открывает установщик. Репозиторий задаётся переменной `GROVE_UPDATE_REPO`.

### Интерфейс

- JCEF и локальный сервер: нормальный origin для ES-модулей, текстур и моста Java ↔ JS.
- 3D-просмотр скина на `skinview3d`.
- Восемь тем на выбор: Полночь, Сумрак, Угли, Сакура, Графит, Светлая, Мороз и системная.
- Свой акцентный цвет: девять готовых оттенков или любой цвет с палитры. Акцент подстраивается под светлую и тёмную тему.
- Русский интерфейс, короткие ошибки и подсказки, что делать дальше.

## Требования

- Windows 10 или 11 x64. Код собирается и на macOS/Linux, но готовый пакет проверен на Windows.
- JDK 21 для сборки. Для самой игры Grove подберёт установленную Java или скачает нужную версию.
- Интернет для входа, загрузки версий, модов и Java.

## Сборка и запуск

Windows:

```bat
gradlew.bat test
gradlew.bat installDist
build\install\grove-launcher\bin\grove-launcher.bat
```

macOS и Linux:

```bash
./gradlew test
./gradlew installDist
build/install/grove-launcher/bin/grove-launcher
```

При первом запуске из исходников Grove скачивает браузерное ядро JCEF, около 300 МБ, в `%APPDATA%\Grove\cache\jcef`. Окно с прогрессом показывает, сколько осталось.

## Windows-пакет

Соберите переносную папку с `Grove.exe`:

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-21"
powershell -ExecutionPolicy Bypass -File scripts\package-windows.ps1
```

Результат: `dist-app\Grove\Grove.exe`. Скрипт прогоняет тесты, собирает дистрибутив через `jpackage`, подставляет иконку и, если рядом есть скачанный JCEF, кладёт его внутрь пакета. Тогда первый запуск не ждёт загрузку браузера.

Скрипт ищет JCEF в `GROVE_HOME\cache\jcef` и `%APPDATA%\Grove\cache\jcef`. Можно указать папку вручную:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\package-windows.ps1 -JcefDir "D:\grove\jcef"
```

Иконка приложения лежит в `packaging\windows\grove.ico`. Пересобрать её из знака Grove:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-icon.ps1
```

Для установщика `.exe` или `.msi` средствами `jpackage` нужен WiX Toolset. Для web-установщика ниже WiX не нужен.

## Web-установщик

`GroveSetup` — маленький установщик, который скачивает архив с приложением из GitHub Releases. Он собирается встроенным в Windows компилятором C# и не требует WiX, NSIS или Visual Studio.

Соберите архив и установщик из готовой папки `dist-app\Grove`:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\build-installer.ps1 -Version 0.3.0 -SkipBuild
```

Без `-SkipBuild` скрипт сначала вызовет `package-windows.ps1`. Результат:

- `build\release\Grove-win-x64.zip` — архив приложения;
- `build\release\GroveSetup-0.3.0.exe` — веб-установщик (~0.4 МБ), скачивает архив;
- `build\release\GroveSetup-0.3.0-offline.exe` — офлайн-установщик (~204 МБ), архив уже внутри.

Опубликуйте файлы в релизе:

```powershell
powershell -ExecutionPolicy Bypass -File scripts\publish-release.ps1 -Version 0.3.0
```

Установщик ставит Grove в `%LOCALAPPDATA%\Programs\Grove` без прав администратора, создаёт ярлыки и запись в «Удаление программ». Данные в `%APPDATA%\Grove` не трогаются. Тихая установка: `GroveSetup-0.3.0.exe /S`, удаление: `Uninstall.exe /uninstall /S`.

Встроенная проверка обновлений ищет в последнем релизе первый `.exe`-ассет, поэтому `GroveSetup` одновременно служит и обновлением.

## Где лежат данные

- Windows: `%APPDATA%\Grove`
- macOS: `~/Library/Application Support/Grove`
- Linux: `$XDG_DATA_HOME/grove` или `~/.local/share/grove`

Папку можно переопределить переменной `GROVE_HOME` или свойством `-Dgrove.home=...`.

```text
Grove/
├── accounts.vault          зашифрованные аккаунты
├── cache/
│   ├── minecraft/          версии, библиотеки, ассеты
│   ├── jcef/               браузерное ядро
│   └── skins/              кэш скинов
├── instances/<id>/game/    мир, моды, конфиги сборки
├── runtime/                скачанные Java
└── logs/                   логи лаунчера
```

## Настройки окружения

| Переменная | Что делает |
| --- | --- |
| `GROVE_HOME` | Меняет папку данных. |
| `GROVE_MS_CLIENT_ID` | Свой client id Azure для входа Microsoft. По умолчанию используется публичный client id лаунчера Minecraft. |
| `GROVE_UPDATE_REPO` | Репозиторий GitHub для проверки обновлений, в формате `owner/repo`. |
| `GROVE_DEBUG_PORT` | Открывает CDP-порт JCEF для отладки интерфейса. |

Для диагностики запуска из исходников:

```bat
set GROVE_DEBUG_PORT=9222
set JAVA_OPTS=-Dgrove.logLevel=DEBUG
build\install\grove-launcher\bin\grove-launcher.bat
```

## Как устроен вход

Microsoft:

1. Лаунчер получает device code и показывает ссылку и код.
2. После подтверждения Microsoft выдаёт access token и refresh token.
3. Токен меняется на Xbox Live, затем на XSTS.
4. XSTS меняется на токен Minecraft.
5. Grove читает профиль, скин и плащ.

Ely.by:

1. Логин и пароль уходят в официальный authserver.
2. Grove получает access token, client token и профиль.
3. При запуске игры в authlib-injector передаётся `https://authserver.ely.by/api/authlib-injector`.
4. При следующем старте токен проверяется через `validate` и обновляется через `refresh`.

Офлайн:

1. Ник проверяется по правилам Minecraft.
2. UUID считается как MD5 от `OfflinePlayer:<ник>`.
3. Токены не нужны.

## Структура проекта

```text
grove-launcher/
├── build.gradle.kts
├── packaging/windows/grove.ico
├── scripts/make-icon.ps1
├── scripts/package-windows.ps1
├── src/main/java/gg/grove/launcher/
│   ├── app/        сборка сервисов и команды для интерфейса
│   ├── auth/       Microsoft, Ely.by, offline, хранилище токенов
│   ├── core/       HTTP, загрузки, пути, платформа
│   ├── crash/      разбор логов и отчётов
│   ├── game/       версии, загрузчики, Java, запуск, настройки
│   ├── mods/       Modrinth, контент сборки и локальные файлы
│   ├── ui/         JCEF, локальный сервер, мост
│   └── update/     проверка релизов GitHub
├── src/main/resources/web/   HTML, CSS, JS, шрифты, skinview3d
└── src/test/java/            тесты авторизации и хранилища
```

## Что пока не вошло

- CurseForge. Сейчас моды берутся только с Modrinth.
- Готовый установщик. Для него нужен WiX Toolset.
- Автоматическая установка обновления без участия игрока. Grove скачивает файл и открывает установщик.

## Проверка

```bat
gradlew.bat test
```

Тесты покрывают offline UUID, вход Microsoft и Ely.by на тестовом HTTP-сервере, шифрование vault, повреждение файла и сохранение аккаунтов. Запуск игры, установка модов, остановка, логи и разбор падений проверены вручную на Fabric 1.21.11 и 26.3.
