# Pocket Commander 0.1.14

Стабильная сборка с 0.1.14 использует пакет com.pocketcommander.mobile.preview и подпись выпуска Preview. Установите APK вручную один раз поверх Preview или рядом с 0.1.13. Подключения из 0.1.13 не переносятся. Следующие совместимые стабильные версии скачиваются при запуске, установку подтверждает пользователь. В SMB и SFTP выберите «Поиск в папке», введите часть имени или расширение. Поиск охватывает только загруженные элементы текущей папки. При обновлении списка фильтр сохраняется, при смене папки сбрасывается. Для возврата ко всем файлам нажмите «Сбросить» в окне поиска.

Android-клиент для личных компьютеров, без внешнего облачного сервера. Состав: Android APK, кроссплатформенный Pocket Agent (Python), исходники, тесты.

## Что реализовано
- Добавление вручную по одноразово переданному локальному коду сопряжения; каждый ПК имеет собственный HTTPS-сертификат и случайный токен. Android сверяет отпечаток сертификата, IP/SAN и срок действия. Список хостов зашифрован Android Keystore.
- Состояние онлайн, CPU, память, диск, аптайм, батарея при наличии. Нет демонстрационной телеметрии.
- SMB2/3: прямое подключение к существующей сетевой папке, пароль только в памяти текущего сеанса, обязательная подпись SMB, запрос шифрования если сервер поддерживает, просмотр файлов и скачивание с системным выбором места сохранения. Нет автоматических просмотров, записи или удаления удалённых файлов.
- Блокировка экрана (Windows/Linux с локальным разрешением), выключение и перезагрузка (Windows/Linux/macOS) — строго известные команды, без произвольной оболочки, sudo и принудительного завершения. Двойное подтверждение на телефоне для питания, защита от повторных запросов. По умолчанию действия отключены. Никаких изменений существующих шар, firewall, роутера и настроек доступа.
- Проброс портов в интернет не нужен; доступ к точному частному IP или Tailscale IPv4. Только личные ПК, не производственные серверы.

## Запуск агента
На каждом ПК установить Python 3.10+ и зависимости в отдельном окружении:
```
python -m venv .venv
# Windows: .venv\Scripts\python.exe -m pip install -r agent/requirements.txt
# macOS/Linux: .venv/bin/python -m pip install -r agent/requirements.txt
```
Команды ниже запускать соответствующим Python в виртуальном окружении. Начать с теста loopback:
```
python agent/pocket_agent.py init --name "Мой ПК"
python agent/pocket_agent.py serve
```
При осознанном подключении к личной сети выбрать фактический LAN/Tailscale IPv4 ПК, указать отдельный каталог данных и порт:
```
python agent/pocket_agent.py --data PATH init --name "Мой ПК" --address ACTUAL_PRIVATE_IP
python agent/pocket_agent.py --data PATH serve
python agent/pocket_agent.py --data PATH pair
```
Код pair содержит секрет: передавать лично в приложение Pocket Commander, не публиковать и не отправлять в чаты. Сертификат действителен год; при смене выполнять повторное сопряжение с новым сертификатом. Не разрешать доступ с публичных сетей. На Windows разрешение firewall и SMB-шары согласовывать отдельно. Для доступа извне дома использовать свой защищённый VPN, не открывать 8765 или 445 наружу.

Для действий владелец может отдельно запустить агент с `--allow-lock` и/или `--allow-power`; система может потребовать локальное разрешение или отказать. Не выдавать права администратора агенту. Реальное выключение/перезагрузка не выполнялись в QA: проверки маршрутов сделаны с имитацией безопасного вызова. При потере ответа нельзя считать действие выполненным или автоматически повторять.

## Обнаружение ПК (0.1.3)
Кнопка «Найти ПК в сети» автоматически запускает ограниченное по времени обнаружение в активной частной Wi-Fi/Ethernet-сети: DNS-SD для Pocket Agent и SMB, Windows WS-Discovery по UDP multicast (TTL 1), затем точечный NetBIOS name query только для адресов, объявивших себя компьютерами. Подсеть не перебирается; нет попыток аутентификации, роутер не опрашивается. Имена подписаны источником и не выдумываются: при отсутствии ответа остаётся IP и отметка «Имя не обнаружено». Обнаруженные Pocket Agent требуют отдельный код сопряжения; SMB запрашивает имеющиеся имя шары и учётные данные. Некоторые устройства с отключённым сетевым обнаружением не ответят.

Для объявления агента по DNS-SD запусти его с опцией `--discover` только на конкретном LAN IPv4. Объявляются адрес, порт, hostname, имя и версия, но никогда не token, pin или пароль. По умолчанию DNS-SD выключен.

