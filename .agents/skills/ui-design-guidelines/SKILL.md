---
name: custom-ui-design-guidelines
description: Apply the Preamble project's minimalist UI design guidelines, including a bare centered Home top bar without circular icon backgrounds, 60-30-10 color intelligence with user-customizable and auto Material dynamic colors, normal Material semantic indicators (profit green, loss red, warning red), borderless list items, responsive scale factor adjustments, tactile press animations, avatar stacks, floating subscreen headers, scroll-to-hide bars, floating bottom navbars, and immersive edge-to-edge status bar scroll.
---

# Preamble UI Design Guidelines

This skill defines the visual identity, interaction design, and responsive layout rules developed for the Preamble project. For Material 3 Expressive alive shape indicators and wavy progress components, also refer to [material3-expressive-guidelines](file:///c:/Users/palha/preamble/.agents/skills/material3-expressive-guidelines/SKILL.md).

---

## 1. Clean, Minimalist List Layouts
Instead of using heavy, solid card containers that clutter the screen, default to a borderless list layout that sits directly on the screen's background (similar to the Activity Notification Center).

* **Visual Anchor on Left**: Use a circular background of size `44.dp` filled with a subtle 30% tonal color (`surfaceVariant`) or 10% accent tint (`primaryContainer`), hosting a clean `onSurfaceVariant`/`primary` icon. Reserve green/red strictly for semantic status indicators.
* **Metadata in Middle**: Use bold typography for the title (around `16.sp`) and a secondary label below for subtitle/details with slightly reduced opacity.
* **Actions/Metadata on Right**: Align secondary badges, timestamps, or horizontal avatar stacks on the right side of the row.

---

## 2. Dynamic Responsive Scaling
Ensure the UI automatically adapts to different screen sizes. Avoid static hardcoded dimensions for primary layout sections:

```kotlin
// Define a scaling factor based on screen width
val screenWidth = LocalConfiguration.current.screenWidthDp.dp
val scaleFactor = (screenWidth / 360f).coerceIn(0.85f, 1.15f)

// Apply scaleFactor to dimensions, paddings, and font sizes
val iconSize = 24.dp * scaleFactor
val buttonWidth = 84.dp * scaleFactor
val fontSize = 14.sp * scaleFactor
```

---

## 3. Tactile Press Animations
Make controls feel "alive" and responsive to touch instead of static. Apply physics-based bouncy scale transitions to clickable targets:

```kotlin
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.92f,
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

---

## 4. Overlapping Avatar Stacks
When representing members or collaborators, use a horizontal stack of overlapping circular avatars:

* Use negative spacing to create overlap: `Arrangement.spacedBy((-12).dp)`.
* Wrap each avatar with a thin white border: `padding(2.dp)`.
* Limit visible avatars to a maximum of 3, and add a `+N` indicator for any remaining.

---

## 5. Home Top Bar vs Floating Subscreen Headers
Use the right header style for the right screen:

* **Home Screen Top Bar (`CenterAlignedTopAppBar`)**: Center the app name (`titleLarge`, bold, single line; or optional time-aware greeting above a subtle app-name subtitle) and place left/right options (e.g., navigation/profile shortcut, alarms, filter toggle) as **bare icons/controls without any circular background** (`IconButton` at `36.dp` sitting directly on the 60% dominant `background`). Do **not** wrap Home top-bar actions in colored circles or pill FABs.
* **Secondary Subscreens & Dialog Overlays (FAB-Style Floating Row)**: On overlays/subscreens floating over scrolled content, use compact rounded Back/Title/Close controls styled from the **60-30-10** palette (`surfaceVariant` for neutral controls, `primaryContainer`/`primary` for focal capsule/action) — avoid multi-color pastel FAB rows.
* **Top Clearance Spacer**: Provide explicit top clearance (`Spacer(modifier = Modifier.height(80.dp * scaleFactor))`) in scrollable views with floating headers so content starts cleanly below them.

---

## 6. Scroll / Swipe-to-Hide Floating Bars (Header & Bottom Nav)
Floating header and bottom navigation bars should dynamically respond to scroll gestures to maximize screen real estate:

```kotlin
val scrollState = rememberScrollState()
var isBarVisible by remember { mutableStateOf(true) }
var lastScrollPosition by remember { mutableIntStateOf(0) }

LaunchedEffect(scrollState.value) {
    val currentScroll = scrollState.value
    val diff = currentScroll - lastScrollPosition
    if (diff > 12) {
        isBarVisible = false // Hide on swipe up / scroll down
    } else if (diff < -12 || currentScroll < 30) {
        isBarVisible = true  // Show on swipe down / scroll up / near top
    }
    lastScrollPosition = currentScroll
}

AnimatedVisibility(
    visible = isBarVisible,
    enter = fadeIn() + slideInVertically { -it },
    exit = fadeOut() + slideOutVertically { -it },
) {
    // Render Floating Header or Bottom Nav Bar
}
```

---

## 7. Floating FAB-Style Bottom Navigation Bars
Bottom navigation bars should mirror the floating top FAB aesthetic:

* **Floating Pill Surface**: Wrap navigation items inside a rounded capsule container (`shape = RoundedCornerShape(50)`) floating above the screen bottom.
* **Gesture & Insets Clearance**: Wrap floating bottom bars in `navigationBarsPadding()` and `imePadding()` to prevent overlaps with system gesture bars and soft keyboards.

---

## 8. Morphing & Moving Floating Buttons
When implementing layout actions that collapse on scroll, morph the primary action button and translate its position dynamically to fit next to the floating top row controls:

* **Position Translation**: Animate $x$ and $y$ offsets between its local header position and the top floating row.
* **Shape Morphing**: Animate container shape, width, and height between a rounded pill and a compact circle.
* **Content Transitions**: Animate text opacity (`textAlpha`) to fade out the label completely as it collapses, leaving only the central icon scaled and centered.

---

## 9. Immersive Edge-to-Edge Scroll under Status Bar
Scrollable screen surfaces should extend edge-to-edge behind the Android status bar so content flows seamlessly under the top status bar when swiping up.

### Implementation Pattern (from `PlanningScreen.kt`):

1. **Zero Window Insets**: Configure `Scaffold` with `contentWindowInsets = WindowInsets(0, 0, 0, 0)` so the root layout stretches 100% full screen behind system bars:
   ```kotlin
   Scaffold(
       modifier = modifier.fillMaxSize(),
       contentWindowInsets = WindowInsets(0, 0, 0, 0)
   ) { paddingValues ->
       Box(
           modifier = Modifier
               .fillMaxSize()
               .padding(paddingValues)
               .background(MaterialTheme.colorScheme.background)
               .navigationBarsPadding(),
           contentAlignment = Alignment.TopCenter
       ) { ... }
   }
   ```

2. **Under-Status-Bar Flow**: Place the scrollable content container (`verticalScroll` / `LazyColumn`) directly on the root `Box` layer so content flows seamlessly under the status bar when swiped up:
   ```kotlin
   Column(
       modifier = Modifier
           .fillMaxSize()
           .verticalScroll(scrollState)
           .padding(horizontal = 16.dp * scaleFactor)
   ) {
       // Explicit top clearance spacer so content rests cleanly below top floating FABs at rest
       Spacer(modifier = Modifier.height(80.dp * scaleFactor))

       // Scrollable Screen Content
       ...
   }
   ```

3. **Unified Top Header Level Standard**:
   - **Home screen (`HomeScreen`)**: Uses a flush `CenterAlignedTopAppBar` with the app name centered and bare left/right options (no circular backgrounds).
   - **Secondary Tab Screens (`FriendsScreen`, `CalendarScreen`)**: Hosted inside `MainActivity`'s main Scaffold (which already clears status bar insets). Their floating top row uses `Modifier.fillMaxWidth().padding(horizontal = 14.dp * scaleFactor, vertical = 6.dp * scaleFactor)` without `statusBarsPadding()`, aligned at `status_bar_height + 6.dp * scaleFactor`.
   - **Dialog & Subscreens (`TaskCollaboratorsScreen`, `SettingsSubscreen`)**: Hosted inside full-screen Dialogs (`decorFitsSystemWindows = false`). The top container MUST include `.statusBarsPadding()` before the `padding(horizontal = 14.dp * scaleFactor, vertical = 6.dp * scaleFactor)` top header row so its controls sit at the exact same vertical level.

---

## 10. Categorized Subscreen Architecture
For complex settings or feature hubs with numerous options, avoid crowding everything on a single screen:

* **High-Level Category Cards**: Simplify the primary screen into 6–8 curated entry rows using circular `42.dp * scaleFactor` visual anchor icons using cohesive 60-30-10 tonal fills (`surfaceVariant` / `primaryContainer`) rather than a rainbow of unrelated hues.
* **Centered Title Pill & Back FAB**: Navigating into a category opens a dedicated subscreen. The floating top header shows a compact wrap-content title capsule pill in the horizontal center and a soft 44dp circle Back FAB on the far left.
* **Embedded List & Detail Flow**: Subscreens contain both creation/input forms and embedded paged history lists with clean status chips (`Open`, `In review`, `Resolved`). Clicking an item opens a dedicated detail view.

---

## 11. Tactile Rating Bars & Expandable Text Controls
* **Tactile Rating Stars**: Interactive star selectors use `expressivePressScale` (scale `0.85f`) and instant haptic feedback (`HapticFeedbackType.LongPress`) on tap.
* **Expandable Long Response Cards**: Detailed notes or admin responses default to `maxLines = 3` with `TextOverflow.Ellipsis`. A soft pill button ("Show more ▼" / "Show less ▲") allows users to expand or collapse long text with bouncy press animation.
* **Pill Chips**: Option chips (theme modes, filters) use full rounded corners (`RoundedCornerShape(50)` / `CircleShape`) without raw text labels cluttering color selectors.

---

## 12. Tactile Hero Empty States & Calendar Micro-Badges
* **Tactile Hero Empty State Cards**: When a screen, date, or list is empty, avoid plain text. Present a rounded hero container (`24.dp * scaleFactor`, `surfaceVariant @ 0.45`) with a `54.dp` `primaryContainer` circular visual anchor icon, title, subtle hint, and an expressively scaled `primary` action pill button (e.g. `+ Add Task`).
* **Calendar Cell Task Pills**: Month grid cells display soft rounded capsule task pills with mini type icons (`Schedule` for timed tasks, `Event` for calendar events) using 60-30-10 tonal colors (and Material red `error` only for urgent/overdue items).
* **7-Day Workload Badges**: Week strip cards include mini task count capsule badges (e.g. `3 tasks`) for an instant snapshot of busy days.
* **Live Timeline Current Time Line**: 24-hour day views display a pulsing `primary` accent dot and horizontal line at the exact live current time (`HH:mm`).

---

## 13. Color Intelligence (60-30-10 Ratio), Semantic Indicators & Theme Control
Avoid scattering too many competing colors across screens. Follow a disciplined **60-30-10** palette:

* **60% Dominant**: Neutral base canvas (`background` / `surface` — Light `#FFFFFF`, Dark `#121212`, AMOLED `#000000`).
* **30% Less Dominant**: Tonal structure (`surfaceVariant`, `surfaceContainerHigh`, `secondaryContainer`, `onSurfaceVariant`, `outline`) for capsules, dividers, neutral icon wells, and secondary text.
* **10% Least Dominant**: Single accent (`primary`, `onPrimary`, `primaryContainer`, `LocalAccentColor`) for primary CTAs, active navigation selection, progress strokes, and focus highlights.
* **Normal Material Semantic Indicators (outside decorative 60-30-10 budget)**:
  * **Profit / Gain / Positive / Success**: Standard Material green (`#2E7D32` Light / `#81C784` Dark).
  * **Loss / Error / Negative / Destructive**: Standard Material red (`MaterialTheme.colorScheme.error`, `#D32F2F` Light / `#EF5350` Dark).
  * **Warning / Alert / Overdue**: Standard Material red (`error` / `errorContainer`; use softer container alpha for low-severity warnings rather than inventing extra hues).
* **User Color Control & Auto Material Mode**: Let users either **customize the 60-30-10 colors themselves** (base `SYSTEM`/`LIGHT`/`DARK`/`AMOLED` mode + custom color picker/presets) **or switch to complete auto Material dynamic color** (`materialYou` using `dynamicLightColorScheme`/`dynamicDarkColorScheme` on Android 12+, with graceful fallback). Always keep luminance contrast guards (`primary` darkened when Light-mode accent `luminance > 0.70`; translucent foreground/background pairs `|Δlum| >= 0.32`).

---

## How to use this Skill
When prompting me to design or modify a screen, you can guide me to use this skill by explicitly stating:
> *"Design the new features using the `custom-ui-design-guidelines` skill"* or
> *"Implement the UI following the Preamble minimalist layout design rules"*


