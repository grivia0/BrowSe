<div align="center">
  <img src="docs/readme/hero.svg" alt="BrowSe — a Material 3 Expressive browser for Android" width="100%" />
</div>

<div align="center">

[![Android 9+](https://img.shields.io/badge/Android-9%2B%20%C2%B7%20API%2028-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose BOM](https://img.shields.io/badge/Compose%20BOM-2025.12.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-16637A?style=flat-square)](https://m3.material.io)
[![Gradle](https://img.shields.io/badge/Gradle%208.13%20%C2%B7%20AGP%208.13.2-02303A?style=flat-square&logo=gradle&logoColor=white)](https://developer.android.com/build)
[![Unit tests](https://img.shields.io/badge/tests-JUnit%204%20%C2%B7%20JVM-25A162?style=flat-square&logo=junit5&logoColor=white)](#tests)

**A small, private, Material 3 Expressive browser for Android.**
Kotlin and Jetpack Compose over the system WebView, with a uBlock-style filter
engine on every request and an incognito session that lives in its own process.

[Features](#features) · [Screens](#screens) · [Design language](#design-language) ·
[How it works](#how-it-works) · [Privacy](#the-privacy-pipeline) · [Build](#build-and-run) ·
[Roadmap](#known-limits-and-roadmap)

</div>

---

## Why another browser

Most mobile browsers are either a thin WebView shell with stock widgets, or a full
Chromium fork nobody can read in an afternoon. BrowSe takes the middle path: the
platform WebView does the rendering, and everything the user actually touches — the
chrome, the tab model, the menus, the privacy layer — is app code you can read in a
sitting.

- **No engine fork, no bundled Chromium.** 43 Kotlin files, about 9,400 lines, one Gradle
  module, and no runtime dependencies beyond AndroidX.
- **Chromium-grade privacy plumbing, hand-built.** Filter lists are parsed into a
  token-indexed matcher, cosmetic rules become injected CSS, and the identity WebView
  presents to sites is configurable.
- **Material 3 Expressive, not "Material 3-ish".** Full-width bottom app bar, search-bar
  geometry for the address field, `surface container` tones instead of alpha stacks,
  spring motion throughout.

---

## Features

<table>
<tr>
<td width="50%" valign="top">

<strong>Tab model with groups</strong>

Tabs keep their own WebView, survive restarts, and can be filed into named, coloured
groups. The switcher shows a captured preview per tab and a FAB for the next one.

</td>
<td width="50%" valign="top">

<strong>Long-press link actions</strong>

A long press on any link opens a sheet: open here, open in a new tab, open in
incognito, copy, share. Non-HTTP(S) targets never reach the sheet.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Ads and trackers off by default</strong>

EasyList + uBlock filters for ads, EasyPrivacy + uBO badware for trackers. Two
independent engines, so the two toggles stay meaningful. Main documents are never
blocked — the blocker fails open.

</td>
<td width="50%" valign="top">

<strong>Incognito in its own process</strong>

A separate `:incognito` process, a private WebView data directory, an in-memory store
and no history. Closing the session wipes cookies, storage and cache.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Fingerprint defence</strong>

Eight built-in device profiles that keep user agent, client hints, screen, DPR, WebGL
strings and hardware values consistent with each other, plus seeded canvas and audio
noise that survives restarts.

</td>
<td width="50%" valign="top">

<strong>Library screens</strong>

History grouped by day, bookmarks with one-tap removal, and downloads handed to
`DownloadManager` with open and delete actions from inside the app.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Address field that behaves like an omnibox</strong>

Typed host, search query and full URL all go through one normaliser. HTTPS is
preferred, `localhost` and IP literals are recognised, and text that cannot be a host
becomes a search on the engine you picked.

</td>
<td width="50%" valign="top">

<strong>Locale that is never guessed</strong>

The `Accept-Language` header comes from an explicit setting — language only, never the
region — and is applied before the first WebView exists, so a page cannot derive your
country from the request.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Web apps from the home screen</strong>

A pinned shortcut opens the page in its own task with BrowSe's engine: no address bar,
no tabs, back walks the site's history — and the filter lists, fingerprint profile and
cookie rules still apply, which a site-installed PWA would not give you.

</td>
<td width="50%" valign="top">

<strong>Encrypted password vault</strong>

AES-256-GCM under a key held by the Android Keystore, so pulling the file off the device
yields nothing. Exports are encrypted with a passphrase you choose (PBKDF2 + AES-GCM);
imports read Chrome, Bitwarden and Firefox JSON or CSV.

</td>
</tr>
</table>

---

## Screens

| Surface | What it does |
| --- | --- |
| **Browser** | Address/search container, reload-or-stop and overflow actions in the top bar; back, forward, start page, bookmark star and the tab counter in the bottom app bar. |
| **Start page** | Time-aware greeting, search field, shortcut grid and most-visited sites on one of three gradients (`Aurora`, `Midnight`, `Plain`). |
| **Tab switcher** | `ListItem` rows with live previews, group chips, per-tab options and a new-tab FAB. |
| **Overflow menu** | New tab / incognito, library entries, desktop-or-mobile toggle, add to home screen, share, settings and close tab — grouped by dividers, destructive item in the `error` role. |
| **Link sheet** | Modal sheet raised by a long press on a link, with the target's label as the title. |
| **Settings** | M3 preference lists: general, appearance, shortcuts, privacy & security, fingerprint, data. |
| **Passwords** | Searchable vault list with reveal and copy per row, an add/edit dialog, and import/export in the app bar. |
| **Web app** | The page alone, with a slim bar for title, back, reload and the way back to the full browser. |
| **History / Bookmarks / Downloads** | Grouped lists with per-row removal and a clear-all action in the app bar. |
| **Error overlay** | Tonal hero card with the WebView error code, failing URL and retry / start-page actions. |

---

## Design language

BrowSe is themed as **Material 3 Expressive**: the expressive *character* — big tonal
containers, springs, emphasized type — on top of the stable M3 component set.

<div align="center">
  <img src="docs/readme/color-roles.svg" alt="The light palette's key colour roles: primary #16637A, primaryContainer #BDE9F8, secondary #4B626B, tertiary #5A5C7E, surfaceContainerHigh #E4EAEC, outlineVariant #BFC8CB, error #BA1A1A" width="100%" />
</div>

### Colour

The static palette is a teal/blue scheme picked from the launcher artwork; **dynamic
colour** (Android 12+) replaces it with the wallpaper palette when enabled. Both are
declared as complete role sets, including the six `surfaceContainer` steps, because the
layout separates planes by **tone**, not by stacking alpha:

- `background` — the page frame and the top bar strip
- `surface` — panel and settings backgrounds
- `surfaceContainer` — the bottom app bar and both dropdown menus
- `surfaceContainerHigh` — the address container, so it floats over the app bar
- `surfaceContainerLow` — settings groups and cards

### Type

`Emphasized` wraps the baseline type scale with a heavier weight and tightened
tracking, and is applied per element — headlines, section headers, selected rows, the
one emphasized action per screen. Both scales are used together; emphasized is never a
blanket replacement.

### Motion

Springs, declared as the published `md.sys.motion.spring.*` tokens, handed to the
individual transitions:

| Token | Damping | Stiffness | Used for |
| --- | ---: | ---: | --- |
| default spatial | 0.8 | 380 | page and tab transitions, expanding containers |
| fast spatial | 0.6 | 800 | the toolbar actions collapsing |
| slow spatial | 0.8 | 200 | full-screen sheets |
| default effects | 1.0 | 1600 | the general-purpose fade |
| fast effects | 1.0 | 3800 | content fading in place while something moves |
| slow effects | 1.0 | 800 | cross-fades between whole screens |

Spatial springs are allowed to overshoot; effects springs are critically damped, so a
colour or opacity never bounces. Elevation follows the M3 levels (`level0..level5` =
0, 1, 3, 6, 8, 12 dp) and is only used on surfaces that genuinely float — the address
container, menus and the link sheet.

### Components used as the spec intends

| Concern | Component |
| --- | --- |
| Navigation | `BottomAppBar` across the full window width, five evenly weighted actions |
| Search | A 56dp, fully rounded `surfaceContainerHigh` container that **widens** into the space the page actions occupied instead of being covered by them |
| Menus | `DropdownMenu` with `extraSmall` corners, `surfaceContainer` fill, tonal + shadow elevation, `outlineVariant` dividers |
| Lists | `ListItem` rows everywhere — settings, shortcuts, tabs, history, bookmarks |
| Settings toggles | The row is the control: `toggleable(role = Role.Switch)` with a display-only `Switch` |
| Primary action | A FAB in the tab switcher, not a second app-bar icon |
| Link actions | `ModalBottomSheet` |

---

## How it works

One `ComponentActivity`, one `BrowserController`, one WebView per tab. Compose observes
the controller's `StateFlow`s; the WebView is attached with `AndroidView` and handed back
to the controller when the tab changes, so a tab keeps its page, scroll position and
form state while it is not on screen.

```mermaid
flowchart TB
  subgraph UI["Compose UI"]
    A["BrowserScreen<br/>top bar · bottom bar · panels"]
    B["AddressBar · BrowserMenu<br/>TabSwitcher · Settings"]
    C["LinkMenuSheet"]
  end
  subgraph Ctrl["BrowserController"]
    D["tab model + WebView cache"]
    E["pageTouch · linkTarget signals"]
  end
  subgraph WebLayer["Web layer"]
    F["BrowseWebView<br/>one WebView per tab"]
    G["BrowseClient<br/>shouldInterceptRequest"]
    H["LinkPressBridge<br/>+ long_press.js"]
  end
  subgraph Flt["Filter"]
    I["FilterLists<br/>two engines, background parse"]
    J["FilterEngine<br/>token bucket + cosmetic index"]
  end
  subgraph Store["Data"]
    K["BrowserStore<br/>SharedPreferences JSON"]
    L["SettingsRepository"]
  end
  A --> D
  B --> D
  C --> D
  D --> F
  F --> G
  G --> I
  I --> J
  H --> E
  E --> C
  D --> K
  D --> L
```

| Package | Responsibility |
| --- | --- |
| `dev.browse.browser` | `MainActivity`, `IncognitoActivity`, `BrowSeApp` — process setup, WebView data directory, window chrome |
| `dev.browse.browser.ui` | Screens, `BrowserController`, address normaliser, shared M3 building blocks |
| `dev.browse.browser.ui.theme` | Palette, window/navigation-bar chrome, expressive tokens (`Emphasized`, `ElevationLevels`, `ExpressiveMotion`) |
| `dev.browse.browser.web` | WebView factory, clients, document-start scripts, download handling, locale override |
| `dev.browse.browser.filter` | Filter-list parser, URL matcher, cosmetic index |
| `dev.browse.browser.data` | Settings snapshot, JSON persistence, models, search engines |

### Threading rules

- **Main thread** owns every WebView and every piece of Compose state. WebView callbacks
  already arrive there, so no hand-off is needed for navigation updates.
- **`Dispatchers.Default`** parses the filter lists once per process; until it finishes
  every request is allowed, so a slow device never shows a blank page because of its
  ad blocker.
- **`Dispatchers.IO`** writes tab previews and reads downloaded files.
- **The JS bridge** hops back to the main thread with a `Handler` before touching state:
  `@JavascriptInterface` methods run on the engine's Java-bridge thread.

### Address input

`AddressInput.normalize` is a pure function (and unit-tested): it trims, rejects blank
input, upgrades bare hosts to `https://`, recognises `localhost`/IP literals/`file://`,
and falls back to the configured search engine for anything that cannot be a host — the
same rule Chrome uses.

### Search and dismiss behaviour

The address field is an omnibox, so it has to *end* as clearly as it starts:

- Tapping it widens the container, selects the whole URL and raises the keyboard.
- The **✕** button closes the search: it discards the draft, releases focus and the
  container collapses back to the page's address.
- Tapping the page, the start page or the bottom app bar closes it too. Compose cannot
  see a touch that the WebView consumes, so the WebView reports its `ACTION_DOWN` on the
  controller's `pageTouch` flow and the chrome drops focus from there.
- The same applies to the start page's own search field: tapping anywhere else on the
  start page closes it.

<details>
<summary>Why a flow instead of a plain callback</summary>

The page touch originates in a native view that outlives recomposition, while the focus
manager belongs to whichever composition is current. A one-shot signal on the controller
keeps the two decoupled — the WebView does not hold a reference to a composition, and a
recomposition (theme change, tab switch) never leaves a stale listener behind.

</details>

---

## The privacy pipeline

Two engines, both built from bundled lists, both consulted per subresource:

| Engine | Lists |
| --- | --- |
| Ads | EasyList, uBlock filters |
| Trackers | EasyPrivacy, uBlock badware |

```mermaid
flowchart LR
  R["Subresource request"] --> M{"Main frame?"}
  M -- yes --> OK["Allowed"]
  M -- no --> S{"Lists parsed yet?"}
  S -- no --> OK
  S -- yes --> T["Token-index lookup<br/>one literal per rule"]
  T --> V{"Rule matches?"}
  V -- no --> OK
  V -- yes --> X["Blocked"]
```

- **Token bucket matching.** Every network rule is filed under one long literal that must
  occur in any URL it could match, so a request only verifies the handful of rules whose
  token appears in it. Rules without such a token (regexes, very short patterns) live in
  a small generic bucket that is always checked.
- **Exceptions beat blocks**, except for `$important` blocks — uBO semantics.
- **Main documents are never blocked.** A site's own HTML is not an ad, and blocking it
  would leave the user staring at an empty page.
- **Cosmetic filtering** turns element-hiding selectors into CSS scoped to the page, so
  leftover ad frames collapse instead of showing as blank boxes.
- **Do Not Track and Global Privacy Control** are injected at document start as advisory
  signals. They describe the user's choice truthfully instead of masking anything.
- **HTTPS first:** typed hosts default to `https://`; `httpsOnly` upgrades rather than
  downgrades wherever the address normaliser is involved.

---

## Build and run

### Requirements

| Tool | Version |
| --- | --- |
| JDK | 21 — `gradle.properties` pins `org.gradle.java.home`; point it at your own JDK 21 install |
| Android SDK | platform 36 and matching build-tools |
| Gradle | wrapper (8.13) — no local install needed |
| Kotlin / AGP | 2.3.21 / 8.13.2 |
| min / target SDK | 28 / 36 |

### Build

```bash
git clone https://github.com/grivia0/BrowSe.git
cd BrowSe
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk` (the debug build uses the
`dev.browse.browser.debug` application id, so it can sit next to a release install):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Once dependencies are synced, the debug build and the tests run offline:

```bash
./gradlew --offline :app:assembleDebug :app:testDebugUnitTest
```

### Release build

```bash
./gradlew :app:assembleRelease
```

The result is `app/build/outputs/apk/release/app-release.apk`, about **4.2 MB**. That size is
R8's doing: unshrunk, `material-icons-extended` puts every Material icon in the dex and the
APK lands at 47 MB. Of the 4.2 MB that remain, the four bundled filter lists are ~1.3 MB
compressed and the dex is ~2.5 MB. The first release build needs network access once for
`compose-group-mapping`; after that it works offline like the debug build.

### Signing

Release APKs are signed with the project's own key — `CN=BrowSe, OU=Android Release` — a
4096-bit RSA certificate valid until 2056. The keystore is **not** in this repository: Gradle
reads `keystore.properties` from the repository root, which is untracked (`.gitignore` also
covers `*.jks`, `*.keystore` and `*.p12`).

```properties
storeFile=/path/to/browse-release.jks   # resolved against the repo root; absolute is fine
storePassword=…
keyAlias=browse
keyPassword=…                           # a PKCS12 store needs this to equal storePassword
```

To sign as yourself, generate a key and copy the template:

```bash
keytool -genkeypair -v -keystore ~/keystores/browse-release.jks \
  -storetype PKCS12 -alias browse -keyalg RSA -keysize 4096 -validity 10950
cp keystore.properties.example keystore.properties   # then edit path and passwords
```

Without `keystore.properties` the release build falls back to the debug key, so a fresh clone
still produces an installable APK — Gradle warns when that happens, because a debug-signed
artefact should never end up in a release upload. To check a download:

```bash
apksigner verify --print-certs BrowSe-1.0.0.apk
```

One rule outranks the rest: **never change the key once a build is out.** Android only installs
an update whose signature matches, so a new key means every existing user has to uninstall
first. Keep the keystore and its passwords backed up together.

Ready-made builds are attached to [Releases](https://github.com/grivia0/BrowSe/releases); the
notes for a given version live in [`docs/releases/`](docs/releases/).

---

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

Pure-JVM JUnit 4 tests — no Robolectric, no device required:

| Test | Covers |
| --- | --- |
| `AddressInputTest` | Hosts get `https://`, scheme upgrades, dot-only input searched, internal schemes pass through, blank input loads nothing |
| `FilterEngineTest` | Anchors, exceptions vs. `$important`, third-party and `$domain` options (incl. negated), resource types, wildcards and regexes, malformed lines, token lookup in query strings |
| `CosmeticFilterTest` | Generic selectors, negation and global exceptions, scriptlets skipped, real EasyList/EasyPrivacy entries |
| `BrowserLocaleTest` | Language-tag resolution for `Accept-Language` |
| `DocumentUrlTrackerTest` | Which document a subresource is attributed to |
| `FingerprintProfileTest` | Seed determinism and UA / client-hint consistency |
| `VaultCodecTest` | Export envelope round-trip, wrong passphrase rejected, Chrome/Bitwarden/Firefox JSON and CSV parsing, merge by site+username |
| `TabCodecTest` | Persisted tab schema: the desktop-site flag survives a round trip, a record written before it existed reads as mobile, an unreadable row costs one tab instead of the list |

---

## Project layout

```text
BrowSe/
├── app/
│   └── src/
│       ├── main/
│       │   ├── assets/                  filter lists, fingerprint.js, privacy.js, long_press.js
│       │   ├── java/dev/browse/browser/
│       │   │   ├── MainActivity.kt      tabbed browser (plus IncognitoActivity, WebAppActivity)
│       │   │   ├── data/                settings, JSON store, models, search engines
│       │   │   │   └── vault/           password store, export envelope, import parsers
│       │   │   ├── filter/              list parser, matcher, cosmetic index
│       │   │   ├── ui/                  Compose screens, BrowserController, shared M3 blocks
│       │   │   │   └── theme/           palette, window chrome, expressive tokens
│       │   │   └── web/                 WebView factory, clients, bridges, downloads, locale
│       │   └── res/                     launcher artwork, themes
│       └── test/                        JVM unit tests
├── LICENSE                               MIT licence
├── docs/readme/                          README artwork
├── docs/releases/                        release notes, one file per version
└── gradle/, build.gradle.kts            toolchain and module config
```

Launcher icons are checked in as generated PNGs (`res/mipmap-*`), so building needs no image
tooling.

---

## Settings reference

| Group | Settings |
| --- | --- |
| **General** | Search engine (Google, DuckDuckGo, Startpage, Brave, Bing, Ecosia), restore tabs on launch, show full URL, site language |
| **Appearance** | Theme (system / light / dark), dynamic colour, start-page style, greeting name, shortcuts and frequently-visited toggles, custom shortcuts |
| **Privacy & security** | Block ads, block trackers, cosmetic filtering, block third-party cookies, HTTPS only, Do Not Track, safe browsing, passwords (encrypted vault with import/export), JavaScript |
| **Fingerprint** | Off / random / custom, device profile, seed, and per-surface toggles for canvas, audio, WebGL and screen |
| **Data** | Save browsing data, clear on exit, clear history, clear bookmarks |

Defaults lean private — blocking, HTTPS and Do Not Track are on, third-party cookies are
off — while staying compatible with ordinary sites.

---

## Known limits and roadmap

- **Filter lists are bundled snapshots.** They are parsed at startup; there is no in-app
  updater yet, so refreshing them means shipping a new APK.
- **Fingerprint spoofing is best-effort.** It keeps the obvious surfaces consistent
  (UA, client hints, screen, DPR, WebGL, canvas, audio); it is not a hardened
  anti-detect browser and does not try to defeat every statistical heuristic.
- **No sync, extensions, reader mode or PDF export.** The goal is a small browser that
  is fully understandable, not a Chromium feature clone.
- **The vault has no autofill yet.** Copying from the list is the way in; filling login forms
  automatically needs a page-side script and a per-origin match, which is the next step.
- **The vault opens with the app.** It is encrypted against extraction from the device, not
  against someone using the unlocked phone: there is no master passphrase or biometric gate.
  The flip side of a keystore-held key is that a keystore reset — a factory reset, or restoring
  the file onto a device that never had the key — makes an existing vault file unreadable, so
  keep an encrypted export somewhere safe.
- **Add to home screen depends on the launcher.** Pinned shortcuts are a platform facility a
  few launchers omit; BrowSe reports that instead of failing silently. A pinned web app shares
  the browser's cookies and history by design — it is the same session, not a second one.
- **The desktop-site choice is remembered per tab, not per site.** A tab comes back in the mode
  it was left in, but a new tab on the same host starts on the mobile site; per-host memory is
  on the list.
- **UI is verified by build and manual QA.** There are no instrumented tests yet.

Planned next: filter-list refresh, find-in-page, password autofill, and instrumented Compose
tests for the tab model.

---

## License

BrowSe is released under the [MIT License](LICENSE) — use it, fork it, ship it.

The bundled filter lists keep their own licences: EasyList and EasyPrivacy are dual-licensed
under GPLv3 and CC BY-SA 3.0, and the uBlock Origin lists are GPLv3. They are shipped as
unmodified snapshots in `app/src/main/assets/filters/`.

---

<div align="center">
<sub>Built with Kotlin, Jetpack Compose and Material 3 Expressive. Filter lists © the
EasyList and uBlock Origin contributors, used under their respective licences.</sub>
</div>