## SMB
В разделе SMB вводятся реальный IPv4, точное имя общей папки, домен (если нужен), собственный логин и пароль. После соединения форма скрывается, открывается отдельный проводник с адресом и строкой пути, компактным списком, размерами и сортировкой. Папки сверху. Встроенный предпросмотр текстовых файлов и изображений ограничен размером; скачивание на Android 10+ в Загрузки / PocketCommander через MediaStore, без внешнего приложения. Функции записи/удаления на сервере не реализованы. Не используется SMB1. Не включайте гостевой доступ, не снижайте настройки подписи/шифрования. Реальные шары Windows/macOS/Fedora требуют отдельной проверки. При скачивании выбирается локальный файл; если операция прервалась, неполный файл может остаться.

## Автоматические обновления (0.1.2)
С версии 0.1.4 приложение обязательно проверяет последний стабильный релиз GitHub при холодном запуске, повторном входе (с интервалом от минуты) и каждые 5 минут на открытом экране. Прямая кнопка «Проверить обновление» инициирует принудительную проверку без ожидания. Новая версия скачивается автоматически, затем показывается подтверждение установки. Статус и ошибки проверки видны на главном экране. Повторные запросы ограничены, Android требует штатного подтверждения установки. Проверяются точный формат тега vMAJOR.MINOR.PATCH, название APK, размер, SHA-256 из GitHub, более новый versionCode, имя пакета и неизменный сертификат подписи установленного приложения. Установка выполняется штатным установщиком Android с подтверждением пользователя. Прямые ссылки разрешены только на GitHub и его release-assets/objects HTTPS-хосты, редиректы проверяются. При отсутствии релиза, ошибке сети, хэше, подписи или попытке отката установка не выполняется.

Публикация следующей версии: собрать с *тем же* закрытым ключом; создать Release с тегом `v0.1.5` (пример), прикрепить `PocketCommander-0.1.5.apk` с SHA-256 в GitHub asset metadata, проверить подписанта и пометить релиз latest. Не публиковать приватный ключ, пароли, токены или конфигурации устройств. Android может попросить вручную разрешить установку приложений из Pocket Commander.

## Приёмка на 01.01
- 11 проверок расписания автообновлений (холодный старт, принудительная проверка, активное окно, защита от частых запросов), 19 независимых проверок политики обновлений: сравнение версий, запрет отката, неподходящих тега/размера/хэша, дублирующегося APK и чужого редиректа. Реальный сценарий обновления на телефоне требует двух подписанных релизов и ручного подтверждения.
- 18 JVM-проверок протокола обнаружения: WSD корреляция и тип Computer, запрет чужого namespace/DTD, ограничение on-link, NBSTAT имя/проверка ID/границ/групповых имён. 4 теста DNS-SD объявления. Реальный Wi-Fi поиск ещё предстоит проверить на телефоне.
- 15 тестов агента (11 исходных + 4 DNS-SD): живой loopback HTTPS и реальные метрики, неподходящий сертификат, неверная авторизация, запрет неизвестных команд, запрет питания по умолчанию, тест маршрута с подменённым исполнителем (никакого реального выключения).
- APK собирается Android SDK 35 и ECJ, min API 26. Подпись локальным разработческим ключом. Приложение ещё не сертифицировано для публичной раздачи.
- Android и реальный SMB на пользовательских устройствах: отдельная проверка перед объявлением готовности.

## Дальнейшие этапы
Установить APK и проверить на Redmi, согласовать локальный агент и параллельно проверить ПК. После проверки одной машины подключить Home-PC, Lenovo и Fedora; затем интеграция статусов AICommander/Codex, Wake-on-LAN и журнал событий. Не запускать новые сервисы без согласия владельца.

### Избранное и недавние SMB-подключения

В разделе «Файлы SMB» открой «Избранное и недавние». Список хранит до 12 избранных и 12 последних успешных подключений (IP и имя общей папки). Чтобы быстро заполнить форму, нажми адрес. Введи домен при необходимости, пользователя и пароль заново: они никогда не сохраняются в этом списке. В открытой папке нажми «В избранное». Удаление записи из списка не затрагивает файлы на ПК.

### Общие папки компьютера по SMB

