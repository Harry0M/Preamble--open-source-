---
name: preamble-inspired-ui
description: Design and build calm, tactile, minimalist mobile or app UIs inspired by the Preamble application — covering a disciplined 60-30-10 color intelligence system (user-customizable or full auto Material dynamic color), standard Material semantic indicators (profit green, loss red, warning red), centered bare-icon Home top bars without circular backgrounds, edge-to-edge scrolling, split floating bottom navigation, borderless semantic lists, morphing expressive shapes, wave progress, editorial AI chat, and micro-celebrations. Intentionally excludes Preamble's onboarding screen UI. Use when creating, redesigning, or reviewing screens and components inspired by Preamble's visual language and interaction feel.
---

# Preamble-Inspired UI System

Build interfaces that feel **calm, flat, tactile, and alive**: a disciplined 60-30-10 palette where color carries semantic meaning, surfaces rely on subtle tonal contrast instead of heavy shadows, and primary controls respond with spring physics and morphing geometry.

> **Scope note:** This skill draws from Preamble's core app surfaces (Home, Calendar, Social Hub/Friends/Circles, Planning, AI Chat, Focus Timer, Activity Center, Settings, Sheets, and Celebrations). **Preamble's onboarding screen UI is intentionally excluded** — do not copy or model onboarding layouts from it.

For Compose-specific Material 3 Expressive indicator details already in this repo, pair with [material3-expressive-guidelines](../material3-expressive-guidelines/SKILL.md).

---

## 1. Visual Principles

1. **60-30-10 color discipline.** Keep the canvas calm and uncluttered: **60% dominant** neutral base (`background` / `surface`), **30% less dominant** tonal structure (`surfaceVariant`, `secondaryContainer`, `outline`), and **10% least dominant** single accent (`primary`, `primaryContainer`, `LocalAccentColor`). Avoid rainbow multi-hue sprawl across routine cards, top bars, or settings rows.
2. **Flat tonal elevation.** Navigation bars, capsules, chips, and sheets use `tonalElevation = 0.dp` and `shadowElevation = 0.dp`. Separate layers through surface tint contrast (`background` vs `surfaceVariant` vs `surfaceContainerHigh`), not drop shadows.
3. **Borderless density over heavy cards.** Sit list items directly on the screen background with generous vertical rhythm. Use soft rounded tonal anchors on the left (or bare icons in the Home top bar) instead of boxing every row in a bordered card.
4. **Bare Home header, pill-first navigation chrome.** On the **Home screen**, center the app name with clean left/right options **without any circular background**. Use full pills (`50%` radius / `999.dp`) for bottom navigation, composers, chips, banners, and primary CTAs; structural containers use generous corners (`12.dp`–`24.dp`).
5. **Alive but restrained motion.** Use bouncy springs for touch feedback and state reveals, gentle continuous motion only for active progress/timers, and one-shot morphs on appearance.
6. **Warm, human copy.** Support time-aware greetings, calm smart empty states, concise rotating motivational hints, and opt-in micro-delight (haptics, confetti, subtle sound).

---

## 2. Color Intelligence & Adaptive Theme (60-30-10 System)

Do **not** scatter dozens of unrelated pastel or rainbow hex colors across a screen. Derive every decorative surface, icon well, chip, and highlight from one **60-30-10** palette, reserving extra hues strictly for standard Material semantic status indicators.

### The 60-30-10 Allocation

| Share | Role | Material Theme Tokens | Monochrome Default (Light / Dark / AMOLED) | Where It Goes |
| :--- | :--- | :--- | :--- | :--- |
| **60%** | **Dominant** (canvas & breathing room) | `background`, `surface` | `#FFFFFF` / `#121212` / `#000000` | Root scaffold, scrolling list canvas, sheets, top bar backdrop |
| **30%** | **Less dominant** (structure & grouping) | `surfaceVariant`, `surfaceContainerHigh`, `secondaryContainer`, `onSurfaceVariant`, `outline` | `#EDEDED`–`#CCCCCC` / `#2C2C2C`–`#444444` / `#0D0D0D`–`#1A1A1A` | Nav capsule, cards/quadrants, composer pill, neutral icon wells, dividers, secondary text |
| **10%** | **Least dominant** (accent & focus) | `primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer`, `LocalAccentColor` | `#000000` (`#E0E0E0`) / `#FFFFFF` (`#333333`) / `#FFFFFF` (`#1A1A1A`) | Primary CTA, active nav pill, key progress stroke, active toggle, selected state, today marker |

