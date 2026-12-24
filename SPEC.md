# VPN App Spec — v2rayNG with 7NET-style UI

Decided with Tharuka, 2026-12-18.

## Approach
Fork v2rayNG (GPL-3.0; source must be published if distributed).
Keep engine, VPN service, profile storage and config handling exactly as v2rayNG.
Replace only the UI with a 7NET-style layout. Own name/logo/colors — do not copy 7NET branding/assets.
Forked 2026-12-18 from upstream commit 40c85cc; work happens on branch `sevennet-ui`.

## Screens
- **Home**: big circular power button, Connected/Disconnected, timer,
  selected config name (Network row), download/upload totals, config version + last update time.
  No server/country list.
- **Network list**: the v2rayNG imported-config list, restyled 7NET-style
  (search bar, radio-button rows, protocol + ping shown).
  Items work exactly as in v2rayNG: tap to select, power button connects the selected one,
  edit/delete/share, ping test, switching while connected reconnects.
- **Dashboard** (drawer): Dark theme, V2Ray Settings, Custom DNS,
  Online Update, Offline Update, Clipboard Update, Clear Data, Logs, Exit.
  Import options live here, not on the network list. No QR/manual/subscription UI for the user
  (final call on Offline/Clipboard still open — Online Update confirmed).

## Online Update (confirmed 2026-12-18)
- Dashboard button fetches the config list from a fixed link baked into the app;
  user never enters a subscription URL.
- Underneath: v2rayNG subscription machinery
  (`SubscriptionUpdateViewModel`, `AngConfigManager.updateConfigViaSub`) with one seeded subscription.
- Only the online-fetched configs are replaced; clipboard-imported configs are untouched.
- On failure (no internet / bad link) existing configs stay — never wipe on a failed update.
- Home shows config version + last successful update time.
- Note: the baked-in link can be extracted from the APK, so those configs are not secret.

## Code map (upstream, Compose UI)
- `ui/mobile/main/component/MainScreen.kt` — main screen composition
- `MainDrawer.kt` — becomes Dashboard
- `MainServerPager.kt` — becomes Network list
- `MainImportMenu.kt` — import options to move into Dashboard
- `MainBottomBar.kt`, `MainTopBar.kt` — home power button / status area
- `vm/SubscriptionUpdateViewModel.kt` — Online Update engine
- `app/build.gradle.kts` — applicationId `com.v2ray.ang` to change; minSdk 24, targetSdk 37


## Where the work happens (decided 2026-12-18)
- ALL app work inside GitHub, including coding (Tharuka, 2026-12-18): edits are made as
  commits in the fork via GitHub, APK built with GitHub Actions.
  NOT Codespaces — Tharuka confirmed commit + Actions on 2026-12-18 after the difference
  was explained (Muse has no Codespace access).
  No local coding, no local JDK/Android SDK, no VM disk pressure.
  The local inspection clone was deleted 2026-12-18; this spec moves into the repo
  as an early commit once the fork exists.
- Fresh fork chosen 2026-12-18 (not the existing `EasyVPN-7Net-New` repo).
- Account: **niriellagedilrukshi-crypto** (Tharuka's final choice 2026-12-18; it is also the
  connector default). The other connected account tharukanavod12345678-dev had GitHub Actions
  disabled as of 2026-12-15, support ticket pending then.
- Fork created by Tharuka 2026-12-18: niriellagedilrukshi-crypto/v2rayNG, access verified.
  Debug APK builds run from `.github/workflows/debug-apk.yml` (no signing secrets needed);
  upstream `build.yml` release build needs keystore secrets and is not used yet.


## Signing note

`V2rayNG/app/debug.keystore` is a DEBUG-ONLY key committed on purpose so every CI debug build is signed with the same key and updates install in place. It is not a release key. Create a real, private release keystore (kept out of the repo) before any distribution.

## Auto certificate pinning (2026-12-19)
- Before connecting (and before a restart onto a newly selected profile), a TLS/Hysteria2
  profile with no pinned certificate fingerprint and allowInsecure off gets its server
  certificate SHA-256 fetched automatically (existing `CertificateFingerprintManager`
  fetch, 5s timeout, connect waits at most 10s) and stored as `pinnedCA256`.
