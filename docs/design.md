# App design specification

Sizes are in dp. `rem` is the system font size (16 at 100 %), so text grows with the phone's setting.
"cap" is the largest a text may get where there is little room.

## 1. Principles

- Light cards on a slightly darker ground. No outlines or shadows on cards. Only what floats has a shadow.
- What a card is about stands above it, not inside.
- Everything important is near the thumb: main navigation, actions, questions and sheets come from below.
- One thing per page may stand out in full accent colour. Everything else is calm.
- One action per row. Facts are text, not badges.
- Nothing is shown that is empty or cannot be used.
- Nothing jumps: what is loading takes its place from the start.

## 2. Colour

### Neutrals and states

| Token | Light | Dark | Used for |
|---|---|---|---|
| bg | #eaf0ee | #0f1414 | ground of every page, bars, sheets |
| surface | #fcfefd | #1a2120 | cards, fields on the page, dialogs, floating bars |
| surface-2 | #e1e8e6 | #252c2b | fields on a card, tracks, quiet number bubbles |
| pressed | #d5dedb | #303837 | anything under a finger |
| border | #d6dedb | #2f3736 | field outline, divider |
| border-control | #6f7976 | #899390 | switch, radio, tick, sheet handle |
| text | #171d1c | #dee4e2 | text |
| muted | #4a5452 | #bec9c6 | second line, hints, inactive icons |
| ok | #1f6b3a | #6fcf8f | done |
| warn / warn-bg | #7a4f08 / #f7efdb | #e0b35a / #2b230e | notice |
| danger / danger-bg | #b3261e / #fbe9e8 | #ffb4ab / #3b1614 | error, deleting |
| overlay | #14120e, 50 % | #000000, 63 % | dims the page behind sheets and dialogs |
| shadow | #0b2a28, 22 % | #000000, 50 % | below what floats |

### Accent: the user picks one of nine, Teal is the default

| Name | accent light | accent dark | soft light | soft dark | accent-text light | on accent, dark |
|---|---|---|---|---|---|---|
| Teal | #0b5f5b | #84d5ce | #cbe8e4 | #1f4e4b | #094f4c | #213534 |
| Green | #2c6e31 | #9ad79f | #cdebce | #1d5126 | #255c29 | #263628 |
| Blue | #1d5fb4 | #a4c9fa | #d5e3ff | #104784 | #184f96 | #29323e |
| Indigo | #4a4fc4 | #bfc2ff | #e1e0ff | #33389a | #3e42a3 | #303040 |
| Purple | #7a3fb0 | #dabaff | #f0dbff | #5f2a8f | #663593 | #372e40 |
| Pink | #ad2f5d | #ffb1c8 | #ffd9e2 | #7f2545 | #90274d | #402c32 |
| Brick | #9c401d | #ffb596 | #ffdbcd | #78310f | #823518 | #402d26 |
| Gold | #755900 | #e8c661 | #ffdf94 | #584400 | #624a00 | #3a3218 |
| Grey | #4a463f | #cbc6bd | #e7e2d9 | #494640 | #3e3a35 | #33322f |

- On accent: white in light, the last column in dark.
- accent-text (text and icons on soft, links, card titles): the column in light, *soft light* in dark.
- header (the one strong card): *accent light* in light, *soft dark* in dark, always with white text.
- Pressed accent button: brightness (HSV value) divided by 1.2.
- Theme: system, light or dark. System is the default.

## 3. Type

The system's font. Weights 400, 500, 600, 700.

| Use | Size | Weight | Cap |
|---|---|---|---|
| Large figure | 2.25rem | 700 | |
| Title of a main page | 1.625rem | 700 | 30 |
| Title of a sheet | 1.375rem | 700 | 28 |
| Title of other pages | 1.25rem | 700 | 26 |
| Title of a dialog, empty state | 1.25rem | 700 / 600 | |
| Heading in a page | 1.0625rem | 600 | |
| Text, name of a row | 1rem | 400 / 600 | |
| Button | 1rem | 600 | 19 |
| Segment, message, banner | 0.9375rem | 400 to 700 | 17 (segment) |
| Card title (accent-text) | 0.875rem | 700 | |
| Muted text, chip | 0.875rem | 400 / 500 | 18 (chip) |
| Second line of a row | 0.8125rem | 400 | |
| Name inside a field | 0.75rem | 600 | |
| Label in the bottom bar | 0.75rem | 500, chosen 700 | 12 |

One line ends with "…". Hints and explanations wrap.

## 4. Shape and space

| Token | Value | Used for |
|---|---|---|
| round | 20 | cards, search bar, action bar, banner |
| radius | 14 | buttons, fields, rows, messages |
| small | 10 | chips, chosen segment, small header buttons |
| sheet, dialog | 28 | sheet: upper corners only |
| bottom bar | 24 | |
| control | 48 | smallest height of anything to tap |
| pad | 16 | margin of pages and cards |