Always support `SYSTEM` follow-mode alongside explicit `LIGHT`, `DARK`, and `AMOLED` (`#000000`) base modes.

### User Color Control & Complete Auto Material Color

Every themed app using this system must offer both modes cleanly in Appearance/Theme settings:

1. **Manual / Custom Color Mode:** Let the user pick their own colors for the **60-30-10** roles (base mode `Light` / `Dark` / `AMOLED` for 60%–30%, plus custom hue slider or curated single-hue/pale preset for the 10% accent). Allow overriding dominant/secondary tones too when the user wants full manual control.
2. **Complete Auto Material Color Mode (`materialYou`):** Provide a single toggle that switches the entire 60-30-10 palette automatically to the OS wallpaper-derived Material color scheme (`dynamicLightColorScheme` / `dynamicDarkColorScheme` on Android 12+), clearing manual overrides. Fall back cleanly to the user's custom/monochrome scheme on older OS versions or non-Android platforms.

### Reserved Material Semantic Status Indicators

Keep critical meaning indicators **outside** the decorative 60-30-10 accent budget so they stay unmistakable in every theme (manual or auto Material):

| Meaning | Color Role | Standard Material Guidance |
| :--- | :--- | :--- |
| **Profit / Gain / Positive / Success** | Green | Standard Material positive green (e.g., `#2E7D32` Light / `#81C784` Dark) with subtle tonal container tint |
| **Loss / Negative / Error / Destructive** | Red | Standard Material `error` (`#D32F2F` Light / `#EF5350` Dark) / `errorContainer` |
| **Warning / Alert / Overdue** | Red | Standard Material `error` / `errorContainer` (differentiate softer vs urgent warnings via subtle container alpha, e.g., `0.12` vs `0.25`, instead of adding extra hues) |

Do **not** use these semantic green/red colors for decorative cards, unrelated category icons, or routine top-bar buttons. Keep decorative rows, settings icon wells, and info tags inside the 60-30-10 tonal system.

### Pale-Color Luminance & Contrast Guards

- **Pale accent rule:** If a user-selected 10% accent has `luminance > 0.70` in Light mode, darken `primary` (`lerp(color, Black, 0.55)`) for crisp text/icon contrast while keeping the original pale hue on `primaryContainer` and `LocalAccentColor`.
- **Foreground selection:** Pick `#000000` on backgrounds with `luminance > 0.50`, else `#FFFFFF`.
- **Guaranteed visible accent:** Expose a composition-local / token (`LocalAccentColor`) that uses `primaryContainer` for pale themes, `primary` when luminance is in `0.05..0.90`, `tertiary` next, and `#6750A4` as neutral fallback.
- **Readable theme text guard:** Composite translucent colors onto their surface and require `|bgLuminance - fgLuminance| >= 0.32`; otherwise snap text to pure `#000000` or `#FFFFFF`.

### Optional Quick-Pick Accent Swatches (10% Role Only)
If offering presets alongside the custom color picker and Auto Material toggle, keep the list compact and single-hue (e.g., neutral monochrome default or subtle pale presets: Sand `#F5EBE0`, Sage `#E8EDDF`, Rose `#FCE4E4`, Lilac `#E4E6F1`, Butter `#FFF3C4`, Sky `#D6EAF8`). Never assign a different hard-coded hue to every row, tab, or settings category.

---

## 3. Typography, Scaling & Shape Tokens

