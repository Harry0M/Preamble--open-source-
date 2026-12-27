---
name: material3-expressive-guidelines
description: Complete Google Material 3 Expressive Design System guidelines and Jetpack Compose component implementations including morphing LoadingIndicator, ContainedLoadingIndicator, CircularWavyProgressIndicator, LinearWavyProgressIndicator, ButtonGroup, SplitButton, FloatingToolbar, DockedToolbar, FabMenu, bare centered Home top bar without circular icon backgrounds, 60-30-10 color intelligence with user-customizable and auto Material dynamic colors, and standard Material semantic indicators (profit green, loss red, warning red).
---

# Google Material 3 Expressive Design System Guidelines

This skill provides the authoritative reference, API mapping, and Jetpack Compose implementations for **Google Material 3 Expressive Design System**.

---

## 1. Overview & Core Component API Mapping

| Component Name | Exact Compose Function / Class | Companion Defaults Class | Key Parameters / Tokens To Target | Availability & Audit Note |
| :--- | :--- | :--- | :--- | :--- |
| **"Alive" Morphing Indicator** | `LoadingIndicator()` | `LoadingIndicatorDefaults` | `polygons: List<RoundedPolygon>` | High-performance custom implementation using `androidx.graphics:graphics-shapes:1.0.0-rc01` (`RoundedPolygon`, `Morph`) |
| **Contained Alive Indicator** | `ContainedLoadingIndicator()` | `LoadingIndicatorDefaults` | `containerShape: Shape`, `containerColor: Color` | Built with `Surface` container wrapping morphing polygon |
| **Progressive Wavy Circle** | `CircularWavyProgressIndicator()` | `WavyProgressIndicatorDefaults` | `amplitude: Float`, `wavelength: Dp`, `strokeWidth: Dp` | Canvas path mathematical sine-wave arc renderer |
| **Progressive Wavy Line** | `LinearWavyProgressIndicator()` | `WavyProgressIndicatorDefaults` | `amplitude: Float`, `height: Dp` | Canvas linear active path wave renderer |
| **Expressive Button Layout** | `ButtonGroup()` | `ButtonGroupDefaults` | Toggleable item shape-shifting layout | `Surface` capsule row with bouncy press scaling |
| **Two-Part Action Button** | `SplitButton()` | `SplitButtonDefaults` | `primaryText`, `leadingIcon`, `onMenuClick` | Integrated dual-action capsule button with vertical divider |
| **Floating Surface Bar** | `FloatingToolbar()` | `FloatingToolbarDefaults` | `scrollBehavior`, `orientation` | Floating capsule surface with spatial spring transitions |
| **Docked Bottom Anchor Bar** | `DockedToolbar()` | `DockedToolbarDefaults` | `containerColor`, `contentPadding` | Bottom-anchored bar replacement |
| **Dynamic FAB Overlay** | `FabMenu()` | `FabMenuDefaults` | `expanded: Boolean`, `fab: @Composable` | Expanding floating action button menu overlay |

---

## 2. Dynamic "Alive Shapes" System Foundations

1. **Polygon Morphing**: Transitions smoothly across abstract shapes (stars, squircles, florals, geometric polygons) using `androidx.graphics.shapes.RoundedPolygon` and `androidx.graphics.shapes.Morph`.
2. **Spring Physics Motion**: Dynamic spring damping (`Spring.DampingRatioMediumBouncy`, `Spring.StiffnessLow`) replaces flat linear or fixed-duration easing curves.
3. **Active Wave Tracking**: `CircularWavyProgressIndicator()` and `LinearWavyProgressIndicator()` replace static 1.4 circular progress indicators to reduce visual fatigue during active progress.

---

## 3. Jetpack Compose Code Implementation Reference

### Opt-In Requirement
```kotlin
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
```

