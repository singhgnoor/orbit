# (e) Sleep dial gesture math

**Frame.** The dial is 248dp with centre `c`. 00:00 sits at 12 o'clock and time runs clockwise. In screen coordinates (y points down):
- minute → angle: `θ(m) = m / 1440 · 2π − π/2`;
- handle position: `c + r · (cos θ, sin θ)`, where `r` is the track's mid-radius;
- `drawArc` start (degrees from 3 o'clock, clockwise): `m / 1440 · 360 − 90`; sweep: `duration / 1440 · 360`.

**Touch → minute** (spec M6): `angle = atan2(y − c.y, x − c.x)` and `m = ((angle + π/2).mod(2π)) / 2π · 1440`, snapped to the nearest 5. This is a pure function, `DialMath.minuteAt(dx, dy)`, and it's unit-tested at the four cardinal points and on both sides of 12 o'clock.

**Picking a handle.** On `onDragStart`, measure the distance to both handle centres. The nearest one within 28dp is captured for the whole gesture. If neither is within 28dp, the gesture is ignored and the arc doesn't jump. A tap that isn't on a handle confirms the guess, the same as a tap outside the dial.

**Crossing midnight without jumps.** Each move computes the new snapped minute `m'`, then the signed shortest delta `d = ((m' − m + 720).mod(1440)) − 720`, and applies `d` to the captured handle's `LocalDateTime`. Times stay unwrapped instants, so 23:55 → 00:05 is +10 minutes, not −1430.

**Duration clamp (1–16 h).** After applying `d`, `duration = wake − bed`. If it falls outside 60…960 minutes, the dragged handle is held at the limit and the other handle never moves. This is the calmest behaviour: nothing slides out from under the finger.

**Which date it lands on.** Wake keeps its date unless it's dragged. When the drag ends, the entry's `date` is recomputed with `DayClock.today(wakeAt)`. If that differs from the stored key (a rare edge case of dragging the wake time across 04:00), the row moves in a single transaction, so there are never duplicates.

**Live feedback.**
- The arc, the centre duration, the two pills and `SleepScore` all derive from one `DialState(bed, wake)` held in `rememberSaveable`. That survives rotation and process death (bug row 6).
- The score is a pure function evaluated in composition, so at most once per frame.
- The DB write happens on drag end only.

**Haptics.** `CLOCK_TICK` fires whenever `floor(minuteOfDay / 15)` changes during the drag. It's skipped when the minute didn't change.

**Hour labels.** Labels 00/06/12/18 sit at `θ(h·60)` on the tick radius. The label nearest the dragged handle (within 45 minutes) animates to text/secondary.

**Accessibility.**
- Each handle has `semantics { customActions "+5 min" / "−5 min" }`, which uses the same clamp path as dragging.
- The pills open an OrbitTheme time picker as the non-drag alternative.
- The content description reads "Bed 01:10, woke 08:05, 6 hours 55 minutes asleep".

**Animations off.** With `ANIMATOR_DURATION_SCALE == 0`, the label colour and the score count-up snap. Dragging is unaffected because it's direct manipulation.