Вводить имя общей папки в форме больше не нужно. Укажи частный IPv4 и учетные данные, нажми «Показать общие папки». Приложение запрашивает список у этого компьютера через защищённое SMB2/3 соединение и MS-SRVS NetrShareEnum (уровень 1), показывает обычные дисковые ресурсы и отдельно скрытые/административные, которые вернул сервер. Перечень не гарантирует право чтения: доступ проверяется при открытии выбранной папки. Никакого поиска локальных дисков, смены ACL или автоматического открытия административных ресурсов нет. Если сервер запрещает перечисление, можно открыть известную общую папку через меню «Другое». Избранное и недавние подсказывают нужную папку, но не сохраняют логин и пароль.

### Интерфейс 0.1.6

Обновлён главный экран, поиск компьютеров и SMB-проводник: единая тёмная палитра, понятные карточки и статусы, кнопки с минимумом 48dp, компактная проверка обновлений.

### Настройки 0.1.7

В настройках приложения можно выбрать светлую, тёмную или системную тему и язык (русский, українська, English, Deutsch либо системный). Выбор сохраняется отдельно от подключений. В SMB добавлена галочка показа пароля: пароль изначально скрыт, не сохраняется вместе с историей.

### Карта и исправления 0.1.8

Карта показывает телефон, текущую локальную сеть, подтверждённый IPv4-шлюз и найденные устройства; это логический снимок, не физическая топология. Исправлен подтверждённый на Redmi вылет из-за обращения к WindowInsetsController до создания DecorView. Усилены ограничения PC-агента, проверка APK, обработка SMB и зависимостей.

### SMB favorites and local credentials (0.1.9)

Favorites and recent connections continue to store only the IP and share name. Selecting one prepares
the exact target; after an explicit SMB sign-in Pocket Commander opens that share directly.
If access is denied, the share list remains available. Existing bookmarks are not reset.

Settings → Credentials manages local SMB profiles. Add or edit a profile by entering credentials,
signing in successfully, and explicitly accepting the save prompt. Refusing or dismissing the prompt
does not close the current session. Stored profiles are bound to their exact canonical private IPv4
target and account; select a matching profile, verify the computer, and press the sign-in button.
The profile password is never populated into the visual password field. Changing the address or
account clears the selected profile. Encrypted passwords cannot be displayed or exported.

Storage uses AES-256-GCM with a generated random IV and a non-exportable Android Keystore key,
authenticating the record version, SMB protocol, profile ID, exact host and account metadata.
IP/domain/login are local metadata; the password is encrypted. No password is saved to history,
clipboard, or backups. If the key or record cannot be read, use manual sign-in; no fallback plaintext
storage or automatic vault reset is performed. Deleting a profile deletes only its local record,
not bookmarks or remote data. Local storage protection is not protection against a compromised or
rooted device, and an IP address alone does not authenticate a server's physical identity.

### Pair a PC using a QR code

On the PC, using the same data directory and Python environment as its Pocket Agent:

```console
python -m pip install --only-binary=:all: --require-hashes -r agent/requirements-qr.txt
python agent/pocket_agent.py --data PATH_TO_EXISTING_AGENT_DATA pair --qr
```

This opens a two-minute **local GUI window** (Python 3.10+ with Tk installed; no SSH session),
showing the QR, PC name, IP/port and complete TLS SHA-256 fingerprint.
It does not save a QR image, send it over the network, put it in the clipboard or print a token.
Do not photograph/share the QR; the displayed code contains the same existing long-lived pairing
secret as the text code. Auto-close is a display timeout, not token expiration.

On Android, choose Add PC → Scan QR, allow camera permission, point at the local PC window, and verify
the exact endpoint and full fingerprint in the confirmation dialog before tapping Confirm and connect.
Camera frames are processed in memory and not saved or transmitted. If the device has no camera,
permission is declined, or the QR window is unavailable, choose Enter code manually and use the
existing local Agent `pair` command. A discovered PC still requires an exactly matching address and port.
Replacing a saved endpoint shows the previous TLS fingerprint and explicitly warns if it changed.
The existing TLS certificate pinning, token authentication and network ports are unmodified.

### Read text documents from SMB

Tap a supported text file (for example TXT, LOG, CSV, JSON, XML, Markdown, INI, YAML or source code)
and choose **Open text**. The built-in read-only viewer supports up to 1 MiB, native scrolling and
pages for long documents, UTF-8 (including BOM) and UTF-16 with BOM. If unmarked UTF-8 is invalid
but Windows-1251 decodes as plausible text, an explicit Windows-1251 action is offered.
No automatic legacy encoding guess, document execution, WebView, external app, phone file save,
or SMB write occurs. Word, PDF and other unsupported/binary formats are not opened as plain text;
use the existing Download action when allowed. The preview is discarded when closed or backgrounded;
cancel stops the preview workflow and closes the current read as soon as the bounded request returns.
File size is checked on the same open SMB handle before and after reading; changes in size trigger retry.
A same-size concurrent modification is not guaranteed to be an atomic snapshot.