- This is trust-on-first-use: the first certificate seen is pinned; later connections
  verify against it. An existing pin is never overwritten, REALITY/non-TLS profiles are
  skipped, and a failed fetch leaves the profile unchanged (allowInsecure is never
  flipped on as a fallback).
- Reason: configs whose SNI does not match the server certificate (e.g. SNI youtube.com)
  connect but pass no traffic until the fingerprint is pinned; users should not have to
  fetch it manually in the editor.

## UI cleanup + Check Update (2026-12-19, approved by Tharuka)
- Dashboard = Online Update, Clipboard Update, Offline Update, Clear Data,
  Check Update, Logs, Exit only. Settings, Subscriptions, Routing, Per-App
  Proxy, User Assets, Promotion, Backup/Restore, About, Translators hidden
  (code kept). Network list: group tabs, floating connect bar, share/export
  and delete entry points hidden; select/search/ping/import kept.
- Check Update checks OUR GitHub Releases (debug-N), not upstream. Build
  number embedded via -PBUILD_NUMBER=<Actions run number> into
  BuildConfig.BUILD_NUMBER (0 locally).
- Home shows selected config ping, public IP + country while connected
  (fetched through the local HTTP proxy since the app bypasses its own VPN;
  silent failure), and config version/last-update placeholder read from
  MMKV keys online_update_config_version / online_update_last_time.
- Auto Online Update check on app open: implemented 2026-12-20 (see
  "Online Update live" below).

## Rebrand: NexVPN (2026-12-20, approved by Tharuka)
- App name **NexVPN** everywhere user-visible (launcher label with no
  "(F-Droid)" suffix, top bar, notifications, Check Update version line).
  GPL attribution/license texts and upstream source references stay intact;
  no claim of original authorship. Source package names remain
  `com.v2ray.ang` internally.
- applicationId is exactly `com.nexvpn.app` (fdroid flavor suffix removed),
  so it installs as a new app next to the old `com.v2ray.ang.fdroid`;
  configs must be re-imported, then the old app can be uninstalled.
  Shortcut target packages updated; provider authorities already used
  `${applicationId}`; `nexvpn://` deep-link scheme added alongside the
  legacy `v2rayng://`.
- Icon: dark (#050807) adaptive background with a bold teal (#00C2A8) N
  mark (vector foreground, generated legacy mipmap PNG fallbacks).
  Release assets are now `NexVPN_<version>-fdroid_<abi>.apk`; Check Update
  asset matching (fdroid + arm64) and build-number embedding unchanged.

## Online Update live (2026-12-20)
- Config list file: `configs.txt` on the **`configs` branch** of
  niriellagedilrukshi-crypto/v2rayNG, served at
  https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/configs.txt
  (baked into the app as `OnlineUpdateManager.CONFIG_URL`). The `configs`
  branch is used because pushes to `master` trigger upstream workflows and
  pushes to `sevennet-ui` trigger app builds; editing `configs.txt` on the
  `configs` branch triggers nothing.
- **How Tharuka updates configs:** edit `configs.txt` on the `configs`
  branch on GitHub — one config link per line, `#` name at the end of each
  link is what users see. Bump the first line
  (`# NexVPN config version: N`) so Home shows the new version. Users get
  the new list on Config Update / Online Update, or via the silent
  auto-check. No app release needed. The file is public: anyone with the
  link can see the configs.
- Semantics (`handler/OnlineUpdateManager.kt`): fetch (local proxy first,
  then direct), import into the default group, then remove exactly the
  GUIDs the previous online update added (tracked in MMKV
  `online_update_guids`). Clipboard/file/QR-imported configs are never
  touched. Failed download or a file with no valid configs deletes nothing
  and shows an error. If the selected config was replaced, the first new
  online config is selected; a user-imported selection is kept.
- On success Home's Config line fills in from MMKV
  `online_update_config_version` (from the version marker) and
  `online_update_last_time`.
- Silent auto-check on app open: at most once every 6 hours, applies only
  if the file content hash changed, no dialogs on failure.

## Home redesign + guide + UI improvements (2026-12-20, approved by Tharuka)
- Home layout (from a reference app screenshot Tharuka chose; layout only,
  NexVPN dark+teal brand, no copied assets/text/colors): app-name top bar
  (drawer access kept), "DURATION" label + session timer, large circular
  teal-N logo emblem over a faint dotted globe drawn in Compose Canvas
  (abstract, no external image), three-column row Config Version
  (`online_update_config_version`) | Status (Connected teal / Disconnected
  red) | IP (+ country when known), full-width pill Network row (globe
  icon, selected config name, protocol · coloured ping subtitle, chevron
  in a circle; tap opens the Network sheet), download/upload pill split in
  the middle with live speed/sec + session total (TrafficStats diff), and
  a large circular power button near the bottom with an outer ring
  (teal glow connected, red tint disconnected, greyed with a plain
  bilingual reason + dialog when no config is selected). Home scrolls on
  small heights. No Auto Select Server, no CREATE.
- No configs: Home shows a bilingual hint + Config Update button.
- First-open guide (Sinhala + English, shown once, MMKV flag
  `nexvpn_guide_shown`): 1) Tap Config Update to get configs 2) Choose a
  network 3) Tap the power button to connect; Start button. Dashboard
  gains a Help item (උපදෙස් / Help) reopening the same guide, so Dashboard
  is now the previous 7 items + Help. Dashboard header shows
  "NexVPN v<version> · Build <BUILD_NUMBER>".
