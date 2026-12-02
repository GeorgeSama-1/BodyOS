# BodyOS Repository Development & UI/UX Engineering Rules

All future engineering iterations, bug fixes, and feature additions in this repository MUST follow the rules below.

## 1. Mandatory Reading Before Any UI Work
Before creating or modifying any Jetpack Compose screen, dialog, bottom sheet, form, or UI component, you MUST read and follow:
1. `/docs/UI_UX_GUIDELINES.md` — Mandatory global UI/UX standards (Progressive Disclosure P0/P1/P2, smart component selection matrix, keyboard-safe forms, visual hierarchy, and the 10-point UI self-review checklist).
2. `/docs/DESIGN_SYSTEM.md` — Unified design tokens (`BodyOsSpacing`, `BodyOsRadius`, `BodyOsThemeTokens.semantic`) and reusable component catalog (`ui/components/DesignSystemComponents.kt`, `ui/components/CommonComponents.kt`).

## 2. Hard UI/UX Invariants
- **Progressive Disclosure (P0/P1/P2)**: Never render all parameters, optional fields, or low-frequency settings flat on screen. Fold P1/P2 items inside `BodyOsCollapsibleSection` (with `summaryBadge`) or `BodyOsOverflowMenu`.
- **Smart Component Selection**:
  - 2–4 mutually exclusive options → `BodyOsSegmentedControl`
  - 4+ fixed enum/category options → `BodyOsDropdownField`
  - Large dynamic picklists (exercises, foods) → Searchable `ModalBottomSheet`
  - Dates → `BodyOsDatePickerField` (NEVER raw `YYYY-MM-DD` text input)
  - Bounded ratings/scales → `BodyOsSliderRow` / `LargeMetricStepper`
  - Multi-field forms → `BodyOsFormBottomSheet` (keyboard-safe with `imePadding()` + `navigationBarsPadding()`, max 2 inputs per row)
  - Feedback banners → `BodyOsBanner`
  - Settings/navigation lists → `BodyOsGroupedList` + `BodyOsSettingsRow`
- **Visual Restraint**: Max 1 primary filled `Button` per visual focal area; zero nested bordered cards inside `BodyOsCard`; zero hardcoded `Color(0xFF...)` literals in `ui/` screens (always use `MaterialTheme.colorScheme` and `BodyOsThemeTokens.semantic`).

## 3. Architecture & Data Integrity Invariants
- **Local-first**: Core tracking, planning, adaptive rules, and deterministic analytics must work 100% offline.
- **No Destructive Migrations / No History Mutation**: Never drop user data; preserve snapshot immutability for historical food logs, nutrition targets, and weekly reports; user manual edits always take precedence over automated syncs.
- **AI Safety**: Optional, off by default; AI never mutates Room tables directly; all plan/nutrition changes require explicit user approval.
- **Verification**: Always run `gradle :app:testDebugUnitTest :app:assembleDebug` after code changes and report actual results honestly.