### Typography Hierarchy
Rely on clean system sans-serif with weight contrast rather than decorative fonts:
- **Hero / Top greeting:** `titleLarge` / `headlineSmall`, Bold, single-line with gentle crossfade on updates.
- **Section headers:** `titleMedium`, Bold, quiet start padding (`4.dp`).
- **List row title:** `~16.sp` (`bodyLarge`), Bold/SemiBold; muted subtitle at `~0.65`–`0.75` alpha.
- **Capsule labels / pills / chips:** `labelMedium` or `labelLarge`, SemiBold–Bold, `maxLines = 1`.
- **Micro-badges / calendar day labels / attribution:** `labelSmall` (`8.sp`–`11.sp`), Medium–Bold; faint assistant speaker label uses `0.30` alpha and `0.6.sp` letter spacing.

### Responsive Scaling & Viewport Guards
Compute one clamped factor from a `360dp` baseline and multiply primary padding, icon wells, radii, and header spacers:

```kotlin
val config = LocalConfiguration.current
val scaleFactor = (config.screenWidthDp / 360f).coerceIn(0.85f, 1.15f)

// Height-aware sizing for hero rings/visuals so actions never clip on short screens
val heroRingSize = minOf(
    270f * scaleFactor,
    (config.screenHeightDp * 0.38f).coerceAtLeast(184f),
)
```

For non-Compose platforms, map this to `clamp(viewportWidth / 360, 0.85, 1.15)` CSS/token scaling.

### Shape & Corner Scale
- **Full pill (`50%` / `999.dp`):** Floating nav capsule, detached Settings FAB, header title pills, filter chips, chat composer, celebration banner, primary CTAs.
- **24.dp:** Incoming action cards, hero empty-state containers.
- **20.dp / asymmetric `(20, 20, 4, 20).dp`:** User chat bubble with sharp bottom-end tail corner.
- **16.dp:** Contained alive loading indicators, link/banner rows.
- **12.dp * scaleFactor:** Calendar grid cells, compact Quadrant surfaces.
- **8.dp:** State-washed list row highlights, dense inline action buttons (`Confirm` / `Delete`), date/festival mini-badges.

### Signature Geometric Motifs
- **Morphing Expressive Polygon (`MorphPolygonShape`):** Wrap `RoundedPolygon` + `Morph` (e.g., 6-point rounded star `innerRadius = 0.72f, rounding = 0.3f` → rounded hexagon `rounding = 0.4f`) as a `Shape` for avatar clusters, alive FABs, and loading indicators. Keep `star`/`polygon` shapes soft-cornered — never razor sharp.
- **Half-Dotted Circle Mark:** A `155°` solid arc opposite a `155°` dashed arc with round caps. Use consistently for AI identity markers and rollover/continuity states.

---

## 4. Layout & Edge-to-Edge Chrome

1. **Zero root window insets.** Let scrollable surfaces bleed under the system status bar:
   - Root `Scaffold` uses `contentWindowInsets = WindowInsets(0, 0, 0, 0)`.
   - Place scrolling content directly on the root `Box` so items glide seamlessly behind the status bar.
   - Apply `navigationBarsPadding()` (and `imePadding()` for composers/sheets) to floating bottom chrome.
2. **Header architecture: bare Home top bar vs floating subscreen headers.**
   - **Home screen:** Use a clean `CenterAlignedTopAppBar` sitting flush on the dominant canvas — **app name centered**, left/right utility options rendered **without any circular background** (no colored circle or FAB shell behind icons).
   - **Secondary subscreens & full-screen dialogs:** Align top floating rows at `status_bar_height + 6.dp * scaleFactor` with `horizontal = 14.dp * scaleFactor, vertical = 6.dp * scaleFactor`:
     - Tab screens already inside an inset-clearing shell omit `statusBarsPadding()`.
     - Full-screen dialog subscreens include `statusBarsPadding()` before the top row padding so controls sit at the exact same y-coordinate.
     - Add an explicit top clearance spacer (`68.dp`–`80.dp * scaleFactor`) at the top of scrollable content so resting content starts cleanly below floating headers.