### Windows disk inventory

The optional `windows_disk_count` metric is a count of OS-visible disk objects returned by the built-in read-only `Get-Disk` command. It is not a count of mounted volumes or a measurement of unmounted storage usage. Windows may omit dynamic disks; virtual disks can be reported as OS-visible devices. The count is absent while a query is pending or unavailable, refreshed no more than once per minute, with an 8-second background subprocess timeout. No serials, labels or identifiers are exported. Mounted-volume bars remain independent.

### Fast SMB sign-in

Open files from a PC card to see its paired name, exact IP, and only matching saved SMB accounts.
Tap the labelled **Connect to … as …** button to explicitly authorize that account at that target.
No password is loaded or sent merely by opening the screen, editing the address, or rendering a list.
If multiple accounts match, each is a separate explicit action. The standalone SMB screen also lists
saved computers when the address field is empty. For a new target, fill in the address, username
and password; the optional domain is under Advanced settings. Use another account whenever desired.
Saving/overwriting credentials still requires a successful non-guest sign-in and explicit acceptance.

A favorite with exactly one saved account has an explicit share/account button that opens its root
directly in one authenticated SMB connection (no preliminary share enumeration). If more than one
account matches, the target is selected and the desired account is chosen. A denied or missing share
after successful authentication falls back to the share list (or manual share name if enumeration is
denied). Authentication failure never probes another saved account. Changing the selected address
clears manually entered credentials; saved profiles remain bound to their exact host in the local vault.
The displayed IP is not proof of a physical server's identity: verify the intended PC before tapping.

### Revoking an exposed pairing code locally

A pairing QR/code contains a reusable bearer credential. Do not paste it into chat, expose it in screenshots, or share it with other people. If it was exposed, stop the Pocket Agent on that PC and close old pairing windows. In the verified current agent installation, use:

```
python agent/pocket_agent.py --data PATH rotate-token --confirm-revoke
python agent/pocket_agent.py --data PATH serve
python agent/pocket_agent.py --data PATH pair --qr
```

Use the existing configuration directory and your usual explicitly authorized serve options. Rotation is local-only and refuses if the configured port is occupied or another current agent holds its configuration lock. It preserves the TLS certificate/pin, address, port and name and replaces only the bearer token without displaying it. Every previously paired client must pair again; any still-running older release must be stopped before rotation. If the operation cannot safely preserve file permissions, it refuses. On Android, an unreadable or stale encrypted list of connections is kept unchanged and further writes are blocked; it is not silently reinitialized.

### SFTP (native read-only browser)

Open **SFTP · files**, enter an explicit private IPv4 address, SSH port and username. Tap **Inspect
server key**; this performs key exchange but intentionally rejects the still-unknown key before any
user authentication or password. On the trusted PC, independently obtain the fingerprint of the
matching public host key, for example:

```console
ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub -E sha256
```

On Windows OpenSSH the host public keys are normally under
`C:\ProgramData\ssh\ssh_host_ed25519_key.pub` (use RSA or ECDSA public key if that is the observed
key type). Compare the complete SHA256 fingerprint and key type; enter the independent fingerprint
in the app and tap Compare. Do not trust the fingerprint merely because the unverified network server
presented it. Only after an exact match can you type a password and explicitly connect. The second SSH
connection verifies the same exact host/port/user and key before authentication; unknown or changed
keys fail closed. No SSH password or trust record is saved in this release, no keyboard-interactive or
agent/public-key login, no legacy crypto, and modern strict key exchange is required. IPv4 LAN/Tailscale
only; DNS/IPv6 are not supported in this first SFTP slice.

Browse home/parent directories, refresh, view names/types/sizes and open supported text files up to 1 MiB.
At most 500 valid entries are shown; larger directories explicitly indicate truncation, unsafe names
are skipped, symbolic links are not followed. Literal wildcard/backslash names and Unicode are handled
without remote glob expansion. Text uses the same built-in paginated UTF-8/UTF-16/explicit Windows-1251
viewer as SMB. No local or remote file writes, download, edit, delete, shell or command execution are
implemented. File attributes are checked before/after reading; size/mTime changes are rejected, without
claiming an atomic snapshot or race-proof symlink defense. The app's text consumption is bounded to
1 MiB plus a sentinel; JSch stream read-ahead is restricted to one protocol request and can request a
fixed-size chunk beyond that boundary, not an exact wire-level cap. No preview packet is stored to disk.
Cancel or leave the app closes the SFTP session and clears the password/preview; reconnect explicitly.