- Lists and floating bars have a margin of 12 to the screen's edge.
- Between blocks: 12 normally, 14 in forms, 16 on the start page. In a card: 12, or 0 to 4 between rows.
- Card titles are indented by 6, with 8 below.
- Shadows (offset down / blur): bottom bar 3 / 16, floating pill 2 / 12, message 2 / 8.

## 5. Icons

- 24 × 24, line only, stroke 1.8, round caps and joins, one colour, no fill:
  `<svg viewBox="0 0 24 24" fill="none" stroke="#000" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">`
- 18 in chips and beside names, 22 in fields, 24 elsewhere, 26 in the add button.
- **Icon tile**: icon on a square with corners of 30 % and the icon at 55 % of its size. The ground is the icon's colour
  at 12 % (dark: 20 %). 40 in rows, 36 in counting rows, 52 for the account, 96 for empty states.

## 6. Structure

### Main pages
- Four, in a floating bar with **+** in the middle. + opens a sheet with everything that can be added.
- Bar: 68 high, up to 520 wide, 12 from the sides, 8 above the safe area, on surface. The page ends 84 above the safe area
  and fades into bg over its last 20.
- Tab: icon 24 above its label. Chosen: icon in accent, label in accent-text, and a line of 24 × 3 below that grows from its
  middle. Others muted. Number bubble at the icon's upper right.
- Add button: 50 × 50, corners 17, accent.
- Tapping the chosen tab scrolls to the top. The bar hides behind the keyboard.
- **On its side** (wider than high, height below 560): the bar stands at the left, 80 wide, 8 from top and bottom. The page
  begins 96 from the left.

### Bars at the top
- Main page: 64 high, on bg, title at the left (18 in), icon buttons at the right (12 in), settings last. A number bubble may
  follow the title.
- Other pages: 64 high, back button (48, on surface) at the left, title, up to four icon buttons.
- Below it a busy line of 3. It always takes its place, and shows only after 150 ms: a running piece of 30 %, or the real share.

### Bars at the bottom of other pages
- Form: one or two buttons side by side, the primary one at the right, padding 16 (8 at the top).
- One item: a bar of 60 on surface, corners 20, 12 from the sides, with four tools: icon above a 0.75rem label.

### Start page, from top to bottom
1. Search bar, 54 high, on surface.
2. Two number cards side by side. The one that needs attention uses *header*.
3. Up to five quick actions: 56 × 56, corners 18, soft ground, label below.
4. Cards with lists. The user chooses which, and their order.
5. A shelf of the latest items that scrolls sideways, 132 wide each.
6. A muted line with the state of the last sync.

## 7. Components

**Button**: 48 high, corners 14, icon and text centred, gap 8. Primary: accent. Normal: soft ground, accent-text. Danger:
danger-bg, danger. Disabled: 45 % opacity. One primary button per page.

**Icon button**: 48 × 48, no ground until pressed. Disabled: 35 %.

**Field**: filled, corners 14, border 1, with focus 2 in accent. Its name stays inside at the top (0.75rem, 600). Height 2.25rem + 24,
without a name 52. Text 14 from the side. Surface on the page, surface-2 on a card. A hint stands below.

**Pick field**: looks like a field and opens a list. Icon at the left, arrow down at the right, or × if it can be cleared. Filled: border
in accent at 50 %.

**Card**: surface, corners 20, padding 16. Title above it, with an optional word at the right such as "Show all".

**Row that leads somewhere**: at least 60 high, icon tile 40, name (600), muted second line, arrow 18. Gap 14.

**Counting row**: 52 high, tile 36 or a colour square, name, number in a bubble. Optional bar of 4 for its share.

**Chip**: 38 high, corners 10, surface with border. Active: soft ground, no border. Up to 230 wide.

**Segments**: 48 high, corners 14, surface-2. The chosen part is a surface tile with corners 10 that slides.

**Switch**: 48 × 28. Off: border 2, knob 14. On: accent, knob 20. Text at the left, the whole row can be tapped.

**Radio**: 22, border 2, dot 12. **Tick**: 26, round, accent with a check.

**Number bubble**: height 1.65 × font size, fully round, weight 700. Accent for what is open, surface-2 for plain counts.

**Tag**: 22 high, fully round, 0.75rem, its own colour with readable text, up to 140 wide.

**Banner**: corners 20, warn-bg or danger-bg, padding 14, up to two buttons.

**Message**: near the lower edge, on the text colour with text in bg, corners 14, up to 460 wide. 5 seconds, 8 with an action such as
"Undo". One at a time.

**Dialog**: 12 above the lower safe area, up to 440 wide, corners 28, padding 20, surface. Title, text, two buttons, the confirming one at the
right.

**Sheet**: from below, up to 560 wide, corners 28 at the top, on bg, at least 64 of the page stays visible. Handle 36 × 4, title at the left,
"Clear" and "Done" at the right where needed. It closes by pulling, tapping outside, or back.

**Sheet row**: 60 high, padding 20, icon tile 40. Chosen: soft ground and a check.