3. **Scroll-to-hide floating bars.** Hide floating headers, hub tabs, or bottom nav when scrolling down (`diff > 12..14px` or nested scroll `available.y < -10f`), and reveal immediately on upward scroll (`diff < -12px` / `available.y > 10f`) or near the top (`scroll < 30px`). Animate with `fadeIn + slideInVertically` / `fadeOut + slideOutVertically`.

---

## 5. Motion, Haptics & Micro-Celebrations

### Tactile Press Scale
Apply bouncy spring compression to interactive pills, FABs, grid cells, nav items, and rating stars:

```kotlin
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f, // 0.93f dense cells, 0.85f rating stars
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "expressivePressScale",
    )
    return this.scale(scale)
}
```

Pass the same `interactionSource` to `clickable(interactionSource = ..., indication = null)` when pill color/scale replaces a harsh ripple.

### Core Motion Recipes
- **Active nav item bounce:** Scale `1f -> 1.08f` (`DampingRatioMediumBouncy`, `StiffnessMediumLow`). Reveal label via `expandHorizontally` with spring enter and snappy `StiffnessHigh` exit; tint changes use `tween(200)`.
- **One-shot avatar bloom:** Animate morph progress `0f -> 1f` on mount with `spring(dampingRatio = 0.55f, stiffness = 320f)` and scale `0.8f -> 1f`. Avoid continuous avatar jitter.
- **Wave progress:** Use segmented rounded capsule bars (20 segments, `0.3` gap ratio) or continuous sine-wave circular/linear strokes (`StrokeCap.Round`) for active progress and audio/voice activity (40 vertical oscillating rounded bars).
- **Color & crossfade transitions:** `tween(200..300)` for tint swaps and greeting text crossfades.

### Haptics & Celebration Tiers
- Provide haptic preference/vibrator once at screen level (`CompositionLocalProvider`) rather than re-reading settings per list item.
- Light completion toggle: short `30ms` one-shot vibration.
- Selection/milestone emphasis (rating stars, easter egg): `HapticFeedbackType.LongPress`.
- **Three-tier celebrations:**
  - *Standard* (`700ms`): haptic + optional soft notification tick; zero visual clutter.
  - *Milestone* (`1800ms`): `28` confetti rectangles (using `primary`, `onSurface`, and positive green accents) + `onSurface` full-pill top banner (`"N tasks crushed."`).
  - *Perfect Day* (`2400ms`): `60` confetti rectangles (same restrained accent set) + `onSurface` full-pill top banner + trailing share-moment pill chip.

---

## 6. Signature Component & Screen Patterns

### Home Screen Top Bar (Centered Name, Bare Side Options)
Match Preamble's calm Home header (`CenterAlignedTopAppBar`) on the dominant 60% canvas:
- **Center:** App name (`titleLarge`, `~19.sp * scaleFactor`, Bold, single line with ellipsis). In personal mode, optionally crossfade a time-aware greeting as the primary title above the subtle app name (`labelSmall`, `onSurface @ 0.45`).
- **Left & Right slots:** Place quick options (e.g., navigation/profile shortcut on the left; alarms, filter toggle, search, or compact status action on the right) as **bare controls with no circular background** — use plain `IconButton`s (`size(36.dp)`) with transparent backgrounds and `onSurface` / `onSurfaceVariant` glyph tint. Do **not** wrap Home top-bar icons in colored circles, pill wells, or FAB shells.
- **Top spacing:** Keep zero elevation and blend directly into the 60% dominant background; show a compact badge dot only when an actionable count is non-zero.

### Split Floating Bottom Navigation
- Left **floating capsule** (`height = 58.dp`, `RoundedCornerShape(50)`, `surfaceVariant`, zero elevation) holds the 3–4 primary destinations. Only the selected tab expands into a tinted pill (`secondaryContainer`) showing its label beside the icon.
- Right **detached circular FAB** (`58.dp`, `CircleShape`) holds the utility/Settings destination. It transitions from `surfaceVariant` to `primary`/`onPrimary` when active.
- Badge dots sit at `TopEnd` of icons (`14.dp`, `error` fill, `8.sp` bold count, capped at `9+`).

