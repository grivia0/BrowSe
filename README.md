<div align="center">
  <img src="docs/readme/hero.svg" alt="BrowSe — a Material 3 Expressive browser for Android" width="100%" />
</div>

<div align="center">

[![Android 9+](https://img.shields.io/badge/Android-9%2B%20%C2%B7%20API%2028-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose BOM](https://img.shields.io/badge/Compose%20BOM-2025.12.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Material%203-Expressive-16637A?style=flat-square)](https://m3.material.io)
[![Gradle](https://img.shields.io/badge/Gradle%208.13%20%C2%B7%20AGP%208.13.2-02303A?style=flat-square&logo=gradle&logoColor=white)](https://developer.android.com/build)
[![Unit tests](https://img.shields.io/badge/tests-146%20JVM%20%C2%B7%2012%20instrumented-25A162?style=flat-square&logo=junit5&logoColor=white)](#tests)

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

- **No engine fork, no bundled Chromium.** 61 Kotlin files, about 12,900 lines, one Gradle
  module, and no runtime dependencies beyond AndroidX.
- **Chromium-grade privacy plumbing, hand-built.** Filter lists are parsed into a
  token-indexed matcher and can be refreshed in place, cosmetic rules become injected CSS,
  and the identity WebView presents to sites is configurable.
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

<strong>Long-press actions</strong>

Hold a link: open here, open in a new tab, open in incognito, copy, share. Hold an image:
open in a new tab, download, copy the picture, share it, copy its address, or reverse-search
it — plus the link rows when the picture is wrapped in one. Inline `data:` and `blob:` images
can be copied and shared too: the bytes are decoded on the device, so a picture with no
address still leaves the page, and the rows that would need one are left out.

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
imports read Chrome, Bitwarden and Firefox JSON or CSV. Filling, submitting and saving are three
separate opt-ins, a login is only offered on the host it was saved for, the fill bar follows its
form on and off the page, and the vault can sit behind your screen lock.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Find in page</strong>

A search pill under the address bar with a live `3/12` counter, previous/next stepping and
IME search. The query survives navigation and is re-applied to the new document; Back closes
the bar before it navigates.

</td>
<td width="50%" valign="top">

<strong>Filter lists that can be refreshed</strong>

Settings → Filter lists downloads today's EasyList, EasyPrivacy and uBlock lists: each one is
validated, swapped in atomically, and reverts to the bundled snapshot if the fetch or the
rebuild fails. Refresh by hand, or switch on the weekly schedule — the only request the app
ever makes on its own, and off until you ask for it.

</td>
</tr>
<tr>
<td width="50%" valign="top">

<strong>Desktop site, remembered per site</strong>

"Request desktop site" is stored with the tab *and* with the host, so the next visit is
requested as the desktop site from its first byte instead of being corrected after the mobile
layout has painted. Switching back to mobile forgets the site.

</td>
<td width="50%" valign="top">

<strong>Video that goes full screen</strong>

HTML5 fullscreen hands the player the window: the video covers the chrome, the system bars step
aside and the screen stays awake — in the mobile layout and the desktop one alike.

</td>
</tr>
</table>

---

## Screens

| Surface | What it does |
| --- | --- |
| **Browser** | Address/search container, reload-or-stop and overflow actions in the top bar; back, forward, start page, bookmark star and the tab counter in the bottom app bar. |
| **Start page** | Time-aware greeting with your name and the date, search field, shortcut grid whose tiles carry a colour derived from the site's name, and most-visited rows that are one tap each — on one of three gradients (`Aurora`, `Midnight`, `Plain`). |
| **Tab switcher** | `ListItem` rows with live previews, group chips, per-tab options and a new-tab FAB. |
| **Overflow menu** | New tab / incognito, library entries, find in page, desktop-or-mobile toggle, add to home screen, share, settings and close tab — grouped by dividers, destructive item in the `error` role. |
| **Find bar** | A search pill under the address bar: live match counter, previous/next, IME search, Back to close. |
| **Link sheet** | Modal sheet raised by a long press on a link, with the target's label as the title. |
| **Image sheet** | Modal sheet raised by a long press on an image: open in a new tab, download, copy, share, copy address, Lens — and the link's own actions when the picture is a link. |
| **Password fill bar** | Slides in above the bottom bar when the vault has a login for the page's origin; one tap fills, several open a picker, and it leaves with the form — on a single-page site too. With *sign in after filling* on, the button reads `Fill & sign in` and presses the site's own button. |
| **Settings** | M3 preference lists: general, appearance, shortcuts, privacy & security, fingerprint, data. |
| **Passwords** | Searchable vault list with reveal and copy per row, an add/edit dialog, and import/export in the app bar. |
| **Filter lists** | Dialog with the compiled counts, where the rules came from, and refresh / restore-bundled actions. |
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
| Image actions | The same `ModalBottomSheet` as links — one container, two row sets |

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
    C["LinkMenuSheet · ImageMenuSheet<br/>FindBar · FillPasswordBar · SavePasswordBar<br/>VaultUnlockGate"]
  end
  subgraph Ctrl["BrowserController"]
    D["tab model + WebView cache"]
    E["pageTouch · linkTarget · imageTarget<br/>fillOffer · saveOffer · find signals"]
  end
  subgraph WebLayer["Web layer"]
    F["BrowseWebView<br/>one WebView per tab"]
    G["BrowseClient<br/>shouldInterceptRequest"]
    H["LinkPressBridge<br/>long_press.js"]
    H2["AutofillBridge<br/>autofill.js"]
    M["ImageTransfer<br/>network fetch · data: decode<br/>cache + FileProvider"]
    V["FullscreenVideo<br/>HTML5 fullscreen host"]
  end
  subgraph Flt["Filter"]
    I["FilterLists<br/>two engines, background parse"]
    J["FilterEngine<br/>token bucket + cosmetic index"]
    N["FilterListStore<br/>downloaded lists + meta"]
    O["FilterRefreshSchedule<br/>weekly WorkManager job"]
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
  I --> N
  O --> I
  H --> E
  H2 --> E
  E --> C
  D --> M
  D --> K
  D --> L
```

| Package | Responsibility |
| --- | --- |
| `dev.browse.browser` | `MainActivity`, `IncognitoActivity`, `BrowSeApp` — process setup, WebView data directory, window chrome |
| `dev.browse.browser.ui` | Screens, `BrowserController`, address normaliser, shared M3 building blocks |
| `dev.browse.browser.ui.theme` | Palette, window/navigation-bar chrome, expressive tokens (`Emphasized`, `ElevationLevels`, `ExpressiveMotion`) |
| `dev.browse.browser.web` | WebView factory, clients, document-start scripts, the link/autofill bridges, the native user-agent identity, the fullscreen video host, image transfer, download handling, locale override |
| `dev.browse.browser.filter` | Filter-list parser (network and element-hiding exceptions), URL matcher, cosmetic index, downloaded-list store, weekly refresh job |
| `dev.browse.browser.data` | Settings snapshot, JSON persistence, models, search engines |

### Threading rules

- **Main thread** owns every WebView and every piece of Compose state. WebView callbacks
  already arrive there, so no hand-off is needed for navigation updates.
- **`Dispatchers.Default`** parses the filter lists once per process; until it finishes
  every request is allowed, so a slow device never shows a blank page because of its
  ad blocker.
- **`Dispatchers.IO`** writes tab previews, streams filter-list refreshes, and fetches the bytes
  behind "Copy image" and "Share image".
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

Two engines, both built from the bundled lists — or from downloaded copies once you refresh them
— and both consulted per subresource:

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
  leftover ad frames collapse instead of showing as blank boxes. `$generichide`, `$elemhide` and
  `$specifichide` exceptions are honoured: a site that asks not to be touched keeps its own
  menus instead of losing them to a generic `.something` selector — YouTube does exactly that,
  which is why its dropdowns used to vanish.
- **Do Not Track and Global Privacy Control** are injected at document start as advisory
  signals. They describe the user's choice truthfully instead of masking anything.
- **HTTPS first:** typed hosts default to `https://`; `httpsOnly` upgrades rather than
  downgrades wherever the address normaliser is involved.
- **Refreshed lists are validated before they are used.** A download has to be large enough and
  has to start like a filter list, and it is renamed into place only after it is complete — a
  captive portal's error page can never be parsed into "no rules". Each list falls back to the
  bundled copy on its own, so one bad download costs one list.

### Autofill, saving, and why they are shaped that way

The vault is the only place in the app where secrets travel, so each direction is explicit and
checked twice:

| Step | Direction | What crosses |
| --- | --- | --- |
| Page reports a login form, a focused password box, or its form leaving | page → app | one boolean, no values |
| App looks up matching credentials | in-process | nothing; the origin rule is `LoginOrigin` |
| You tap **Fill** (or **Fill & sign in**) | app → page | the single entry you picked, as a string literal |
| Page reports the login it just submitted | page → app | that username and password, capped at 1 KB |
| You tap **Save** or **Never** | app → vault | the entry, or the host on the never list |

The origin is re-checked at the moment of filling, because a redirect between the offer and the
tap could have moved the tab somewhere else. Filling is an evaluated script, not a
`@JavascriptInterface` method, so a page cannot call it with arguments of its choosing.

The bar follows the page rather than a moment in it. `autofill.js` keeps a live count of usable,
*visible* password boxes for the life of the document — a hidden modal, a template or a honeypot
does not count — and reports when the form appears and when it goes. That is what lets the bar
disappear on a single-page site that swaps its login view for a dashboard without ever navigating,
and the controller asks the page again on every tab switch and page load, which is what brings the
bar back to a sign-in page the user returns to. The save prompt is filed per tab for the same
reason in reverse: a login redirects, and the question has to outlive the navigation that proved
it worked.

A fill also has to look like typing, not just change the DOM. The value is written through the
prototype's setter and then announced with the events a person produces — an `input` event that is
an `InputEvent` (`inputType: 'insertText'`, the value as `data`), a `keydown`/`keyup` pair, and
`change` — after which the field is focused and blurred. That is what makes a framework-driven
login submit: React and Vue keep the value in their own state and post *that*, so a silent write
had the site posting an empty string, and a form that validates on blur never enabled its button.

Pressing the site's own control is a third opt-in, off by default. When it is on, the fill ends
with a click on the form's submit control — the form's only one, or the one whose label reads like
a sign-in, and `requestSubmit()` when several are ambiguous — so the site's own validation,
framework handler and `submit` event all run. Nothing is pressed when the setting is off, which is
still the default.

Saving is the one path that carries values *out* of a page, so it is fenced in: off by default,
`https` only (a password typed into a page in the clear is already exposed, and keeping it would
make BrowSe the place it leaked from), skipped when the vault already holds that login with the
same password — which is what stops a fill-then-submit from asking on every sign-in — and silent
for a host you answered **Never** for. The rules are pure and unit-tested (`SaveProposalTest`).

Opening the vault can require the device's own unlock (`VaultLock`, also unit-tested): the
biometric prompt where the phone has a sensor and a screen lock, the keyguard's credential screen
otherwise, and nothing at all when the device has no screen lock to ask for.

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

The result is `app/build/outputs/apk/release/app-release.apk`, about **4.5 MB**. That size is
R8's doing: unshrunk, `material-icons-extended` puts every Material icon in the dex and the
APK lands at 47 MB. Of the 4.5 MB that remain, the four bundled filter lists are ~1.3 MB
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
| `CosmeticFilterTest` | Generic selectors, negation and global exceptions, `$generichide` / `$elemhide` / `$specifichide` element-hiding exceptions (including the real `@@\|\|www.youtube.com^$generichide`), scriptlets skipped, real EasyList/EasyPrivacy entries |
| `BrowserLocaleTest` | Language-tag resolution for `Accept-Language` |
| `DocumentUrlTrackerTest` | Which document a subresource is attributed to |
| `FingerprintProfileTest` | Seed determinism and UA / client-hint consistency |
| `VaultCodecTest` | Export envelope round-trip, wrong passphrase rejected, Chrome/Bitwarden/Firefox JSON and CSV parsing, merge by site+username |
| `TabCodecTest` | Persisted tab schema: the desktop-site flag survives a round trip, a record written before it existed reads as mobile, an unreadable row costs one tab instead of the list |
| `LoginOriginTest` | Autofill scope: apex/subdomain matching in one direction only, `www` equivalence, no downgrade to `http`, bare hosts read as `https`, unsupported schemes rejected |
| `FilterListStoreTest` | Which copy of a list is read, atomic replacement, short bodies and HTML error pages refused, interrupted `.part` downloads ignored, corrupt metadata tolerated, `clear()` back to bundled |
| `DesktopSitesTest` | Per-site desktop memory: the host of a URL (lower-case, no `www`), only the desktop choice stored so an unlisted host inherits, most-recent-first and bounded, a damaged preference reads as empty |
| `NativeUserAgentTest` | WebView's own identity parsed back out of its user agent — the full and the reduced Android 10+ forms, desktop recognised as not mobile, Chromium-shaped brands, non-browser strings rejected |
| `SaveProposalTest` | When the save prompt is worth showing: the opt-in, `https` only, no duplicate of a stored pair, `Never` per host, username-less logins, a changed password marked as an update |
| `SaveOffersTest` | Where a save prompt waits: filed per tab so a post-login redirect cannot dismiss it, one question per tab, and dropped only by an answer, a dismissal or a closed tab |
| `AppSettingsTest` | The fill-and-sign-in opt-in needs both switches — turning filling off disarms the press |
| `VaultLockTest` | Which unlock the gate can ask for: off, biometric on a secured device, screen-lock fallback, and no screen lock meaning no gate |
| `DataUrlTest` | Inline images decoded: base64 (flag case-insensitive) and percent-encoded payloads, raw binary bytes, a missing type, the size cap, malformed and empty input, extensions for the common types |
| `ImageSourceTest` | Which image `src` values the sheet accepts: http(s) and `data:` fetchable, `blob:` recognised but not fetchable, `file:`/`javascript:`/fragments/authority-less URLs refused, whitespace trimmed |

### Instrumented tests

The UI and the WebView-backed tab model need a device:

```bash
./gradlew :app:connectedDebugAndroidTest
```

| Test | Covers |
| --- | --- |
| `TabSwitcherScreenTest` | Tabs counted and listed, addresses shown as hosts, tapping a card selects that tab, start-page tabs named as such, close/new-tab wired to the right ids |
| `BrowserControllerTabTest` | New tabs counted and activated, selection keeps each tab's address, closing the last tab leaves a start page, and the desktop-site flag is written with the tab and restored from it |
| `FillPasswordBarTest` | One login fills straight away, several open the picker, dismissing fills nothing |
| `SavePasswordBarTest` | The save prompt names the site and the username, Save and Never are separate answers, an update says it replaces the stored password, dismissing decides nothing |

---

## Project layout

```text
BrowSe/
├── app/
│   └── src/
│       ├── main/
│       │   ├── assets/                  filter lists, fingerprint.js, privacy.js, long_press.js, autofill.js
│       │   ├── java/dev/browse/browser/
│       │   │   ├── MainActivity.kt      tabbed browser (plus IncognitoActivity, WebAppActivity)
│       │   │   ├── data/                settings, JSON store, models, search engines
│       │   │   │   └── vault/           password store, export envelope, import parsers, origin rule
│       │   │   ├── filter/              list parser, matcher, cosmetic index, refresh store, weekly job
│       │   │   ├── ui/                  Compose screens, BrowserController, shared M3 blocks
│       │   │   │   └── theme/           palette, window chrome, expressive tokens
│       │   │   └── web/                 WebView factory, clients, bridges, image transfer, downloads
│       │   └── res/                     launcher artwork, themes, FileProvider paths
│       ├── test/                        JVM unit tests
│       └── androidTest/                 instrumented Compose and tab-model tests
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
| **Privacy & security** | Block ads, block trackers, cosmetic filtering, block third-party cookies, HTTPS only, Do Not Track, safe browsing, passwords (encrypted vault with import/export), fill saved passwords, sign in after filling, offer to save passwords, unlock with your screen lock, filter lists (refresh / restore bundled / weekly schedule), JavaScript |
| **Fingerprint** | Off / random / custom, device profile, seed, and per-surface toggles for canvas, audio, WebGL and screen |
| **Data** | Save browsing data, clear on exit, clear history, clear bookmarks |

Defaults lean private — blocking, HTTPS and Do Not Track are on, third-party cookies are
off — while staying compatible with ordinary sites.

---

## Known limits and roadmap

- **The weekly refresh is the app's only unprompted request.** It is off until you turn it on,
  waits for a network, and downloads the same four lists the manual refresh does — handing them
  through the same validation. Turning the switch off cancels the job.
- **Fingerprint spoofing is best-effort.** It keeps the obvious surfaces consistent
  (UA, client hints, screen, DPR, WebGL, canvas, audio); it is not a hardened
  anti-detect browser and does not try to defeat every statistical heuristic.
- **Switching back to mobile now rewrites the client hints.** `setUserAgentMetadata` has no
  "unset", so BrowSe rebuilds the mobile identity from WebView's own user agent instead of
  leaving the desktop hints installed. The model in those hints comes from the UA token, which
  Android truncates to `K` on recent versions — consistent with the UA, not byte-identical to
  Chromium's private defaults.
- **No sync, extensions, reader mode or PDF export.** The goal is a small browser that
  is fully understandable, not a Chromium feature clone.
- **The save prompt is a heuristic.** It fires on a form submit, or on a press of a submit
  control for the login forms that post through script, and only on `https`. A site that submits
  through an unusual control can go unnoticed, and nothing is ever saved without your answer.
  Adding or changing a login by hand is still in Settings → Passwords.
- **The vault gate is the device's own screen lock.** BrowSe asks the platform to confirm it is
  you — fingerprint or face where there is a sensor, the PIN or pattern behind it otherwise — and
  composes nothing until that succeeds. It is not a second passphrase: whoever knows the phone's
  PIN can open the vault, exactly as they can unlock the phone. The keystore caveat holds too: a
  factory reset, or restoring the vault file onto a device that never had the key, makes it
  unreadable, so keep an encrypted export somewhere safe.
- **Add to home screen depends on the launcher.** Pinned shortcuts are a platform facility a
  few launchers omit; BrowSe reports that instead of failing silently. A pinned web app shares
  the browser's cookies and history by design — it is the same session, not a second one.
- **Desktop-site memory stores only the desktop choice.** A host you switched back to mobile is
  forgotten rather than remembered as mobile, so following a link from a remembered site to a
  fresh one keeps the tab's current mode instead of guessing. A server-side redirect to another
  host still gets one extra request, because the document was already asked for under the old
  identity.
- **Inline images are capped, not unlimited.** A `blob:` is read by the page into a `data:` URL
  before it is reported, and both that read and the decode on this side stop at 12 MiB (the URL
  itself at 17M characters) — a huge inline image still opens the sheet, just without bytes to
  copy or share. Only http(s) images can be opened in a tab, downloaded, addressed or sent to
  Lens; an inline picture has no address for those.
- **Autofill fills; signing in is one more switch.** *Sign in after filling* presses the site's own
  submit control once the form is filled — off by default, and never on a form whose buttons it
  cannot tell apart (a "Register" next to a "Log in" makes it fall back to the form's default
  submit). With the switch off, pressing that button is yours, as before.
- **A save prompt belongs to its tab.** It survives the redirect that follows a login, and it stays
  in that tab until you answer it: Save, Never, or the ✕. Closing the tab or turning the setting off
  drops it.
- **The fill bar follows the form, not the URL.** A password box the page hides — a modal nobody
  opened, a template — does not count as a login form, so a site that keeps one in its markup does
  not keep the bar on screen. A form that becomes visible without being re-inserted (a style change)
  is noticed when its field is focused.
- **Full-screen video covers HTML5 fullscreen.** A site that installs its own player overlay keeps
  whatever it draws.
- **Instrumented tests run on hardware.** `connectedDebugAndroidTest` covers the tab model, the
  tab switcher and both password bars; the rest of the UI is verified by build and manual QA.

Planned next (1.2.4): incognito closing itself when its last tab is closed, and nested panels —
Settings → Passwords — stepping back one level instead of returning straight to the page.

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
