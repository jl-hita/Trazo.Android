# F13.6 — Explanations, suitability of alternatives and volume parts in the app

Status: implemented on this branch, unit-tested, **not validated on a device** (Xiaomi/HyperOS check pending). It consumes the contracts of the backend pull requests 449–452 (not merged into the backend `main`): until those are merged and deployed, the server does not send these fields and the app behaves as before.

## What the user gets

* **Explanation** — on the session screen of a generated plan, each exercise has a link "Why this exercise?" that opens a bottom sheet: a short summary first (who decided, the need covered, the deciding criterion) and "Show details" for the rest. It states what the engine used, never that the exercise is the best one. Route: `GET plans/current/sessions/{sessionId}/exercises/{exerciseId}/explanation`, contract `explanation-api/1`.
* **Suitability** — in the swap popup, each alternative shows one of four labels (Matches, Close, Partial, Different) from the `suitability` field, with what is kept or lost; what the catalog cannot compare is named once as "not compared". No number, no order, no "equivalent". Older server or unknown category: the earlier similarity text is kept.
* **Volume parts** — in the muscle rows of the progress screen: the equivalent total as before, plus (when the server sends it) a link to see direct and secondary (secondary = total − direct), and always-visible notes for sets where the muscle takes part with no estimated amount and sets with unknown participation. Those sets are never in the total, never zero by assumption and never summed.

## States of the explanation (never mixed)

| State | When |
|---|---|
| Recorded | complete engine record, or a stored decision of the user |
| Incomplete | `engineRecord.complete = false`; every stored fact is still shown |
| Not recorded | engine exercise with no `engineRecord`; nothing is inferred |
| Manual plan | the plan is the user's; the route is not called (a 400 from it reads the same) |
| Unavailable | error, no connection (retry offered), unreadable answer or unknown contract |

A lapsed Premium (`access = "history"`) reads what was recorded, with one quiet line; the app adds no other access rule. Fact codes are translated in one place (`ExplanationModel`); an unknown code is kept with a fallback sentence showing its code and values.

## Tests

`ExplanationTest` (contract, every state, unknown codes, view model, offline), `AlternativeSuitabilityTest`, `VolumeBreakdownTest` (arithmetic, no double counting, misaligned or incoherent lists, old payloads) and the existing `TranslationCoverageTest`, which checks all 28 languages for every new text. Full unit suite: 505 tests, 0 failures; debug APK and the instrumented-test sources compile. Instrumented tests were not run (no device).

## Translations

75 new texts (`expl_*`, `suit_*`, `volume_*`) in the default file and the 27 translations. **All translations were written without a native review** and need one, especially: Bosnian (`bs`, currently the Croatian text), Serbian Latin, Macedonian, Basque, Galician, Arabic, and the gendered forms in Polish, Czech, Slovak, Slovenian, Croatian, Russian ("chose(-a)"). Names of the fact vocabulary the app has no word for (rule and criterion ids) are shown as the engine's own term, humanized, not translated.

## Not done / open

* Validation on Xiaomi/HyperOS and with the deployed backend.
* The explanation is only on the session screen, not in the workout screen.
* Performed volume is not implemented (audience, window and tier are an owner decision).
* Owner decisions: final wording of the four category labels; whether the entry link should be gated by Premium in the interface (the route already answers by access).


## Consolidation fixes (27 December)

* **Criteria the server really sends.** The backend names the deciding criterion with `DecisiveCriterion`; the app knew seven of its values. `Tolerance`, `TieBreak`, `UnevaluatedData` and `Undeclared` were shown through the generic humaniser (an English word in every language). They now have their own wording (`expl_crit_tolerance`, `expl_crit_tiebreak`, `expl_crit_unevaluated`, `expl_crit_undeclared`) in the default file and the 28 translations.
* **Bosnian (`bs`).** The 75 texts of F13.6 had been copied from Croatian. They were rewritten in Bosnian vocabulary (sedmica, direktne, zbir, kriterij, historija style of the rest of the file). Still without native review.
* **Contract fixtures.** `app/src/test/resources/contract/*.json` are the real answers of the explanation, alternatives and progress endpoints, written by the backend test `AppContractShapeTests` (set `TRAZO_CONTRACT_DUMP` to refresh them). `BackendContractFixtureTest` reads them with the app's own model, so a rename on either side fails in a test and not on a phone.

## Validation plan on Xiaomi/HyperOS (not done; needs the device and a deployed backend)

Preconditions: a closed-test build carrying this branch, a backend carrying the explanation route and `plan_engine_facts`, a Premium account with a plan generated after that backend, a Premium account whose plan was generated before it, a lapsed-Premium account, a manual-plan account and an account with a plan from an older server.

1. **Entry and states.** Session screen → "Why this exercise?" on an engine exercise (recorded), on an exercise of the older plan (not recorded), on a swapped exercise (the user as author, no engine reasons), on an added exercise, on a manual plan (no link) and with a lapsed Premium (read-only note). Check that the five states never share a banner.
2. **Bottom sheet.** Open, scroll, drag down, back button, rotate, split screen, dismiss while loading, reopen after an error. The details toggle must survive rotation.
3. **Long text and scale.** Font scale 1.3 and the largest, display size largest, the longest languages (German, Finnish, Greek) and right-to-left (Arabic). No clipped words, no overlapping rows, no unreachable buttons.
4. **Accessibility.** TalkBack reads the link, the sheet title, each section and the toggle state; the 48 dp target of the link and the toggle; contrast of the incomplete / not-recorded notes in the dark and light themes.
5. **Loading and errors.** Airplane mode (retry shown, nothing invented), 404 after a plan change, 5xx, a slow network.
6. **Swap popup.** Alternatives with each category (matches, close, partial, different), the not-compared line, a pair with a lost muscle, and an older server (no suitability: the earlier text must appear).
7. **Volume.** Progress tab for a muscle with a direct part, with secondary credit, with participation-without-magnitude and with unknown participation: direct + secondary = total, the two notes visible without the toggle, nothing shown as zero.
8. **History.** Explanation of a past session after a swap, after a change of days and after a regeneration: the author and the chain must say who decided each step.
9. **Languages.** One pass in Spanish, English and one right-to-left and one Slavic language, looking for untranslated or technical words (any raw code or English word in the explanation is a defect).


## A server that does not offer explanations yet

An older server (or one not yet carrying the F13 route) answers 404 with no problem code; a session it does not know answers 404 with `session_not_found`. The app tells them apart: with no code the sheet says the server does not offer explanations yet (`expl_state_unsupported`, no retry button) and the entry link is not shown again in that session screen. Covered by `ExplanationTest`.