### Floating FAB-Style Top Header & Hub Switcher (Subscreens & Overlays Only)
- Reserve floating top rows for secondary screens, hubs, overlays, and full-screen dialogs (never the Home screen top bar).
- Arrange compact circular controls (`38.dp`–`48.dp`) on left/right (Back, Close, History, Add) flanking a wrap-content title capsule pill or compact segmented route switcher.
- Color strictly from the 60-30-10 scheme: `surfaceVariant` (30%) for neutral controls and `primaryContainer` / `primary` (10%) for the focal title capsule or active action — no multi-color pastel FAB row.

### Borderless List Rows & Semantic Status Rings
- Left anchor (`32.dp`–`44.dp` circle): either a tonal `surfaceVariant` / `primaryContainer` icon well (Activity, Settings, Info events) or a `20.dp` semantic completion ring drawn directly:
  - Normal pending → solid circle ring (`2.2dp` stroke, `onSurfaceVariant` or accent)
  - Rollover / carry-over → top half solid arc, bottom half dashed arc
  - Recurring → full dashed circle ring
  - Completed → filled check-in-circle glyph (positive green or `primary`), row fades to `0.5` alpha (snoozed → `0.4` alpha)
- Escalate urgency/warning/loss with soft translucent red washes (`errorContainer @ 0.12–0.18` for soft warning, `errorContainer @ 0.25–0.32` for urgent/overdue/loss) rather than heavy red borders or extra orange/yellow hues.
- Show profit/gain/positive deltas in standard Material green, and loss/negative/warning deltas in standard Material red (`error`).
- Keep trailing metadata concise: time chip, mini badge, overflow chevron, or collaborator avatar cluster.

### Overlapping Collaborator Avatar Clusters
- Show up to `3` overlapping `32.dp` avatars (`spacedBy((-10).dp)` to `(-12).dp`), followed by a `+N` overflow chip.
- Wrap every avatar with a `2.dp` `surface`-colored separator ring so overlaps stay crisp on any background.
- Encode member engagement visually: `accepted`/`completed` → **filled** `primary` treatment; `pending` → **outlined** `surfaceVariant` with `primary` ring.
- Clip photos into the morphing expressive shape and fall back smoothly to initials on missing/failed loads.

### Rich Date Badges
- Compose dates inline as `[Day pill in primaryContainer]  DD Month  [Optional event/holiday pill in surfaceVariant]`, with a 3-letter compact mode for tight headers.

### Editorial AI Chat Surface
- **User messages:** Right-aligned pill-tail bubble (`(20, 20, 4, 20).dp`), `primary` fill, `56.dp` start margin, quiet inline `Edit` trigger underneath.
- **Assistant messages:** **No enclosing bubble.** Flow directly on the canvas beneath a faint speaker label (`0.30` alpha). Support collapsible thinking blocks, compact action-step chips, cached rich Markdown (headings, nested lists, task checkboxes, blockquotes, copyable code blocks, pipe tables, dividers), and inline approve/skip suggestion cards.
- **Floating pill composer:** `minHeight = 46.dp * scaleFactor`, `RoundedCornerShape(50)`, `surfaceVariant`, zero elevation, with an integrated `36.dp * scaleFactor` circular send button (`primary` when active, faded `surface` when disabled).
- **Incoming action cards (non-chat):** Reuse the exact same list-row body inside a `24.dp` `surfaceVariant @ 0.5` card with a wide filled primary `Accept` pill (`weight(1f)`) paired with a compact `X` decline icon button so details never drift across surfaces.

### Categorized Hub & Subscreen Architecture (Settings / Preferences)
- Keep the root screen calm: optional primary membership/status row on top, then 6–8 curated rows grouped under quiet headers. Style icon wells with cohesive 60-30-10 tonal pairs (`surfaceVariant` circle + `onSurfaceVariant` glyph, or `primaryContainer` + `primary` for highlighted items) — reserving green for connected/success status and red for destructive/warning rows.
- Include a dedicated **Appearance & Color** subscreen with Light/Dark/AMOLED/System mode chips, manual 60-30-10 color controls, and a single **Auto Material Color** toggle.
- Each category pushes a dedicated subscreen sharing the centered wrap-content title capsule + left Back control. Embed creation forms, status chips, and paged history lists directly inside the subscreen.
- Expandable long-text cards default to `maxLines = 3` with ellipsis and a soft pill `"Show more" / "Show less"` toggle.

