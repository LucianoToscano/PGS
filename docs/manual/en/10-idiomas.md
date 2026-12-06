# 10 — Languages and translations

- **Owner:** Luciano Toscano
- **Last review:** 2026-12-06
- **Source(s):** `docs/PGS_LANGUAGES.md`, `docs/en/PGS_LANGUAGES.md`, `docs/pt-BR/PGS_LANGUAGES.md`, `docs/PGS_V039_LOCALIZATION.md`, `docs/PGS_BRANDING_AUDIT.md`

## The 11 interface languages

PGS has a global interface-language selector with 11 catalogs. The `system` option follows the device language; any
other option pins the PGS language.

| Selector option | Language | Saved code |
| --- | --- | --- |
| System | Follow the device | `system` |
| Deutsch | German | `de` |
| English | English | `en` |
| Español | Spanish | `es` |
| Français | French | `fr` |
| Português | Brazilian Portuguese | `pt-BR` |
| Русский | Russian | `ru` |
| Italiano | Italian | `it` |
| 繁體中文 | Traditional Chinese | `zh-Hant` |
| Nederlands | Dutch | `nl` |
| ภาษาไทย | Thai | `th` |
| 한국어 | Korean | `ko` |

Language names appear in their own language, so a mistaken selection is easy to recover from. The System option is
translated into the active language.

## How to change the language

1. Open **Settings → Display & Performance → Language → PGS language**.
2. Pick a language.
3. Fully close the game and open it again. The change does **not** close
the game automatically and only takes effect after restart.

A selection imported from a backup also requires a restart. The translator does not change during a session,
including after an Activity is recreated.

## Preference behavior

- The choice is **global** for the app. Switching game accounts or toggling shared settings does not change
  the language.
- An install with no saved choice follows the system. Unavailable device languages fall back to English. All
  Portuguese variants use the Brazilian catalog; Chinese variants use the available Traditional catalog.
- The choice is written atomically to `pgs-language-v1.properties`, separate from account profiles. Write
  failures keep the previous choice and show a message.
- Explicit settings exports include `pgsLanguage`. Importing an old backup without that field preserves the
  current choice. Invalid values are rejected before the backup is applied.
- The change only uses the PGS translator: it does not modify `Locale.setDefault`, game resources,
  coordinates, protocol formats, or internal identifiers.

## What is translated — and what is not

Menus, buttons, fixed choices, accessibility descriptions, confirmations, and local interface messages use the
catalogs. Pokémon names, accounts, favorites and routes, external service responses, technical errors, and
diagnostic logs keep their original values.

The option does not change the Pokémon GO language, nor does it translate Pokémon names in filters.

## Settings search

Search matches translated labels and descriptions and their English equivalents at the same time. Results open the
same controls and keep the same identifiers. Search normalization ignores Latin accents while preserving meaningful
marks in other alphabets.

## Maintaining translations

Editable files live in `pgs/i18n/*.json`. `en.json` holds the canonical English keys, with value identical to the
key. Every other catalog must contain **exactly the same key set**.

After editing the JSON files, run from the repository root:

```sh
python -B tools/i18n_catalog.py
python -B tools/check.py
```

The generator creates `I18nCatalog.java` and one class per language in `pgs/src/dev/pgs`. These files are versioned
so the Android build works offline, without depending on host APK resources.

Use `I18n.t` for fixed text and `I18n.format` for messages with data. Prefer indexed arguments (`%1$s`, `%2$d`)
when a translation may need a different order. Preserve markers, argument types, precision, and `%%`. Data passed
as arguments stays opaque. `I18n.options` is only for fixed interface lists; do not apply it to user names or data.

Keep preference codes, JSON field names, state-machine phases, URLs, commands, bitmasks, and native identifiers in
canonical form. Translate labels where they are displayed. Search fields keep the canonical key and the displayed
text separately.

## CI verification

CI rejects stale generated classes, missing/extra keys, duplicates, and incompatible format-marker changes. Tests
cover selection and fallback, persistence in a new process, account-independent preference, old-backup import,
bilingual search, preserved arguments, and invalid formats. The catalog test compiles the real tables in Java and
checks all languages after generation.

In v0.0.7 each catalog had 1,428 messages; the upstream v0.3.11 integration added 52 fixed messages across the 11
catalogs. Native diagnostic details and Root installer text may still be English.

The Android build and signing/packaging checks complement these tests. Installation, legibility, assistive-technology reading, and running the game must be observed on a device.
