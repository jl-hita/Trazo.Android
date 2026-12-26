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