### Calendar & Prioritization Views
- **Month grid:** Equal-weight rounded cells (`12.dp * scaleFactor`, `surfaceContainerHigh @ 0.45` in-month, `0.12` out-of-month), Today highlighted with a `22.dp` `primary` circle, max `3` capsule task pills per cell using `surfaceVariant` / `primaryContainer` with red (`error`) for urgent/overdue and mini time/event icon.
- **Week strip:** Day cards with compact task-count pills for quick workload scanning.
- **Day timeline:** Horizontal live current-time line with pulsing `primary` accent dot.
- **Eisenhower 2x2 grid:** Equal quadrants using tonal container tints at `0.3` alpha (`errorContainer` for Urgent/Important, `primaryContainer` for Schedule, `secondaryContainer` for Delegate, `surfaceVariant` for Eliminate), crisp header + subtitle, and circular count badge.

### Bottom Sheets & Tactile Ratings
- Prefer `ModalBottomSheet` (`skipPartiallyExpanded = true`, `surface` background, drag handle, `22–24.dp` horizontal padding, `28–36.dp` bottom padding).
- Reuse **one** adaptive sheet for multi-entry flows (e.g., paywall adapts to subscriber vs non-subscriber; only the opening context line changes).
- Interactive star ratings use a `primaryContainer` visual anchor circle with `primary` glyph, `40.dp` tap targets, `expressivePressScale(pressedScale = 0.85f)`, and `LongPress` haptics on tap.

### Smart Empty States & Personal-Mode Tone
- When empty, pair a friendly, time-aware headline (e.g., morning canvas / afternoon clear / evening rest) with a short supportive hint — optionally inside a soft `24.dp` `surfaceVariant @ 0.45` hero container with a `54.dp` `primaryContainer` icon well and an expressively scaled `primary` action pill.
- Keep editorial/character illustrations high-contrast and softly layered so text remains unmistakable.

---

## 7. Quick Implementation & Review Checklist

When building or auditing a Preamble-inspired screen, verify:

- [ ] **No onboarding UI leaked:** Nothing is copied from or references Preamble's onboarding screen.
- [ ] **Bare centered Home header:** Home screen top bar shows the app name in the center with left/right options rendered **without any circular background**.
- [ ] **60-30-10 discipline:** ~60% dominant canvas, ~30% tonal secondary structure, ~10% single accent — no rainbow sprawl across rows, icon wells, or FAB rows.
- [ ] **Normal Material semantic indicators:** Profit/positive = green, loss/negative = red, warning/overdue = red (strictly for status meaning, not decoration).
- [ ] **User color control + Auto Material toggle:** Users can pick custom 60-30-10 colors manually or switch to full auto wallpaper-derived Material dynamic color.
- [ ] **Flat & borderless:** Primary lists avoid heavy card borders/shadows; floating chrome uses zero elevation.
- [ ] **Contrast resilience:** Looks crisp in Light, Dark, and AMOLED (`#000000`), and passes luminance contrast checks for pale accents (`> 0.70`) and translucent tints (`Δlum >= 0.32`).
- [ ] **Responsive & edge-to-edge:** Dimensions scale with clamped `scaleFactor (0.85..1.15)`; tall hero visuals clamp against viewport height; content scrolls behind status bar with matching header clearance and `navigationBarsPadding()` / `imePadding()`.
- [ ] **Aligned headers:** Subscreen/dialog floating top rows align at `status_bar_height + 6.dp * scaleFactor`.
- [ ] **Tactile feedback:** Interactive pills, nav items, and FABs use spring press scaling; state changes animate smoothly without constant distracting jitter.
- [ ] **Semantic clarity:** Status rings, avatar fill/outline states, green/red indicators, and empty states communicate meaning cleanly at a glance.