**Tiles in the add sheet**: two in a row, gap 10, surface, corners 20, padding 14: icon tile, name, hint.

**Calendar**: like a dialog, up to 400 wide. Weeks begin on Monday. Day: 42, corners 32 %. Chosen: accent. Today: border in accent.
Chips "− Year", "+ Year", "Today".

**Empty state**: centred, icon tile 96, heading, one muted sentence that says what to do, and a button if there is something to do.

**Lock screen**: bg, icon tile 96 with a lock, "Locked", primary button.

### List of items
- Items lie together on one card per group (month, first letter, or whatever they are sorted by). The group's name stands above in
  accent-text. The first and last row have the card's corners.
- Row with picture: at least 112 high. Picture 62 × 84, corners 6, 14 from the edge. Text begins at 92: name (1rem, 600), who (0.875rem), date and
  type (0.8125rem, muted, separated by " · "), tags.
- Compact row: no picture, text begins at 16.
- Divider: 1, border, from where the text begins to 16 before the edge.
- As pages: at least two columns, about 190 wide, gap 10, large picture above the name.
- Lists with more than 30 items and four screens show a handle at the right while scrolling: 6 wide, 12 when held, with a bubble that says where one is.
  It fades after 1.4 s.

## 8. Motion

| What | Time |
|---|---|
| Answer to a finger (ground, border) | 90 ms |
| Part of a page changes (switch, segment, bar) | 200 ms |
| Page or sheet comes | 280 ms |
| Page or sheet goes | 200 ms |

- Curve: `cubic-bezier(0.2, 0, 0, 1)`. For what follows a finger and is let go: `cubic-bezier(0.1, 0.5, 0.2, 1)`.
- Deeper page: comes 48 from the right. Back: 48 from the left. Same level: 14 from below. The old page is gone at once.
- Sheets slide in from below while the page is dimmed. Dialogs rise by 24 and fade in. Messages rise by 16.
- No frame counts for more than 34 ms, so a slow first frame does not swallow the movement.
- With "Remove animations" in the system nothing moves.
- What is on its way out takes no taps.

## 9. Fingers

| Gesture | Does | Counts from |
|---|---|---|
| Push a row to the right | done with it, with undo | 140, or 35 % of the width, or a flick of 50 |
| Hold a row | selects it | 400 ms |
| Swipe an opened item sideways | next or previous one | 90, or a flick of 40 |
| Pull a page down at its top | sync | 110 |
| Pull a sheet down | closes it | 140, or 30 % of its height, or a flick of 30 |

- A sideways gesture begins after 8 and only if it goes 1.5 times as far sideways as down. A flick is shorter than 250 ms.
- A movement of 12 or more is no tap.
- Gestures never delay scrolling. Each can also be done with a button.
- Short vibration when something is selected by holding, and when letting go would do something.

## 10. Behaviour

- The screen never waits: reading, writing and network run beside it. A tap answers with the next frame.
- Settings count at once, without a save button. Forms have one, and ask before unsaved input is lost.
- Pages are where they were left when one comes back.
- What finishes late shows a message, and never takes the user to another page.
- Prefer undo to a question. Ask only before what cannot be undone.
- Back leads one step up, then to the start page, then out of the app.

## 11. Words

- Short and plain. Sentence case. No exclamation marks.
- Buttons say what happens, with numbers: "Show 12 documents", "Save 2 pages".
- Errors say what is wrong and what to do.
- Second lines say what is behind a row: "Notifications – New documents and deadlines".

## 12. Has to work

- From 320 wide, on its side, and with text at 150 %. Nothing is cut off or covered.
- Clear of camera hole, system bars and keyboard. Grounds go on to the edge of the glass.
- In light and dark, with all nine accents.
- Every control has a role, a name and a state for screen readers.
- Touch areas of at least 48, also where the picture is smaller.

---

## How noteket uses it

Everything above is the specification as it was given. This is what noteket made of it.

- **In code**: colours, type, sizes and shapes in `ui/Theme.kt`, controls in `ui/Parts.kt`, movement in `ui/Moves.kt`, gestures in `ui/Fingers.kt`, the bar and
  messages in `ui/Frame.kt`.
- **Main pages**: Home, Diary, Planner, Pets, with "Add" in the middle of the bar. The number on the bar is what is due.
- **Start page**: search, what does not work, two numbers, quick actions, and then the parts, whose order can be changed in the settings. What was written lately is the shelf at the end.
- **Colour of a pet**: each pet may have one of the nine accents, and its pages use it.
- **Pictures of pets** have the shape of a tile, and so has the frame in which they are cut out.

No counterpart in noteket, so left out:

- Sync, pulling a page down for it, and accounts: nothing leaves the phone.
- Holding a row to select it, and actions for several rows at once: there is nothing in the app to do with several entries.
- A list of entries "as pages": only the pictures of a pet are shown that way.
- Radio buttons, and "Clear" and "Done" on sheets: segments and chips do this here, and count at once.