- Network sheet (reference layout, same build): search bar with the
  search icon on the RIGHT, segmented tabs "Recommended | All Networks"
  under it, Config Update button + ✕ kept in the header, bordered card
  rows (globe icon left — no flag emoji, per-config country is not known
  and flags are never invented — name, protocol · ping subtitle with
  ping coloured teal ≤150 ms / amber ≤350 ms / red above or timeout,
  radio right), "Connected" badge on the currently connected card, and a
  loading spinner on the Config Update button while an update runs.
  Recommended = online-update configs (GUIDs tracked in MMKV
  `online_update_guids`), sorted by ping ascending, unknown ping last;
  All Networks = everything incl. clipboard imports. Search filters
  within the active tab. Default tab: Recommended if it has items, else
  All Networks (until the user picks a tab).
- Splash: NexVPN logo on black as MainActivity launch window background
  (`NexSplashTheme` + `drawable/nex_splash.xml`), no artificial delay.
- Notification: speed (↓/↑) always shown while connected (old hidden
  settings toggle no longer gates it) and the stop action is labelled
  "Disconnect" with a power icon; foreground-service structure unchanged.
- Plain Sinhala+English messages for failures we control: online/config
  update failed (existing configs kept), no network selected, connection
  failed. Raw technical detail goes to Logs only.


## Release signing (2026-12-20)
- A private NexVPN release keystore was generated (PKCS12, alias `nexvpn`, CN=NexVPN, 10000-day validity, SHA-256 cert fingerprint E9:05:88:81:EB:B9:0D:70:F4:B4:C4:06:29:7D:28:86:0B:14:CD:86:31:03:F1:80:98:D0:48:E7:E8:EB:6A:FF).
- It must NEVER be committed to this public repo. CI reads it from GitHub Actions secrets: `RELEASE_KEYSTORE_B64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS`. The workflow builds `assembleFdroidRelease` release-signed when the secret exists, otherwise falls back to the debug key with a warning.
- Backup of keystore + passwords is kept offline by Tharuka (local backup folder `~/workspace/vpn-app/release-keystore-backup/` on the Muse VM until handed over). **Losing this key/passwords ends in-place updates forever** — users would have to uninstall/reinstall.
- First release-signed APK will NOT install over debug-signed builds (signature change): one last uninstall/reinstall, configs re-import via Config Update.

## Android TV removed (2026-12-20)
- All `ui/tv` screens, leanback launcher/feature, TV banner and TV tests removed. Phone-only app.

## Announcements (2026-12-21)
- `announcement.json` on the `configs` branch:
  `{"id": N, "title": "...", "message": "...", "updated_at": "..."}`;
  inactive state is `{"id": 0, "title": "", "message": ""}`. Raw URL:
  https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/announcement.json