### Component Code File Location
The project's Material 3 Expressive components are saved in:
[Material3ExpressiveComponents.kt](file:///c:/Users/palha/preamble/app/src/main/java/com/theblankstate/preamble/ui/components/Material3ExpressiveComponents.kt)

### Component Snippets

#### 1. "Alive" Morphing Loading Indicator
```kotlin
@Composable
fun LoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    size: Dp = 48.dp
) { ... }
```

#### 2. Circular Wavy Progress Indicator
```kotlin
@Composable
fun CircularWavyProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    strokeWidth: Dp = 8.dp,
    amplitude: Float = 4f,
    wavelength: Dp = 12.dp
) { ... }
```

#### 3. Linear Wavy Progress Indicator
```kotlin
@Composable
fun LinearWavyProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 10.dp,
    amplitude: Float = 3f
) { ... }
```

#### 4. ButtonGroup & SplitButton
```kotlin
@Composable
fun ButtonGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) { ... }

@Composable
fun SplitButton(
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryText: String,
    leadingIcon: @Composable (() -> Unit)? = null
) { ... }
```

---

## 4. Component Availability & Replacement Audit Report

When utilizing this skill, if an explicit Material 3 Expressive class is updated or moved by Google in future M3 releases:
- **`LoadingIndicator` & `ContainedLoadingIndicator`**: Provided by `com.theblankstate.preamble.ui.components.LoadingIndicator` backed by `androidx.graphics:graphics-shapes:1.0.0-rc01`.
- **`CircularWavyProgressIndicator` & `LinearWavyProgressIndicator`**: Provided by `com.theblankstate.preamble.ui.components.CircularWavyProgressIndicator` backed by custom Canvas sine-wave math.
- **`ButtonGroup` & `SplitButton`**: Provided by `com.theblankstate.preamble.ui.components.ButtonGroup` & `SplitButton`.

---

## 5. Home Screen Top Bar (Centered Name, Bare Side Options)

On the **Home screen**, follow the calm centered top-bar layout inspired by Preamble (`CenterAlignedTopAppBar`):
- **Center slot:** App name (`titleLarge`, bold, single line, `~19.sp * scaleFactor`). Optionally crossfade a time-aware greeting as the primary title with the app name as a quiet subtitle (`labelSmall`, `onSurface @ 0.45`).
- **Left & right slots:** Utility actions (`navigationIcon` and `actions`, e.g., profile/shortcuts, alarms, filters) rendered **without any circular background** — use bare `IconButton`s (`Modifier.size(36.dp)`) directly on the dominant background (`background`/`surface`) with `onSurface` / `onSurfaceVariant` icon tint.
- **No FAB shells on Home top bar:** Reserve circular/pill FAB backgrounds only for floating navigation, primary bottom actions, or secondary subscreen/dialog headers.

```kotlin
CenterAlignedTopAppBar(
    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
        containerColor = MaterialTheme.colorScheme.background,
    ),
    navigationIcon = {
        IconButton(onClick = onLeftAction, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Menu, contentDescription = "Menu")
        }
    },
    title = {
        Text(
            text = "AppName",
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp * scaleFactor),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    },
    actions = {
        IconButton(onClick = onPrimaryAction, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.NotificationsNone, contentDescription = "Alerts")
        }
        IconButton(onClick = onToggleFilter, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Filters")
        }
    },
)
```

---

## 6. Color Intelligence (60-30-10 Ratio, Semantic Indicators & Theme Control)

Keep color usage disciplined and intentional instead of assigning many unrelated hues across components.

### 60-30-10 Color Ratio

| Ratio | Tier | Material 3 Tokens | Usage |
| :--- | :--- | :--- | :--- |
| **60%** | **Dominant** | `background`, `surface` | Main screen canvas, scrolling backgrounds, sheets, Home top bar |
| **30%** | **Less dominant** | `surfaceVariant`, `surfaceContainerHigh`, `secondaryContainer`, `onSurfaceVariant`, `outline` | Capsules, cards, dividers, neutral icon wells, secondary text |
| **10%** | **Least dominant** | `primary`, `onPrimary`, `primaryContainer`, `onPrimaryContainer` | Primary CTAs, active nav pill, key progress strokes, active toggles, selected highlights |

### Standard Material Semantic Indicators (Outside Decorative Ratio)

Reserve standard Material theme semantic colors strictly for meaningful state/status signals — never for decorative cards or routine icon backgrounds:
- **Profit / Positive / Gain / Success:** Normal Material Green (e.g., `#2E7D32` in Light mode, `#81C784` in Dark mode)
- **Loss / Negative / Error / Destructive:** Normal Material Red (`MaterialTheme.colorScheme.error`, `#D32F2F` Light / `#EF5350` Dark)
- **Warning / Alert / Overdue:** Normal Material Red (`MaterialTheme.colorScheme.error` / `errorContainer`; use softer container alpha for low-severity warnings rather than adding extra hues)

### User Customization & Complete Auto Material Color

Support **both** theming modes so the user stays in control:
1. **Manual / Custom Colors:** User selects base theme mode (`SYSTEM` / `LIGHT` / `DARK` / `AMOLED`) and chooses custom colors for the 60-30-10 roles (e.g., custom dominant/secondary/accent or single-hue preset).
2. **Complete Auto Material Color (Dynamic Color):** One-toggle switch (`materialYou`) that drives the entire 60-30-10 scheme automatically from the user's wallpaper via `dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)` (Android 12+), falling back cleanly to the custom/monochrome scheme when unavailable.
3. **Contrast Safety Guards:**
   - If a user-picked Light-mode accent is pale (`luminance > 0.70`), darken `primary` (`lerp(color, Color.Black, 0.55)`) for legibility while keeping the pale hue on `primaryContainer`.
   - Choose `Color.Black` foreground when background `luminance > 0.50`, else `Color.White`.
   - For translucent text/container pairs, enforce `|bgLuminance - fgLuminance| >= 0.32`.
