# Small phone, large text, keyboard, sun

T438 (ROAD-15 step 18), 01/01/2027. Measured by a robot, not by people: `frontend/e2e/stories/438-small-large-keyboard.mjs`
(94 pages, 360 px, each page three times) and `hydra_v0/test/features/large_text_test.dart` (every page of the app, three languages).

| What was measured | Before | After |
|---|---|---|
| A page wider than a phone of 360 px | 0 | 0 |
| A page too wide, or words cut, with the text twice as large | 15 pages | 0 |
| The keyboard is on a control and nothing shows it | links, lists, dates, lines of a table, tabs | 0 |
| Words too pale (4.5 to 1; 3 to 1 for large words and a button that is off) | every button that is off (2.4), « D'accord » (4.3), « Page non accessible » (2.8) | 0 |
| The app in French, Arabic and English, text twice as large | two titles cut | 0 |

Seen as gérant, finance and conducteur. Not seen: with a screen reader, on a real phone, in real sun (T397 stays todo).

## Rules for a new page
1. **Off is grey, never pale.** No `opacity` on a button that is off: `--hy-ground`, `--hy-ink-2`, `--hy-line`, as `hydra-button`.
2. **The mark of the keyboard is written once**, in `src/styles.scss`. Do not write `outline: none` without another mark.
3. **A row of buttons or figures wraps** (`flex-wrap: wrap`); a grid column is `minmax(0, 1fr)`. An amount is never broken: its box goes under the other.
4. **The colour is on the sign and the edge, the words are dark.** Green words on soft green are not read in the sun.
5. Play the story with `PAGES=/my-page` before the pull request.

## Left as it is
- With the text twice as large the names of the bottom bar break in two lines (« Chant-iers »): the picture above says it.
- The website is in French. Arabic, from right to left, is the phone app.