- Managed from the web dashboard (Announcement section: publish bumps
  `id` by 1, clear writes the inactive state). No app build needed to
  send an announcement.
- App checks on launch (throttled to once per ~25 minutes), on manual
  Config Update, and via Dashboard → නිවේදන / Announcements (fresh
  fetch, re-read anytime). An announcement with `id` newer than the
  last-seen id in MMKV pops up once; dismissing marks it seen. Fetch
  failures are silent and never block connecting.
- Notifications + missed announcements (2026-12-21): a WorkManager
  periodic check (about every 30 minutes, network required, unique
  work with UPDATE policy so interval changes reach existing installs)
  fetches the same JSON in the background and posts a system
  notification (own channel "Announcements / නිවේදන", BigText) when
  the announcement is newer than the last-notified id and not yet
  seen; tapping it opens the app and shows the announcement dialog.
  Delivery is periodic, NOT instant push (no FCM/server): while the
  app stays closed a notification can take up to ~30 minutes to arrive;
  opening the app or tapping Config Update checks immediately.
  POST_NOTIFICATIONS (Android 13+) is asked once after the first-open
  guide; if denied, no repeated nagging and the popup/bell still work.
- The latest announcement content is cached in MMKV, so re-reading
  works offline: the drawer item falls back to the cached copy when
  the fetch fails, and a bell icon on the Home top bar shows a dot
  badge while a cached announcement is unseen; tapping the bell
  re-opens it. Seen = dialog dismissed via popup, bell, drawer or
  notification tap (which also clears the notification); notified is
  tracked separately so each announcement notifies at most once.

## Identity cleanup + own version (2026-12-21)
- Localized strings no longer call the app v2rayNG in any language;
  widget/QS-tile labels are "NexVPN"; log share file is
  `nexvpn_logcat_…` and Logs UI relabels V2Ray lines; HTTP
  User-Agent is `NexVPN/<version>`; `v2rayng://` deep link and the
  QR long-press shortcut removed (`nexvpn://` kept); dead upstream
  URLs repointed to this repo; stock subscription/core-test
  notification channels deleted on startup. LICENSE/GPL attribution
  kept. Internal `com.v2ray.ang` package intentionally unchanged.
- Own version scheme: versionName 1.0.0, versionCode base
  1000 + build number (fdroid output formula unchanged, still
  monotonic over 2.4.6 builds). APK asset renamed to
  `NexVPN_1.0.0_arm64-v8a.apk` (no `-fdroid`); Check Update prefers
  the new name and still recognizes the old one, and older builds'
  any-.apk fallback finds the new asset, so in-app update works
  across the rename.

## Update popups + notifications (2026-12-21)
- Config/app updates are offered, not silently applied: on launch
  (after guide; announcement popup first, then app, then config, one
  dialog at a time) a newer config version (network check at most
  every ~25 minutes) or app build (at most hourly, cached known
  build in between)
  shows a bilingual popup with Update now / Later. Later snoozes that
  version/build for 1 day and it is not applied meanwhile. First
  install / no configs still auto-fetches configs without a popup.
  Manual Config Update and Check Update unchanged; app Update now
  starts the existing in-app download. Failures are silent.
- The ~30-minute background worker also checks both and posts one
  notification per config version / app build on the separate
  "Updates / යාවත්කාලීන" channel (periodic, not instant push).
  Tap opens the matching popup; snooze prevents re-notify; showing
  the popup or applying/updating cancels the notification.
  POST_NOTIFICATIONS denial degrades to popup-only.

