# QuotaDog Design System

QuotaDog uses a flat, high-density, Zed-inspired tool aesthetic across macOS, Android, and iOS. Every screen is built strictly on `QdTheme` tokens and `Qd*` primitives in `composeApp/src/commonMain/kotlin/saien/quotadog/app/`.

## 1. Architecture Layers

| Layer | Location | Responsibility |
| --- | --- | --- |
| **Tokens & Theme** | `app/theme/` | Semantic colors (`QdColors`, `QdTone`), typography (`QdTypography`), radii (`QdShapes`), spacing (`QdSpacing`), sizing (`QdSizing`), motion (`QdMotion`). |
| **Primitives** | `app/components/` | Pure, domain-free UI building blocks (`QdButton`, `QdModalSheet`, `QdBanner`, `QdOverflowMenu`, etc.). Never import stores or business logic. |
| **Feature Modules** | `app/dashboard/`, `app/`, `hostsync/` | Composed product flows (`DashboardHeader`, `DesktopAccountCard`, `PhoneAccountRow`, `MacSyncModal`, `PhoneDashboard`) built from primitives. |

## 2. Design Tokens (`QdTheme`)

Never hardcode hex colors, animation durations, or arbitrary border widths inside feature code. Always read through `QdTheme`:

- **Colors (`QdTheme.colors`)**:
  - Neutral paper/slate surfaces (`background`, `backgroundElevated`, `surface`, `surfaceMuted`, `surfaceHover`, `border`, `borderStrong`).
  - Desaturated sage accent (`primary`, `primaryHover`, `primaryPressed`, `primaryMuted`, `onPrimary`) reserved for actions, focus states, and active controls.
  - Semantic tones (`QdTone`: `Neutral`, `Primary`, `Success`, `Warning`, `Danger`) resolved via `colors.forTone(tone)`.
  - Centralized quota risk thresholds via `colors.quotaFill(riskRatio)` and `colors.quotaValue(riskRatio, quiet)`: `< 70%` meter/primary, `70–89%` warning, `>= 90%` danger.
- **Typography (`QdTheme.typography`)**:
  - `IBM Plex Serif` for brand display (`displayLarge`).
  - `IBM Plex Sans` for UI copy (`titleLarge`, `titleMedium`, `bodyLarge`, `bodyMedium`, `labelLarge`, `caption`).
  - `IBM Plex Mono` for all percentages, balances, and timers (`numeric`).
- **Spacing (`QdTheme.spacing`)**: 4dp-aligned tight tool scale (`xxs=2`, `xs=4`, `sm=6`, `md=10`, `lg=12`, `xl=16`, `xxl=20`, `xxxl=28`, `huge=40`).
- **Sizing (`QdTheme.sizing`)**: `borderWidth=1dp`, icon steps (`iconXs=12`..`iconXl=22`), avatar steps (`avatarSm=16`, `avatarMd=20`, `avatarLg=26`), action diameters (`actionCompact=24`, `actionRegular=28`, `actionChrome=32`, `actionTouch=40`), meter bar heights (`barThin=4`, `barRegular=6`), and `modalDesktopBreakpoint=720dp`.
- **Motion (`QdTheme.motion`)**: `fastMs=100`, `interactiveMs=120`, `normalMs=180`, `slowMs=240`, `meterMs=420`, `spinnerMs=900`.
- **Shapes (`QdTheme.shapes`)**: Flat 1dp bordered radii (`xs=4`, `sm=6`, `md=8`, `lg=10`, `xl=12`, `pill=50%`, `sheet=top 12`).

## 3. Component Catalog (`app/components/`)

### Surfaces & Structure
- **`QdCard`** — Flat 1dp bordered surface panel.
- **`QdSurfaceGroup`** — Bordered vertical container for grouped rows, detail cards, and settings panels.
- **`QdDivider`** — 1dp hairline horizontal rule with optional horizontal inset.
- **`QdSectionHeader`** — Upper/secondary label with optional trailing action.
- **`QdFactRow`** — Key-value row with secondary left label and right-aligned monospace value.
- **`QdNavigationRow`** — Interactive bordered row with leading icon, title/description, optional status dot, and chevron.
- **`QdSettingsRow`** — Label + description stacked above a segmented/custom control or beside a trailing action.
- **`QdEmptyState`** — Centered icon, headline, supporting text, and optional CTA.

### Status & Feedback
- **`QdBadge`** / **`QdPlanLabel`** — Compact semantic pill badges (`QdTone`).
- **`QdStatusDot`** / **`QdStatusPill`** — Presence/connection indicators (dot alone, ringed badge dot, or dot + label pill).
- **`QdBanner`** — Inline status/alert banner (`compact = true` for dense cards, default for modals/sheets) with optional trailing action button.
- **`QdProgressBar`** — Animated rounded progress bar using `QdColors.quotaFill` by default.
- **`QdSnackbarHost`** — Floating transient toast notifications.
- **`QdTimestamp`** — Hover (desktop) or tap (mobile) tooltip revealing exact local timestamp.

### Actions & Inputs
- **`QdButton`** — Single button primitive (`Primary`, `Secondary`, `Ghost`, `Danger` × `Small`, `Medium`).
- **`QdIconButton`** / **`QdGlassIconButton`** — Borderless tool action vs bordered chrome top-bar action.
- **`QdRefreshIconButton`** / **`rememberQdRefreshRotation`** — Unified spinning refresh control across Desktop, Tray, and Mobile.
- **`QdOverflowMenu`** / **`QdMenuAction`** — Standard `···` menu for low-frequency and destructive management actions.
- **`QdSegmentedControl`** — Animated tab/option selector with optional `fadingHorizontalScroll`.
- **`QdCheckbox`** — Flat bordered checkbox indicator.
- **`QdTextField`** — Themed outlined input field.

### Overlays & Modals
- **`QdModalSheet`** — Responsive full panel: centered modal on desktop (`>= 720dp`), bottom-anchored sheet on phones, with unified header, scrim, close button, and scroll area.
- **`QdPhoneSheet`** — Modal `Dialog` bottom sheet for mobile detail/sync views with Back-button handling and optional overlay slot.
- **`QdBottomSheet`** — Compact picker sheet (e.g., Add Account / Auth Method).
- **`QdDialogShell`** / **`QdConfirmDialog`** / **`QdTextInputDialog`** — Centered confirmation and rename dialogs.

## 4. Product UX Conventions

1. **Progressive Disclosure**: Keep primary cards focused on identity + quota progress + reset time. Tuck infrequent management actions (rename, source details, pause/resume, delete/disconnect) into `QdOverflowMenu`.
2. **Semantic Alerts over Text Soup**: Never concatenate error states, offline status, and timestamps into a single gray string. Separate high-priority alerts into `QdBanner` and keep provenance/timestamps as a quiet tertiary footer line.
3. **Destructive Safety**: Every destructive removal or device disconnection routes through `QdConfirmDialog(destructive = true)`.
4. **Full Localization**: All user-facing UI strings belong in both `values/strings.xml` and `values-zh/strings.xml` with identical placeholder signatures.