## Single-process service (2026-12-21, build 39)
- CoreVpnService/CoreProxyOnlyService/CoreRootService, QS tile,
  widget, shortcut activities and Tasker receiver no longer run in
  the separate `:daemon` process; they run in the main process.
  Reason: Android can mark the `:daemon` process record "bad" after
  an update/crash and then refuse to launch it at all ("process is
  bad"), leaving users unable to connect even after force-stop,
  while the UI process launches fine. Main-process service bypasses
  that record entirely. Tile/widget/shortcuts moved too because they
  read `CoreServiceManager.isRunning()` static state, which must
  share the service's process. MMKV already uses MULTI_PROCESS_MODE,
  broadcasts are unchanged, and the foreground service keeps the
  process importance high. Tradeoff: a native core crash now also
  takes the UI process (START_STICKY restart still applies), and
  aggressive OEM task-killers could drop the VPN when swiping the
  app away. `:tasks` (test/subscription) and `:bg` (WorkManager)
  processes are unchanged; they are not on the connect path.

## Advanced instructions: spotlight tour + troubleshooting wizard (2026-12-21, build 40)
- Spotlight/highlight tour (Sinhala + English): dims Home and highlights
  one real feature at a time (power button, Network row, Config Update
  inside the opened Network sheet, announcement bell, dashboard menu)
  with an explanation card, Back/Next/Skip and a step indicator.
  Shown once (MMKV `nexvpn_tour_v1_shown`), including once after the
  upgrade that introduced it; queued after the first-open guide and
  before announcement/update popups and the notification-permission
  ask. Replayable from Dashboard Help. Touches are consumed during the
  tour so it cannot trigger connect/disconnect.
- Dashboard Help is now a help centre: quick steps, tour replay, and a
  troubleshooting wizard (Internet not working / Cannot connect /
  Speed is slow / App update + Play Protect / No configs) with
  step-by-step Sinhala+English fixes and in-app action buttons
  (Config Update, Check for update) where a flow exists. Includes:
  internet not working -> Config Update then reconnect; disconnect
  the VPN before installing an app update; Play Protect 'Install
  without scanning' note. Clear Data is not a wizard step.
- Build 41 fix (on-phone screenshots): tour card title/Sinhala text
  was dark-on-dark (default content color) - all guide/help text now
  explicit light colors; Next/Done is a full-width pill on its own
  line with Skip/Back below, so it never squeezes/wraps. Tour
  shown-once flag unchanged.

## Language picker, Zigzag N logo, polish (2026-12-22, build 42)
- First-open language picker: Sinhala or English only (no Tamil),
  shown once on first open and once after this upgrade; choice
  persisted (MMKV `nexvpn_language`, synced to Android per-app
  locale `si`/`en` via AppLocaleManager + `values-si` resources).
  Whole visible app is single-language after choosing: Home,
  Network sheet, Dashboard, Help/guide, spotlight tour,
  troubleshooting wizard, announcement/update popup chrome, errors,
  toasts and notification text. Announcement title/message stay as
  authored. Language changeable later from Dashboard > Language /
  භාෂාව. Tour shown-once flag unchanged.
- New logo "Zigzag N" (Tharuka's pick, sample B): stylized N, teal
  left pillar with zigzag diagonal, white right pillar, dark
  background. Applied to launcher adaptive icon + legacy mipmaps,
  splash, Home emblem, drawer header, notification small icons
  (white silhouette), QS tile and shortcut icons. Not Netflix-like,
  not a v2rayNG copy.
- Polish: "Online Update" renamed to "Config Update" everywhere
  user-visible; Clear Data moved below the drawer divider above
  Exit (confirmation kept); Logcat renamed "Problem report" /
  "ගැටලු වාර්තාව" (log share unchanged); Exit uses a logout icon,
  not power; drawer labels single-language; Home network row shows
  ping only (no VLESS/protocol subtitle).
- The "disconnect VPN before installing an app update" tip is
  removed (supersedes build 40 note): updating while connected is
  fine, download needs internet, VPN may disconnect briefly during
  install, reconnect after, configs remain. Play Protect note and
  internet-not-working -> Config Update then reconnect kept.

## Core audit fixes (2026-12-22, Phase 2A)
- **Global routing**: private/LAN IP + domains direct, everything else
  through the VPN. The old China-bypass (WHITE) preset is no longer
  the default; a one-time migration (`nexvpn_core_defaults_v2_migrated`)
  replaces existing installs' rulesets (locked rules kept) because the
  routing UI is hidden. UDP 443 (QUIC) is not blocked in any preset.
- **DNS**: domestic/direct DNS is the system resolver (`localhost`,
  for LAN/private names only), never AliDNS; migration rewrites a
  stored AliDNS value and the AliDNS hosts entry is gone. Other names
  resolve via the remote DNS through the VPN.
- **IPv6**: always tunneled (`PREF_IPV6_ENABLED` forced on at app
  init, defaults true at every read site; toggle hidden), so IPv6
  never leaks outside the VPN. TUN routes global IPv6 (2000::/3 +
  fake pool, or ::/0 when LAN bypass is off); hev tun2socks and
  WireGuard/MASQUE outbounds get IPv6 addresses too.
- **Certificate pin recovery**: after a fresh start the core runs a
  connection test; on failure it re-fetches the certificate
  fingerprint, updates the pin if the certificate changed, restarts
  once and re-tests. Still failing shows a plain localized
  (Sinhala/English) "connected, but no internet" message instead of
  silent Connected-no-internet. Config Update carries pins across
  re-import by server identity (type/server/port/security/SNI).
- **Clear Data**: disconnects, removes all profiles AND groups/
  subscriptions and selection, and clears every online-update key,
  so the next open auto-fetches configs like a first install.
  Confirmation kept; language/guide/tour flags kept.
- **Connect races**: every start/stop/restart takes an intent token;
  auto-pin waits, stop-waits and start recovery abandon superseded
  intents. Disconnect -> reconnect waits for the old core to actually
  stop (stopping flag) instead of racing it; restart waits likewise.
- **Entry points**: tile, widget, shortcuts, Tasker, boot and
  always-on all go through `LauncherManager` (auto-pin included).
  Missing VPN permission parks a pending-start flag and opens the app
  to ask (tile collapses into the app); a blocked background open is
  picked up on next manual open. No silent Starting-then-stop.
- **Config Update while connected**: if the running config was
  replaced, its replacement (same server identity, else first new)
  is selected and the app auto-reconnects, so the name on screen and
  the traffic always agree.
- **Network handover**: core reload retries once; if it still fails
  the service stops cleanly (TUN closed, notification cancelled, UI
  disconnected, localized error) instead of a blackhole TUN.
- **Notification speed**: core traffic stats are always on in the
  generated config (normal and custom profiles), so speed always
  shows; the hidden toggle no longer gates it.

## Notification/update audit fixes (2026-12-22, Phase 2B)
- **Background worker**: unique periodic work now uses KEEP, so opening
  the app never resets the initial delay/next run (UPDATE restarted the
  30-minute clock on every open and frequent opens could starve it).
  Announcement, config and app checks each have their own try/catch, so
  one failure no longer skips the checks behind it. The worker forces a
  fresh app-update check each run.
- **App update check off the GitHub API**: the app reads
  `latest-build.json` on the `configs` branch as a raw file
  (`{build, version, tag, apk_name, download_url, size, notes,
  published_at}`; seeded with build 44). No unauthenticated API rate
  limit. The CI workflow rewrites it after every successful release
  publish via the authenticated Contents API (`contents: write`), so it
  stays correct each build with no manual step; pushes to `configs`
  trigger no workflows. Download URL is validated (this repo's release
  download path, `.apk`) and the in-app download is unchanged. Launch
  throttle 60 -> 25 minutes; failure backoff 15 min doubling to a
  2-hour cap for automatic checks; manual Check for update always
  fetches fresh (cache-buster) and ignores throttle/backoff.
- **Signing fail-safe** (supersedes the debug fallback above): the
  workflow fails before building if any of the four release-signing
  secrets is missing, builds release-only, and verifies every APK's
  signer cert SHA-256 is
  E9:05:88:81:EB:B9:0D:70:F4:B4:C4:06:29:7D:28:86:0B:14:CD:86:31:03:F1:80:98:D0:48:E7:E8:EB:6A:FF
  before upload/publish. Publish is idempotent on re-run.
- **Announcements**: launch shows a cached unseen announcement as the
  popup (not just the bell) when throttled/offline; the 25-minute
  throttle is stamped only after a successful fetch+parse, so failures
  do not suppress the next check. Fetches use a cache-buster.
- **Config validation**: Config Update reports imported vs total
  candidate lines when some are invalid (localized Sinhala/English,
  e.g. "2 of 3 config(s) imported; 1 invalid line(s) were skipped"),
  including the all-invalid failure case; invalid lines are no longer
  silently dropped. Manual Config Update uses a cache-buster for the
  raw CDN; automatic checks stay cacheable. Launch/manual throttles
  stamp only after a successful fetch.
- **Workflow**: docs/SPEC-only pushes (`**.md`, `docs/**`) do not build;
  concurrency group per ref with `cancel-in-progress: false` (never
  cancel mid-publish); `:app:testFdroidDebugUnitTest` gates the publish.

## Polish audit fixes (2026-12-22, Phase 3)
- **Languages**: `localeFilters` is exactly `en` + `si` and the
  `Language` enum only has auto/English/Sinhala, so Android per-app
  language offers exactly the two shipped languages (no partial
  upstream translations mixing with the NexVPN UI). Sinhala gaps
  filled (Clear Data toast, pin-fetching, tile first-use, delete
  counts, permission/logcat/menu strings, hardcoded "Config Update"
  labels). The update dialog shows a localized generic note, never
  the raw English GitHub release notes.
- **Background language**: `NexLanguage` re-reads the persisted
  choice from MMKV on every string access (and the worker refreshes
  explicitly), so `:bg` notifications follow the chosen language
  instead of the language at process start.
- **Problem report**: log loads immediately on open; share/copy with
  an empty log reloads and shows a localized message instead of
  sending an empty file.
- **Entry points**: QR launcher shortcut removed (both shortcut
  files), `ScScannerActivity` deleted, and the exported
  `UrlSchemeActivity` (share-sheet SEND + `nexvpn://install-config` /
  `install-sub` deep links) deleted with its view model - configs
  arrive via Config Update (clipboard/file import code stays hidden
  in-app as before). Exit asks for confirmation while connected.
- **Honest traffic/ping**: Home totals/speed come from the core's
  proxy-outbound counters accumulated in `CoreServiceManager`
  (direct/blocked and the app's own direct traffic excluded), not
  TrafficStats UID bytes. Pings carry a measurement timestamp and
  show their age ("just now" / "5m ago" / ...); a failed test
  overwrites the stored value (timeout) instead of leaving a stale
  good ping.
- **IP check**: HTTPS endpoints only (cleartext ip-api.com removed;
  a configured non-HTTPS endpoint is ignored).
- **Errors**: no raw English exception toasts; failures show the
  localized plain message, detail stays in the log.
- **Local proxy auth**: the loopback SOCKS/HTTP proxy (10808)
  requires a random per-install credential generated once into MMKV
  (`SettingsManager.ensureLocalProxyCredentials`); LAN sharing and
  system-HTTP-proxy append are forced off, inbounds always bind
  loopback, and custom raw-JSON profiles have socks/http inbounds
  forced to loopback + the same credential. All internal consumers
  (hev tun2socks, HttpUtil, IP check, update download) already send
  the credential from the same getters, so this was feasible without
  breaking the core. Other apps on the phone can no longer use the
  tunnel through the unauthenticated loopback proxy.
- **Backup**: `allowBackup=false` (MMKV holds configs/credentials;
  nothing user-critical needs cloud backup - Config Update restores
  configs).
- **Tile/widget**: tile tap decides from live core state (not the
  possibly stale tile state) and shows a localized
  Connected/Disconnected subtitle; start/stop requests a tile rebind
  + widget redraw; widget redraws optimistically on tap, refreshes
  every 30 minutes, and uses the Zigzag N mark. Round launcher icon
  gained the monochrome layer.
- **Naming/cleanup**: README + fastlane metadata say NexVPN (GPL /
  upstream v2rayNG attribution kept); unused `AppConfig.APP_API_URL`
  and the `GitHubRelease` DTO removed.

## UI audit fixes (2026-12-24)
- **Connecting/Disconnecting**: amber status pill ("Connect වෙනවා… /
  Connecting…", "Disconnect වෙනවා… / Disconnecting…") with a spinner on
  the pill and around the power button; taps are ignored during the
  transition (a second tap cannot cancel), state clears on
  success/failure or after a 45s timeout with a plain localized
  message under the button.
- **Home fit**: always scrollable with a minimum one-screen height, so
  it looks SpaceBetween when it fits and scrolls (never half-cuts the
  power button) on small heights / large font or display size; emblem
  and power button shrink on short screens and large font scale;
  no-config state hides the traffic pill; content max width 480dp
  (landscape/tablet).
- **Tour card**: real measured height, clamped inside the screen with
  status/navigation insets, scrollable if needed; Back on the left,
  Next/Done on the right with a minimum width (no wrap/squeeze).
- **Language picker**: Close/cancel when opened from Dashboard,
  checkmark on the current language, neither option pre-highlighted
  before the first choice, re-tapping the current language does not
  recreate the app. Dashboard Language row shows the current language.
- **Duration timer**: from the persisted core start time
  (`nexvpn_session_start_millis` in MMKV, set on fresh core start,
  cleared on stop/failure), so it survives closing/reopening the app.
- **Network search**: `imePadding` + `adjustResize`, IME Search action
  hides the keyboard, clear (×) button, query resets when the sheet
  closes, results stay visible above the keyboard.
- **Loading dialogs**: Config Update and announcement loading dialogs
  show progress and a working Cancel that closes safely (a cancelled
  Config Update discards its result/announcement; configs already
  fetched in the background are not rolled back).
- **Announcements queued**: never stacked over Config Update / update
  popups / the announcements dialog; seen is marked only on OK,
  outside-tap/back leaves the bell badge.
- **Destructive actions**: Clear Data (now titled) / delete / Exit
  confirm buttons are red; dialogs share one style (24dp corners,
  surfaceContainerHigh).
- **Toast**: shown at the top (never covers the power button), 48dp
  close target, status icon, success/error/info backgrounds with
  white-text contrast ≥4.5:1, duration scales with length up to 10s
  for long Sinhala errors, tap dismisses.
- **Touch targets / truncation**: sheet tabs and Config Update button
  ≥48dp; traffic numbers, sheet header, version-line date (date only),
  tab labels ellipsize; row ping keeps full width, protocol truncates
  first. Connected power icon is dark on teal (contrast >3:1).
- **No-ping state**: Home shows "Ping එක තවම නැහැ / No ping yet" when a
  config is selected (not "Tap to choose"); sheet rows show "— ms".
- **Widget**: active state teal (orange v2rayNG colours removed),
  dark label/state pills readable on light wallpaper, state shown as
  text (Connected/Disconnected), not colour-only, with a content
  description.
- **Shortcuts**: distinct dark icons with play/stop/switch badges
  (visible on light popups), labels Connect / Disconnect / Switch
  (long labels keep the NexVPN name, no "service").
- **No white flash**: dark window background in every theme, dead
  LightColor/orange scheme removed, Android 12+ splash attributes
  (`values-v31`), launcher `roundIcon` set.
- **TalkBack**: button roles + state descriptions on the power button,
  network row, server rows (radio), drawer items and the bell
  (unseen announcement announced); widget state described.
- **Network sheet**: drag-handle drag-to-dismiss, larger outside-tap
  area, top-bar menu/bell disabled while the sheet is open, group
  pager dots when there is more than one group.
- **Polish**: drawer header shows the app name once with a subtle
  version/build line; drawer items single-line, max width 360dp;
  Help wizard has a scrollbar, auto-scrolls on expand, only the card
  header toggles, Play Protect note not duplicated inside Help;
  first-open guide cannot be permanently dismissed by outside-tap and
  says where Config Update is (Dashboard menu or network list);
  empty states centred/padded with a loading label instead of a
  "no network" flash; missing Sinhala strings filled (drawer/TalkBack,
  notification channel names); "කාලය" no longer letter-spaced
  (Sinhala shaping); notification stop action is short
  ("Disconnect"); QS tile label always "NexVPN" (server name in the
  subtitle); update popup Later reads "Later (tomorrow) /
  පස්සේ (හෙට)".
