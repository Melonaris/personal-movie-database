# Entry Ranking by Rounds of 5: Implementation Spec

This document describes how to rank a growing set of **entries** using one person's judgments. Each **round**, the person sees 5 entries and puts them in order from best to worst. The system decides which 5 entries to show and turns every ordering into a rating per entry. It is written so that a developer or a coding agent can implement it in any application without further context.

Everything here was chosen and tuned by simulation (see [Evidence](#11-evidence-and-expected-behaviour)). Section 12 lists alternatives that were tested and rejected, so they don't get re-introduced by accident.

---

## 1. Overview

```
            ┌─────────────────────────────────────┐
            │ 1. PICK 5 ENTRIES                   │
            │    new entries first (spread round) │
            │    otherwise a settle round         │
            └──────────────────┬──────────────────┘
                               │ 5 entries
                               ▼
            ┌─────────────────────────────────────┐
            │ 2. THE PERSON ORDERS THEM           │
            │    best → worst                     │
            └──────────────────┬──────────────────┘
                               │ ordering
                               ▼
            ┌─────────────────────────────────────┐
            │ 3. GLICKO-1 UPDATE                  │
            │    ordering → 10 duels → new rating │
            │    and uncertainty for all 5        │
            └──────────────────┬──────────────────┘
                               │
                               └──── back to 1
```

* Users see a **score** from 0.0 to 10.0 per entry (section 8), with a **certainty** in percent on hover (section 8.1). Lists are sorted by score. There are **no rank numbers**.
* Entries with 0 rounds are **unranked**: they have no score, and they are left out of every other entry's score.
* Entries can be added at any moment. A new entry is always in the next round.
* Only **watched** entries (at least one watch log) take part. Watchlist entries are ignored until they are marked as watched (section 3.1).
* Two phases, decided by a simple check rather than a stored switch (section 14): while any entry has fewer than 6 rounds, the person does a few rounds on the first visit of each day (**build-up**). Once every entry has 6 or more, the daily visit has no rounds, and each new entry gets up to 6 rounds right after it is created (**maintenance**). During build-up a new entry gets just 1 round right away; the daily rounds do the rest.

---

## 2. Terms

| Term | Meaning |
|---|---|
| **Entry** | One item being ranked. |
| **Round** | One task for the person: order 5 entries from best to worst. |
| **Rating (r)** | Glicko rating. Higher is better. Starts at 1500. |
| **RD** | Rating deviation: how uncertain the rating is. Starts at 500, shrinks with every round. |
| **Rounds (of an entry)** | How many rounds the entry has been part of. |
| **New / unranked entry** | An entry with 0 rounds. It has no score and is left out of all score calculations. |
| **Ranked entry** | An entry with at least 1 round. It has a score. |
| **Watchlist entry** | An entry with no watch log yet (not seen). It takes no part in ranking at all (section 3.1). |
| **Eligible entry** | A watched entry (at least one watch log). Only eligible entries are picked, scored and counted. |
| **Score** | The value shown to users, 0.0–10.0 with one decimal (section 8). |
| **Certainty** | How settled an entry's score is, 0–99 % (section 8.1). |
| **Spread round** | A round that places new entries roughly, by comparing them with entries from across the whole list. |
| **Settle round** | A round that refines positions by comparing an entry with entries of similar rating. |

---

## 3. Data model

### Entry

| Field | Type | Initial value | Notes |
|---|---|---|---|
| `id` | any unique id | – | |
| `rating` | float | `1500.0` | Glicko rating. |
| `rd` | float | `500.0` | Glicko rating deviation. |
| `rounds` | int | `0` | Number of rounds this entry has been part of. |
| `created_at` | timestamp | now | Only for display and auditing. |

### Round entry (one row per entry per submitted round; this is the raw data)

Only **submitted** rounds are stored. A round that was picked but never submitted leaves no trace. Each submitted round is 5 rows in one table, `round_entry` (this app, step 32: a permanent delete can shorten a stored round to 2 to 4 rows, section 9):

| Field | Type | Notes |
|---|---|---|
| `round_id` | UUID | The same for all rows of one round. Random, not sequential (section 15.5). Unique per round, so the same round can't be submitted twice. |
| `entry_id` | entry id | |
| `place` | int 1–5 | Place 1 is best. Tied entries share a place, e.g. places 1, 2, 2, 4, 5 (section 6.1); a shortened round is numbered over its own rows (1, 2, 2, 4). |
| `submitted_at` | timestamp | The same for all rows of one round. Gives the order for replays; round ids are random, so they don't. |

Constraints: primary key `(round_id, entry_id)`; a submit writes exactly 5 rows per `round_id`, in one transaction together with the rating update. In this app (step 32) a stored round has 2 to 5 rows: a permanently deleted entry's rows go with it, a round left with one row is deleted, and the places of the others are renumbered (section 9). If several users each rank their own list, add `user_id` here and move `rating`, `rd` and `rounds` from the entry to a per-user table `(user_id, entry_id, rating, rd, rounds)`.

No separate round table is needed: the only round-level value, `submitted_at`, is on the rows. The display order isn't stored; it is random (section 5.3), and the algorithm never uses it.

**Duels are derived, not stored.** The 10 duels of a round follow fully from the 5 places (fewer for a shortened round: 6 for 4 rows, 3 for 3, 1 for 2). When they are needed, for example for "which entries was this compared with", use a view:

```sql
CREATE VIEW round_duel AS
SELECT a.round_id, a.entry_id AS entry_a, b.entry_id AS entry_b,
       CASE WHEN a.place < b.place THEN 'win'
            WHEN a.place = b.place THEN 'draw' ELSE 'loss' END AS outcome_for_a
FROM round_entry a
JOIN round_entry b ON a.round_id = b.round_id AND a.entry_id < b.entry_id;
```

Don't make a duel table the source of truth: it doubles the rows, can contain contradictions that an order can't, and Glicko needs all 10 duels of a round at once anyway (section 6).

Keeping all rounds lets you recompute every rating from scratch, for example after changing a parameter or fixing a bug (replay the rounds ordered by `submitted_at` through section 6).

### Picked but not yet submitted rounds: a signed token instead of storage

Because nothing is stored before the submit, the server needs another way to check that a submitted result belongs to a round it actually picked. Otherwise a buggy or manipulated client could submit any 5 entries, including full entries in normal mode (section 15).

* When the server picks a round, it creates a new `round_id` and returns the 5 entries together with a **round token**: a signature (for example HMAC-SHA256 with a server secret) over `round_id`, the 5 entry ids, the mode, the user and the time it was issued.
* On submit, the client sends the token back with the places. The server accepts the round only if:
  * the signature is valid;
  * the submitted entries are exactly the 5 in the token, each with a place, following the numbering of section 6.1;
  * the token's mode is the current mode (section 15.3) and its user is the current user;
  * the token is not older than `ROUND_TOKEN_MAX_AGE` (suggested 24 hours);
  * the `round_id` has not been stored yet (the unique key rejects a second submit).
* Then, in one transaction: apply the Glicko update (section 6) and insert the 5 `round_entry` rows.

### 3.1 Watchlist entries are not ranked

Entries can be added to a watchlist before they have been seen. They can't be judged, so **only entries with at least one watch log are eligible** for ranking. `watched` is derived from the watch logs (`watch_log_count > 0`); it is not a separate field to maintain.

* **Watchlist entries are ignored everywhere in this spec:** they are never picked for a round, have no score, are left out of every other entry's score, don't count toward the 5-entry minimum, and don't keep the application in build-up (section 14). In lists they show no score and no "Unranked"; they simply aren't part of the ranking.
* **Becoming watched counts as "added" for ranking.** When the first watch log is added, the entry starts at `rating = 1500`, `rd = 500`, `rounds = 0` and gets the rounds of section 14.2 right away. An entry created directly as watched gets them right after creation.
* **Watched again later:** more watch logs change nothing for the ranking.
* **All watch logs removed again:** treat it like removing an entry (section 9). It leaves the ranking, its past rounds are kept, and its rating, RD and round count stay stored. If it is watched again later, it comes back with those values instead of starting over.

---

## 4. Parameters

| Name | Value | Meaning | Tested range |
|---|---|---|---|
| `K` | **5** | Entries per round. | Fixed. All results assume 5. |
| `R0` | **1500** | Starting rating. Only differences matter, so any value works if used consistently. | – |
| `RD0` | **500** | Starting uncertainty. | 200–1000. 500 was never measurably worse than the best value at any list size. 350–700 is acceptable. Avoid 200 (too sluggish) and 1000 (too jumpy). |
| `SETTLE_AFTER` | **1** | An entry leaves the spread phase after this many rounds. | 1–8. 1 is best; every extra spread round makes the result worse. |
| `SPREAD_SEEDS` | **2** | New entries per spread round. | 1 or 2. 2 is better for the whole list. |
| `POOL_MIN` | **15** | Minimum candidate pool size for spread fillers. | Not tuned. |
| `NEAR` | **8** | Settle rounds choose their 4 fillers from this many closest ratings. | Not tuned beyond 4 vs 8. 8 with "fewest rounds first" prevents some entries piling up rounds. |
| `GOOD_ROUNDS` | **6** | An entry counts as settled once it has this many rounds. Daily rounds happen only while some entry in the current mode is below it (section 14.1). | 4, 6 and 8 compared (section 10). |
| `NEW_ENTRY_ROUNDS` | **6** | Rounds offered right after an entry becomes eligible, each one including it, when every other entry already has 6+ rounds; otherwise 1 round (section 14.2). | 1–8. Placement improves up to about 6 rounds, then flattens (section 11). |
| `DAILY_ROUNDS` | **3** | Maximum rounds per day's first visit during build-up (section 14.1). | Product choice, not simulated. |
| `BREAK_EVERY` | **8** | Break reminder interval in "Rank entries" (section 14.3). | Product choice, not simulated. |
| Glicko `c` (RD growth over time) | **0** | Entries don't change over time, so uncertainty never grows back. | – |
| Ranking key | **rating** | Never rank by `rating − 2·RD`; that was worse in every test. | – |

---

## 5. Picking the 5 entries for the next round

Requires at least 5 entries in total. Ties are always broken randomly, so draw one random number per entry at the start of each pick and use it as the last sort key.

### 5.1 Spread round (if any entry has fewer than `SETTLE_AFTER` rounds, i.e. 0 rounds)

1. **Seeds:** take up to `SPREAD_SEEDS` (2) new entries, chosen randomly among the new ones.
   * FIFO by `created_at` is an acceptable alternative that guarantees a fair wait. It was not simulated.
2. `need = 5 − number of seeds` (3, or 4 if only one entry is new).
3. **Order** all entries (including unranked ones, which sit at 1500) by rating, ascending. An entry's **position** is its index in that order, `0 … n−1`.
4. **Candidate pool:** every entry except the seeds, sorted by `rounds` ascending (random tie-break). Keep the first `max(POOL_MIN, 3·need)`. These are the least-compared entries.
5. **Spread across the list:** split the positions into `need` equal slices. For slice `i` (0-based) the target position is `t_i = (n − 1) · (i + 0.5) / need`. For each slice in turn, pick the pool entry whose position is closest to `t_i` and that was not picked yet.
6. Round = seeds + fillers.

Result: a new entry meets entries from the bottom, middle and top of the list, so one round places it roughly. The fillers are the entries that need rounds most, so they benefit too.

### 5.2 Settle round (no entry has 0 rounds)

1. **Seed:** the entry with the fewest rounds (random tie-break).
2. **Near set:** the `NEAR` (8) other entries with ratings closest to the seed's rating, measured by `|rating − seed.rating|`.
3. **Fillers:** of the near set, the 4 with the fewest rounds. Break ties by smaller rating distance.
4. Round = seed + 4 fillers.

Result: every round compares entries that are hard to tell apart (close to 50:50), which is where a round teaches the most. A misplaced entry produces surprising results against its wrong neighbours, so it moves quickly.

### 5.3 Presentation

* Show the 5 entries in a **random order**, not in the order they were picked, so the person isn't nudged by position. This was not simulated, but it is standard practice and harmless.
* Don't show ratings or ranks during the round. They would bias the judgment.

### 5.4 Properties to expect

* A new entry is always part of the very next round. When many entries arrive at once, they are worked off at 2 per round.
* Round counts stay close together: in tests the most-shown entry never had more than about 2 rounds more than the least-shown. There is no hard cap and none is needed.

---

## 6. Applying a result: Glicko-1 update

The person's order of 5 entries becomes **10 duels**: every entry beat every entry placed below it. All 10 duels are applied as **one Glicko rating period**: every entry's update is computed from the **values before the round**, then all 5 are written at once.

### Constants and helper functions

```
q    = ln(10) / 400                         ≈ 0.0057565
g(RD) = 1 / sqrt(1 + 3 · q² · RD² / π²)
E(r_i, r_j, RD_j) = 1 / (1 + 10^( −g(RD_j) · (r_i − r_j) / 400 ))
```

### Update for entry i (using pre-round values for everything)

```
for every other entry j in the round:
    s_ij = 1    if i was placed above j
           0    if i was placed below j
           0.5  if the person tied them (same place, section 6.1)
    E_ij = E(r_i, r_j, RD_j)

d²_inv   = q² · Σ_j g(RD_j)² · E_ij · (1 − E_ij)
denom    = 1 / RD_i²  +  d²_inv
r_i_new  = r_i + (q / denom) · Σ_j g(RD_j) · (s_ij − E_ij)
RD_i_new = sqrt(1 / denom)
rounds_i = rounds_i + 1
```

There is no time-based RD increase (`c = 0`), no volatility (this is Glicko-1, not Glicko-2: Glicko-2 brought no advantage because entries don't change over time) and no RD floor.

### 6.1 Ties

The person may give two or more entries the same place, for example when they genuinely can't tell them apart. Places are written with the usual competition numbering: two entries tied for second place both get place 2, and the next entry gets place 4 (1, 2, 2, 4, 5). Any number of entries may share a place, including all 5.

Glicko handles this directly: a tied pair counts as half a win for each (`s = 0.5`). Tied entries move toward each other, and every entry's uncertainty still shrinks. Nothing else changes: the round still counts as one round for all 5 entries.

Measured in simulation (200 entries, 8 rounds per entry, the person ties neighbours whose perceived difference is below a threshold):

| When the person ties | Tied neighbours per round (of 4) | Closeness at the end |
|---|---|---|
| Never | 0 | 0.984 |
| Only very close entries | about 1 | 0.985 |
| Close entries | about 1.6 | 0.985 |
| Often | about 2.7 | 0.983 |
| Almost always | about 3.5 | 0.954 |

Ties used for genuinely indistinguishable entries cost nothing and can even help slightly, because they record "these are equal" instead of a coin flip. Only heavy use loses information. So ties should be easy to make but never the default (section 16.2).

### Test vectors (check your implementation against these)

**Vector 1:** five new entries (1500 ± 500), ordered A > B > C > D > E.

| Entry | After |
|---|---|
| A | 1957.4 ± 273.0 |
| B | 1728.7 ± 273.0 |
| C | 1500.0 ± 273.0 |
| D | 1271.3 ± 273.0 |
| E | 1042.6 ± 273.0 |

**Vector 2:** mixed entries, ordered P > Q > R > S > T.

| Entry | Before | After |
|---|---|---|
| P (new) | 1500 ± 500 | 1903.1 ± 192.0 |
| Q | 1700 ± 120 | 1720.8 ± 108.5 |
| R | 1650 ± 150 | 1611.9 ± 127.2 |
| S | 1400 ± 90 | 1389.6 ± 84.6 |
| T | 1300 ± 200 | 1190.9 ± 157.7 |

Note how the new, uncertain entry P moves a lot and the well-known entry S barely moves.

**Vector 3 (tie):** five new entries (1500 ± 500) with places A 1, B 2, C 2, D 4, E 5.

| Entry | After |
|---|---|
| A | 1957.4 ± 273.0 |
| B | 1614.4 ± 273.0 |
| C | 1614.4 ± 273.0 |
| D | 1271.3 ± 273.0 |
| E | 1042.6 ± 273.0 |

B and C end exactly between where 2nd and 3rd place would have put them. If all 5 are tied, every rating stays at 1500 and every RD still drops to 273.

---

## 7. Ordering and unranked entries

* **Ranked entries** (at least 1 round) are ordered by `rating`, highest first. Ordering by score gives the same order, because the score rises with the rating.
* **No rank numbers are shown.** Users see the score (section 8). This also means nothing has to be renumbered between modes (section 15).
* **Unranked entries** (0 rounds) have **no score**. Show them separately, for example as "Unranked" or "New, not rated yet". Their internal 1500 is only a starting value for picking rounds, not information.
* **Unranked entries never influence ranked ones.** They are left out of every score calculation (section 8) and every quality measure. A ranked entry's score depends only on the other ranked entries.

---

## 8. Score from 0.0 to 10.0

The score says what share of the list the entry would beat:

```
score(i) = 10 × ( Σ over ranked j ≠ i of  1 / (1 + 10^( −(r_i − r_j) / 400 )) ) / (n − 1)
```

* The comparison set is the **ranked entries visible in the current mode** (section 15); `n` is their number. Unranked entries are never part of it, and nothing is computed for them.
* A 7.3 means the entry would be preferred over about 73% of the list.
* It can never be exactly 0.0 or 10.0, because a win chance is never exactly 0% or 100%.
* The score order always matches the rating order.
* Show one decimal.
* The score is **relative to the list**: adding many strong entries lowers the others' scores slightly.

Example with ratings 1900 / 1700 / 1500 / 1300 / 1100 → scores **9.07 / 7.20 / 5.00 / 2.80 / 0.93**.

**Cost:** `n × (n − 1)` win chances, measured at about 12 ms for 1,000 entries in a browser. Compute once per submitted round (or when displayed), not continuously. For lists far above 10,000 entries, group ratings into about 200 bins and compare each entry against the bins instead of every entry; the result is nearly identical.

Uncertainty is not mixed into the score. It is shown separately as a certainty (section 8.1).

**This app, 2026-11-30 (plan.md Feature 14 "Score"):** the value above is used as a percentile, not shown. Users see it put through a bell curve onto 1 to 10:

```
p     = clamp( score(i) / 10, 1e-12, 1 − 1e-12 )      (0.5 against an empty comparison set)
z     = Φ⁻¹(p)                                         (inverse standard normal CDF)
c     = −s × ln( (M − 1) / (10 − M) )
shown = 1 + 9 / (1 + exp( −(z − c) / s ))
```

with the median `M = 6.0` and the spread `s = 1.0` by default (`APP_RANKING_SCORE_MEDIAN`, `APP_RANKING_SCORE_SPREAD`). The middle of the list shows exactly `M`; 1 and 10 are never reached. So "a 7.3 means about 73 %" and the example's 9.07 / 7.20 / 5.00 / 2.80 / 0.93 no longer hold for what is shown: with the defaults the example shows **8.42 / 7.22 / 6.00 / 4.70 / 3.25**. The order still matches the rating order.

### 8.1 Certainty in percent

The uncertainty value RD starts at 500 and shrinks with every round. Shown as a percentage:

```
certainty = round( 100 × (1 − RD / 500) ),  capped at 99 %
```

* 0 % means "nothing known yet", higher means the score has settled. It is never 100 %, because a score is never completely certain.
* It is a readable progress measure relative to the start, not a statistical probability.
* Optionally also show a **likely range**: the score computed at `rating − RD` and at `rating + RD` against the same comparison set, e.g. "likely 6.9–7.8". (This app, 2026-11-30: both ends go through the same curve as the score, section 8; the certainty is unchanged.)

Typical values, measured in simulation:

| Rounds of the entry | Typical RD | Certainty |
|---|---|---|
| 0 | 500 | – (unranked) |
| 1 | 273 | 45 % |
| 2 | 176 | 65 % |
| 3 | 132 | 74 % |
| 4 | 108 | 78 % |
| 6 | 83 | 83 % |
| 8 | 69 | 86 % |
| 10 | 61 | 88 % |

Suggested wording for a label: below 60 % "provisional", 60–80 % "fairly settled", above 80 % "settled".

---

## 9. Operational rules

* **Adding an entry:** create it with `rating = 1500`, `rd = 500`, `rounds = 0`. If it is watched, it will be a seed in the next round, and the application asks for rounds that include it right away: up to 6 if every other entry is settled, otherwise 1 (section 14.2). A watchlist entry waits until its first watch log (section 3.1).
* **Next round:** pick it only after the previous one was submitted, because the pick depends on the latest ratings.
* **Rounds that are never submitted** (overlay closed, page reloaded, a second tab): nothing happens and nothing needs cleaning up; nothing was stored. A reload or a second tab simply gets a new pick. If two tabs both submit, both rounds count; the second one was picked from slightly older ratings, which makes no practical difference.
* **Removing an entry:** delete it from the active set. Keep its past rounds for auditing; the other entries' ratings stay as they are. (In this app that is the trash and the loss of the last watch log, section 3.1.)
* **Deleting an entry for good** (this app, step 32; plan.md Feature 14 "Permanent delete and the rounds"): its rows leave its rounds, so recompute everything like an edited result: delete the rounds left with fewer than 2 rows, renumber the places of the shortened rounds in competition numbering over their rows (1, 2, 4, 5 becomes 1, 2, 3, 4; ties stay ties), then replay every remaining round in `submitted_at` order from the starting values. A shortened round is applied like any round (section 6) over its fewer duels; an entry left without rounds is unranked again. Picked and submitted rounds stay exactly 5.
* **Editing a submitted result:** recompute all ratings by replaying every submitted round in order from the starting values.
* **Concurrency:** if several people ever rate, this spec is not enough. Different raters disagree in different ways, and models such as Crowd-BT handle that. Everything here assumes one person.

---

## 10. When is the ranking good enough?

Accuracy depends on **rounds per entry**, not on the number of entries. The number of rounds needed is roughly `rounds_per_entry × number_of_entries ÷ 5`.

| Rounds per entry (every entry at least) | What to expect (same for 200, 500 and 1,000 entries) |
|---|---|
| **4** | Rank correlation about 0.95. About half of the entries within ±5% of their true position. True top 10% in the estimated top 15%: about 85%. A few big outliers possible. |
| **6** (recommended) | About 60% within ±5%. True top 10% in the estimated top 15%: about 92%. Top-10% outliers almost gone. |
| **8** | About 67% within ±5%. True top 10% in the estimated top 15%: about 95%. No top-10% outliers. |

Suggested stopping rule: **every ranked entry has at least 6 rounds** (`GOOD_ROUNDS`). Because round counts stay within about 2 of each other, some entries will have 7–8 by then. The same threshold turns the daily rounds off (section 14.1).

Don't promise exact positions in large lists. With 1,000 entries, even 32 rounds per entry leaves only about 60% within ±20 ranks. State goals in **percent of the list** instead.

Time estimate: one round takes a person roughly 20 seconds. For 1,000 entries, about 750 rounds (4 per entry) ≈ 4 hours; about 1,200 rounds (6 per entry) ≈ 6.5 hours. Comparing every pair would need 499,500 comparisons.

---

## 11. Evidence and expected behaviour

All numbers come from simulations with a known true order and a simulated person who sees each entry's true score (0–10) plus random noise with a standard deviation of 1 point, so entries within about a point of each other often get swapped. Each comparison below was paired: the same entries, arrivals and mistakes for every variant.

| Question | Result |
|---|---|
| Rounds of 5 vs comparing every pair (200 entries) | About 200 rounds of 5 matched the accuracy of about 1,260 pairwise comparisons in merge sort; every pair would be 19,900. |
| Scoring model | Glicko-1 beat TrueSkill in all 8 paired comparisons. Elo and simple points (Borda) were clearly worse. Bradley-Terry is comparable in accuracy but heavier to compute and refits on every round. |
| Starting RD | 500 best overall; 350–700 within noise; 200 and 1000 measurably worse. |
| Settle after 1, 2, … 8 rounds | 1 is best; accuracy drops steadily with every additional spread round. |
| Settle fillers | "8 closest ratings, 4 fewest rounds" ties "4 closest ratings" on accuracy and halves the spread of round counts. |
| 1,000 entries, 200 arriving late (200 runs) | 95% rank correlation after 747 rounds on average (701–793 in 90% of runs); every entry ended with 3–5 rounds. |
| One new entry added to a settled list (every entry at 6+ rounds; 200 and 999 entries), all its rounds including it | Median distance from its true place: about 9% of the list after 1 round, about 6% after 3, **about 3.5% after 6**; 90% of new entries within 10% after 6. Rounds 7 and 8 barely help. List size makes no difference. |

---

## 12. Tested and rejected (don't add these back)

| Idea | Why it was rejected |
|---|---|
| Elo, Borda (average finishing position) | About 0.03 worse in rank correlation. Borda especially fails because settle rounds group similar entries. |
| TrueSkill | Slightly but consistently worse than Glicko-1 here. |
| Glicko-2 | No gain: its extra volatility value is for players whose strength changes over time. |
| Ranking by `rating − 2·RD` (conservative) | Worse in every test; pushes new entries down. |
| A longer spread phase (settle after 2–8 rounds) | Every extra spread round lowered accuracy. |
| Settle with 2 seeds + 3 fillers | Ties 1 + 4 at best (when seeds are neighbours), worse otherwise, and adds a rule. |
| "Two circles" settle fillers (some close, some far) | Worse overall and worse for misplaced entries; far comparisons are too predictable to be informative. |
| Extra checks for the top N or top P% | Small gains for the top 5% only (+about 3 percentage points), slight loss for the rest, and no help with outliers. |
| Targeted outlier hunting | An outlier looks exactly like an average entry in the data, so it can't be targeted. More rounds for every entry is what removes outliers. |
| Limiting repeat pairings (never twice, at most 2, or 2 and up to 4 while results disagree) | No measurable gain at 200 or 1,000 entries up to 95% closeness; at most 2–3% fewer rounds beyond 97%. "Never twice" makes small lists (25) worse, because it forces comparisons with far-away entries. |
| Grouping rounds by genre or similarity | Strict groups become islands and give a clearly worse overall ranking. Mixed rounds (3 same-genre + 1 other) only help if cross-genre judgments are much noisier than same-genre ones, and need genre data. Kept out for now. |

---

## 13. Reference implementation (Python)

Self-contained, standard library only. Port it as-is; the test vectors in section 6 come from this exact logic.

```python
import math
import random

K, R0, RD0 = 5, 1500.0, 500.0
SETTLE_AFTER, SPREAD_SEEDS, POOL_MIN, NEAR = 1, 2, 15, 8
GOOD_ROUNDS, NEW_ENTRY_ROUNDS, DAILY_ROUNDS, BREAK_EVERY = 6, 6, 3, 8
Q = math.log(10) / 400


class Entry:
    def __init__(self, entry_id):
        self.id = entry_id
        self.rating = R0
        self.rd = RD0
        self.rounds = 0


def g(rd):
    return 1 / math.sqrt(1 + 3 * Q * Q * rd * rd / math.pi ** 2)


def pick_round(entries, rng=random, include=None):
    """Return the 5 entries for the next round (section 5).
    include: an entry that must be in the round, e.g. one that was just created (section 14.2).
    With 0 rounds it becomes the first spread seed; afterwards it is the settle seed."""
    if len(entries) < K:
        raise ValueError("need at least 5 entries")
    tie = {e.id: rng.random() for e in entries}
    by_rounds = lambda e: (e.rounds, tie[e.id])

    if include is not None and include.rounds >= SETTLE_AFTER:
        return _settle_round(entries, include, tie)              # forced entry is the settle seed

    new = sorted((e for e in entries if e.rounds < SETTLE_AFTER), key=by_rounds)
    if include is not None:
        new = [include] + [e for e in new if e is not include]   # forced entry becomes the first seed
    if new:                                                      # 5.1 spread round
        seeds = new[:SPREAD_SEEDS]
        need = K - len(seeds)
        order = sorted(entries, key=lambda e: e.rating)          # ascending
        pos = {e.id: i for i, e in enumerate(order)}
        n = len(order)
        candidates = sorted((e for e in entries if e not in seeds), key=by_rounds)
        pool = candidates[:max(POOL_MIN, 3 * need)]
        fillers = []
        for i in range(need):
            target = (n - 1) * (i + 0.5) / need
            best = min((e for e in pool if e not in fillers), key=lambda e: abs(pos[e.id] - target))
            fillers.append(best)
        return seeds + fillers

    return _settle_round(entries, min(entries, key=by_rounds), tie)   # 5.2 settle round


def _settle_round(entries, seed, tie):
    others = [e for e in entries if e is not seed]
    near = sorted(others, key=lambda e: (abs(e.rating - seed.rating), tie[e.id]))[:NEAR]
    fillers = sorted(near, key=lambda e: (e.rounds, abs(e.rating - seed.rating)))[:K - 1]
    return [seed] + fillers


def apply_result(places):
    """places: list of (entry, place) with place 1 = best. Equal places = tie (section 6)."""
    r0 = {e.id: e.rating for e, _ in places}
    d0 = {e.id: e.rd for e, _ in places}
    updates = {}
    for ei, pi in places:
        d2_inv, total = 0.0, 0.0
        for ej, pj in places:
            if ej is ei:
                continue
            gj = g(d0[ej.id])
            expected = 1 / (1 + 10 ** (-gj * (r0[ei.id] - r0[ej.id]) / 400))
            s = 1.0 if pi < pj else (0.0 if pi > pj else 0.5)
            d2_inv += Q * Q * gj * gj * expected * (1 - expected)
            total += gj * (s - expected)
        denom = 1 / d0[ei.id] ** 2 + d2_inv
        updates[ei.id] = (r0[ei.id] + Q / denom * total, math.sqrt(1 / denom))
    for e, _ in places:
        e.rating, e.rd = updates[e.id]
        e.rounds += 1


def ranking(entries):
    """Ranked entries, best first. Unranked entries (0 rounds) are excluded (section 7)."""
    return sorted((e for e in entries if e.rounds > 0), key=lambda e: -e.rating)


def _score_at(rating, others):
    if not others:
        return 5.0
    return 10 * sum(1 / (1 + 10 ** (-(rating - b.rating) / 400)) for b in others) / len(others)


def scores(entries):
    """0.0-10.0 score per ranked entry id (section 8).
    entries: the entries visible in the current mode. Unranked ones are ignored completely."""
    ranked = [e for e in entries if e.rounds > 0]
    return {a.id: _score_at(a.rating, [b for b in ranked if b is not a]) for a in ranked}


def certainty(entry):
    """0-99 % certainty for display (section 8.1). None for unranked entries."""
    if entry.rounds == 0:
        return None
    return min(99, round(100 * (1 - entry.rd / RD0)))


def score_range(entry, entries):
    """Optional 'likely between' range (section 8.1): score at rating - RD and rating + RD."""
    others = [b for b in entries if b.rounds > 0 and b is not entry]
    return _score_at(entry.rating - entry.rd, others), _score_at(entry.rating + entry.rd, others)
```

Typical use in an application (section 14):

```python
def run_round(all_entries, include=None):
    round_entries = pick_round(all_entries, include=include)
    shown = random.sample(round_entries, len(round_entries))   # random display order (5.3)
    places = ask_person_to_order(shown)   # your UI: list of (entry, place), place 1 = best, ties share a place;
    if places is None:                    # None if the overlay was closed
        return False                      # never submitted: nothing is applied or stored
    apply_result(places)                  # in one transaction with storing the 5 round_entry rows (section 3)
    return True

def eligible(entries):
    """Entries that take part in ranking: watched ones only, i.e. at least one watch log (section 3.1).
    Watchlist entries are ignored by picking, scores, needs_rounds and the 5-entry minimum."""
    return [e for e in entries if e.watched]

def needs_rounds(pool):
    """Build-up phase: some eligible entry (in the current mode) has fewer than GOOD_ROUNDS rounds (section 14.1)."""
    return len(pool) >= K and any(e.rounds < GOOD_ROUNDS for e in pool)

# Everything below works on the eligible entries only (in two-mode apps: rankable(), section 15.6).
pool = eligible(all_entries)

# 14.1 on the first visit of the day: up to 3 rounds, only while the list is still building up; checked before every round
for _ in range(DAILY_ROUNDS):
    if not needs_rounds(pool) or not run_round(pool):
        break

# 14.2 when an entry becomes eligible (created as watched, or its first watch log was added):
#      6 rounds if it is the only entry below 6 rounds (maintenance), otherwise 1; each one including it
pool = eligible(all_entries)
others_settled = all(e.rounds >= GOOD_ROUNDS for e in pool if e is not entry)
target = NEW_ENTRY_ROUNDS if others_settled else 1
while len(pool) >= K and entry.rounds < target:
    if not run_round(pool, include=entry):
        break   # closed / "Later": the entry stays below 6 rounds, so daily rounds take it up (14.1)

# 14.3 "Rank entries": one round after another until the person leaves
while run_round(pool):
    pass
```

In a web application, `run_round` is split into two requests with a round token in between (section 3):

```python
import base64, hashlib, hmac, json, time, uuid

ROUND_TOKEN_MAX_AGE = 24 * 3600
SECRET = b"..."   # server secret from configuration; never sent to the client


def issue_round(round_entries, mode, user_id):
    """GET /ranking/round: pick, then sign. Nothing is stored."""
    payload = {"round_id": str(uuid.uuid4()), "entry_ids": sorted(e.id for e in round_entries),
               "mode": mode, "user": user_id, "issued": int(time.time())}
    body = base64.urlsafe_b64encode(json.dumps(payload, sort_keys=True).encode()).decode()
    sig = hmac.new(SECRET, body.encode(), hashlib.sha256).hexdigest()
    return {"entries": random.sample(round_entries, len(round_entries)), "token": body + "." + sig}


def check_round(token, places, mode, user_id):
    """POST /ranking/submit: returns the round_id if the submit is valid, otherwise raises."""
    body, _, sig = token.rpartition(".")
    if not hmac.compare_digest(sig, hmac.new(SECRET, body.encode(), hashlib.sha256).hexdigest()):
        raise ValueError("invalid token")
    p = json.loads(base64.urlsafe_b64decode(body))
    if p["mode"] != mode or p["user"] != user_id:
        raise ValueError("token belongs to another mode or user")
    if time.time() - p["issued"] > ROUND_TOKEN_MAX_AGE:
        raise ValueError("token expired")
    if sorted(e.id for e, _ in places) != p["entry_ids"]:
        raise ValueError("submitted entries don't match the round")
    ps = sorted(pl for _, pl in places)
    if any(pl != ps.index(pl) + 1 for pl in ps):            # competition numbering, e.g. 1, 2, 2, 4, 5
        raise ValueError("invalid places")
    return p["round_id"]   # then: apply_result(places) + insert 5 round_entry rows, one transaction;
                           # the unique round_id rejects a second submit of the same round
```

---

## 14. Collecting rounds in the application

Rounds are collected in small pieces during normal use, so enough data builds up without the ranking ever becoming a chore. There are three places where the "rank these 5 entries" task appears. All three show the same **ranking overlay** (section 14.4) and use `pick_round` (section 5) to choose the entries.

Filling the list at the start is the big job (about `6 × entries ÷ 5` rounds, section 14.6). After that, keeping it up to date is cheap: about 6 rounds per new entry. The application therefore works in two phases:

| Phase | When | First visit of the day (14.1) | When an entry becomes eligible (14.2) | "Rank entries" (14.3) |
|---|---|---|---|---|
| **Build-up** | some entry has fewer than `GOOD_ROUNDS` (6) rounds | up to 3 rounds | **1 round** with the new entry | available |
| **Maintenance** | every entry has 6 or more rounds | no rounds | **up to 6 rounds** with the new entry | available, voluntary |

**Don't store a phase flag.** The phase is the result of `needs_rounds` (section 13), evaluated whenever it is needed. That way it switches back to build-up on its own when entries stay below 6 rounds: several entries added without ranking them, a person who stopped the creation rounds early, an import. It switches to maintenance again once they have caught up. Only entries visible in the current mode count (section 15.3).

### 14.1 On the first visit of each day: up to 3 rounds, during build-up only

* When the application is opened for the first time on a day (local time; until 1.4.1: right after a login), check `needs_rounds` for the entries of the current mode. If no entry has fewer than 6 rounds (maintenance), skip the overlay and go straight to the application.
* Otherwise a ranking overlay opens on top of the application.
* It asks for **up to 3 rounds in a row** (`DAILY_ROUNDS = 3`), shown one after another. A progress indicator shows "1 of 3", "2 of 3", "3 of 3".
* Check `needs_rounds` again before each round. If the last entry below 6 rounds reaches 6 earlier, the overlay closes early.
* The rounds use the normal `pick_round`. Its seed is always the entry with the fewest rounds, so daily rounds go to the entries below 6 rounds first, without any extra rule.
* After the last round is submitted, the overlay closes and the person continues to the application.
* Each round is picked only after the previous one was submitted, because the pick depends on the updated ratings.
* Don't show the overlay if fewer than 5 watched entries exist.
* Whether the person may skip it is a product decision. If a skip option is offered, the round that was shown is simply never submitted, so nothing is applied or stored.

### 14.2 When an entry becomes eligible: 1 round, or 6 if it is the only one behind

* An entry becomes eligible when it is **created as watched**, or when a watchlist entry gets its **first watch log** (section 3.1). Creating a watchlist entry triggers nothing. Below, "new entry" means the entry that just became eligible.
* Right after that, a ranking overlay opens. How many rounds it asks for depends on the other eligible entries in the current mode:
  * **Every other entry has 6 or more rounds (maintenance):** **up to 6 rounds** (`NEW_ENTRY_ROUNDS = 6`), progress "1 of 6", "2 of 6", … The new entry is the only one that needs rounds, so giving it all of them right away is exactly what the normal "fewest rounds first" rule would do anyway, just without waiting for the next days.
  * **Some other entry is below 6 rounds (build-up):** **1 round**. Forcing 6 rounds onto the new entry here would push it ahead of entries that have fewer rounds, against the "fewest rounds first" rule the method relies on. One round gives it a rough place and a score; the daily rounds (section 14.1) then share the remaining rounds fairly between all entries below 6.
  * Decide this once, when the overlay opens.
* **Every one of these rounds must include the new entry.** Call `pick_round(entries, include=new_entry)` for each:
  * Round 1 (the entry has 0 rounds): the new entry is the first seed of a spread round (section 5.1), so it meets entries from across the whole list and gets a rough place.
  * Rounds 2–6: the new entry is the seed of a settle round (section 5.2) and meets 4 of the 8 entries with the closest ratings. Each round narrows its place, much like a binary search.
  * Forcing it is needed because otherwise `pick_round` would pick other entries: random ones among several new entries, or older entries with fewer rounds.
* Why 6 in maintenance: in simulation, a new entry added to a settled list was a median of about 9% of the list away from its true place after 1 round, about 6% after 3 and about 3.5% after 6. More rounds barely helped (section 11). The rest is the person's own judgment noise.
* After the first round the entry has a rating and a score. The following rounds refine it.
* **The person can stop at any time** ("Later", close button, Escape). Submitted rounds count; the round on screen is simply never submitted. The entry then stays below 6 rounds, which puts the application back into build-up: the next days have rounds again (section 14.1), and the new entry is their first seed because it has the fewest rounds.
* Several entries in a row: the first one, if everything else was settled, gets up to 6 rounds. If it is stopped early, the next one finds an entry below 6 and gets 1 round; the next days then work both off. For bulk imports, don't open an overlay per entry; the daily rounds will work them off.
* Don't show the overlay if fewer than 5 eligible entries exist (including the new one). The entry stays unranked until there are enough.
* If the person closes the overlay before the first round is submitted, the entry stays unranked. It will be a seed in the next round anyway, because it has 0 rounds.

### 14.3 From the entry list: "Rank entries", until the person leaves

* The entry list page has an ellipsis menu (⋯) with the action **"Rank entries"**.
* It opens a ranking overlay that shows **one round after another without a fixed end**. As soon as a round is submitted, the next one appears.
* The overlay has a clearly visible way to leave (close button, Escape key, navigating away). Leaving closes the overlay; the round on screen at that moment is never submitted, so nothing changes.
* A small counter such as "Rounds this session: 12" is helpful. Optional extras: "Unranked entries: 4", "Entries below 6 rounds: 230".
* When the overlay closes, refresh the entry list so the new scores are visible.
* **Break reminder after every 8 rounds** in one session (`BREAK_EVERY = 8`, so after rounds 8, 16, 24, …): a short, friendly hint that a break is a good idea, with "Continue" as the default and "Stop" next to it. Concentration drops in long sessions; 8 rounds are about 3 minutes.

### 14.4 The ranking overlay (shared by all three)

* Shows the 5 entries of the current round in a **random display order** (section 5.3), without ratings, ranks or scores.
* The person orders them from best to worst. **Both input methods are available**: drag and drop, and clicking the entries one after another from best to worst (section 16.2).
* **Ties are allowed**: entries can share a place (section 6.1).
* On submit: check the round token, then in one transaction call `apply_result` and store the 5 `round_entry` rows (section 3); then pick the next round if the overlay continues.

### 14.5 Rules that apply to all three

* **Only submitted rounds exist.** Picking a round stores nothing; the round token (section 3) carries what the server needs to check the submit. A reload or a second tab gets a new pick.
* **Rounds that are never submitted change nothing.** No rating, uncertainty or round count is updated, and there is nothing to clean up.
* **Fewer than 5 watched entries:** none of the overlays appears, and "Rank entries" is disabled with a short explanation ("Ranking starts once you have watched 5 entries"). Watchlist entries don't count (section 3.1).

### 14.6 How fast data builds up

Each round gives 5 entries one more round. With 3 rounds per day and nothing else:

| Entries | Rounds for 4 per entry | Days | Rounds for 6 per entry (recommended) | Days |
|---|---|---|---|---|
| 200 | 160 | 54 | 240 | 80 |
| 500 | 400 | 134 | 600 | 200 |
| 1,000 | 800 | 267 | 1,200 | 400 |

During build-up every created entry brings 1 round of its own (section 14.2), which also gives 4 other entries a round. A 10-minute "Rank entries" session is about 30 rounds, worth about 10 days.

Once every entry has 6 rounds (maintenance), the daily visit has no rounds at all. The only regular work left is about 6 rounds, roughly 2 minutes, per new entry.

---

## 15. Normal mode and full mode

The application has two modes. **Full mode** shows all entries. **Normal mode** shows only entries marked as normal; entries marked as full exist only in full mode.

### 15.1 One shared rating for both modes

* Every entry has **one** rating, RD and round count, computed from **all** submitted rounds, including rounds done in full mode that contained full entries.
* This gives normal entries more data and therefore more accurate scores, and keeps the system simple.
* Normal mode shows the same normal entries in the same order as full mode; full mode simply has the full entries in between.
* Each entry has a `visibility` field: `normal` or `full`.

### 15.2 What each mode works with

| | Normal mode | Full mode |
|---|---|---|
| Entries picked for rounds | normal entries only | all entries |
| Entries shown in lists | normal entries only | all entries |
| Comparison set for scores (section 8) | ranked **normal** entries | all ranked entries |
| Unranked entries | normal entries with 0 rounds | all entries with 0 rounds |

In both modes only watched entries take part (section 3.1); the table refers to those.

The score must be computed against the entries visible in the current mode. If normal mode used all entries, hidden full entries would pull the scores down (for example the best normal entry would show 9.2 instead of about 9.9), which reveals that they exist. The rating stays shared; only the comparison set changes. So the same entry can show slightly different scores in the two modes.

### 15.3 Rules that keep full entries hidden

* **Filter on the server.** In normal mode the server picks rounds from normal entries only and never sends full entries, not even in API responses the interface ignores.
* **Show only the score and the certainty** (sections 8 and 8.1). Don't show rating values, round counts, comparison history or "last ranked" timestamps; those would reveal rounds that normal mode didn't see.
* **No rank numbers** (section 7), so no gaps or renumbering can reveal hidden entries.
* **A round belongs to its mode.** The round token contains the mode it was picked in. A submit is rejected if the mode has changed since, for example a round picked in full mode and submitted after switching to normal mode. The interface closes the overlay on a mode switch.
* The daily overlay, the creation overlay and "Rank entries" (section 14) always use the current mode.
* **The build-up check (`needs_rounds`, section 14.1) only looks at entries visible in the current mode.** Otherwise a full entry below 6 rounds would cause daily rounds in normal mode, which would hint that hidden entries exist.

### 15.4 The accepted remaining leak

Because the rating is shared, normal mode can notice two things it did not cause itself:

* scores and certainty of normal entries change after rounds done in full mode;
* a new normal entry can get a score through a full-mode round without having been ranked in normal mode.

This was reviewed and **accepted**: nothing identifies a full entry, and the score calculation is not visible to users.

### 15.5 Keep rounds as units

Every round keeps a unique, non-sequential `round_id` (for example a UUID) on all of its `round_entry` rows, and derived duels carry it too (section 3). This is needed to undo or correct a round and to replay all rounds. It also keeps a stricter separation possible later: if the leak in 15.4 ever stops being acceptable, a separate normal-only rating can be computed by replaying only the rounds whose 5 entries are all normal. Rounds are then included or excluded **as a whole**, never duel by duel, because removing only some duels of a round would leave odd counts that reveal hidden activity.

### 15.6 Reference code for the modes

Builds on section 13. An entry is an `Entry` with an added `visibility`.

```python
def visible(entries, mode):
    """Entries that exist in this mode."""
    return [e for e in entries if mode == "full" or getattr(e, "visibility", "normal") == "normal"]


def rankable(entries, mode):
    """Entries that take part in ranking in this mode: visible AND watched (sections 3.1, 15.2)."""
    return eligible(visible(entries, mode))


def pick_round_for_mode(entries, mode, rng=random, include=None):
    """Pick only from rankable entries of this mode (section 15.2)."""
    return pick_round(rankable(entries, mode), rng, include=include)


def scores_for_mode(entries, mode):
    """0.0-10.0 scores, compared only against ranked, watched entries visible in this mode (section 15.2)."""
    return scores(rankable(entries, mode))
```

`apply_result` is unchanged: every submitted round updates the shared ratings, whichever mode it was done in.

---

## 16. Frontend

The interface shows as little of the machinery as possible: a score, a certainty on demand, and an easy way to do rounds.

### 16.1 Entry list

* Each ranked entry shows its **score with one decimal**, e.g. "7.4". No rank numbers. (This app, 2026-11-30: the score of section 8's curve, between 1 and 10; shown no lower than "1.1" and no higher than "9.9", since neither end is ever reached.)
* The list is sorted by score, highest first (or by whatever the page normally sorts by, with score as an option).
* **Unranked entries** (watched, 0 rounds) show "Unranked" instead of a score and are grouped at the end or in a "New" section. They get no certainty.
* **Watchlist entries** (no watch log) show neither a score nor "Unranked". Sorting by score leaves them out or puts them after the unranked ones.
* **Hovering over (or tapping) the score** shows a small popover:
  * "Score 7.4"
  * "Certainty 78 %" (section 8.1), optionally with a label: "provisional" below 60 %, "fairly settled" 60–80 %, "settled" above 80 %
  * optional: "Likely between 6.9 and 7.8" (section 8.1)
* Don't show ratings, RD, round counts or comparison history.
* The ellipsis menu (⋯) of the list has **"Rank entries"** (section 14.3). With fewer than 5 watched entries it is disabled with the reason "Ranking starts once you have watched 5 entries".

### 16.2 Ranking overlay

* Shows the 5 entries of the round in random order, with only what is needed to judge them (for example title and thumbnail). **No score, certainty or rating inside the overlay**, because it would bias the judgment.
* **Two ways to order, both always available and combinable:**
  * **Drag and drop:** drag the entries into five place slots, 1 (best) to 5.
  * **Click in order:** click the best entry first, then the second best, and so on. Each click puts the entry into the next free place. Clicking an entry that already has a place takes it back out, and the entries after it move up.
* **Ties:** dropping an entry onto a place that is already taken puts both on that place. In click mode, a small "same place as previous" control next to a placed entry ties it with the one above. Tied entries are shown side by side on one place, and the numbering follows section 6.1 (1, 2, 2, 4, 5). Untie by dragging an entry away or using the same control again. Ties are always optional; no pre-filled ties.
* "Submit" is enabled only when all 5 entries have a place.
* Progress: "1 of 3" on the first visit of the day; "1 of 6" after creating an entry in maintenance, with a "Later" button to stop early (a single round in build-up needs no progress); "Rounds this session: 12" in "Rank entries".
* Always a clear way out (close button, Escape). Closing simply doesn't submit the round on screen; nothing is stored.
* Keyboard and screen-reader friendly: ordering must also work without a mouse, for example by selecting an entry and moving it with the arrow keys, with a key for "same place as previous".
* In "Rank entries": the break reminder after every 8 rounds (section 14.3).

### 16.3 After rounds

* No confirmation after a round, including the rounds for a newly created entry.
* After any overlay closes: refresh the list so the new scores are visible.
* In-app notifications about ranking are out of scope for this spec and will be defined separately.

### 16.4 Later, if wanted

* "Undo last round" to fix a misclick: delete or edit the 5 `round_entry` rows of that round and replay all rounds (section 9).

---

## 17. Implementation checklist

- [ ] Every new entry starts with `rating = 1500`, `rd = 500` (uncertainty) and `rounds = 0`.
- [ ] Only submitted rounds are stored: 5 `round_entry` rows (`round_id`, `entry_id`, `place`, `submitted_at`) per round, in the same transaction as the rating update (section 3).
- [ ] Duels are not stored; if needed, they come from the `round_duel` view (section 3).
- [ ] Picking returns a signed round token; a submit is accepted only with a valid, unexpired token for the same user, mode and 5 entries, and only once per `round_id` (section 3).
- [ ] `pick_round` makes a spread round whenever an entry has 0 rounds, otherwise a settle round.
- [ ] The Glicko update uses pre-round values for all 5 entries, then writes them together.
- [ ] Test vectors 1 and 2 in section 6 match to one decimal.
- [ ] Scores are computed with the formula in section 8 and shown with one decimal. (This app, 2026-11-30: then put through section 8's bell curve onto 1 to 10, median and spread configurable.)
- [ ] The displayed order of the 5 entries in a round is shuffled.
- [ ] A stopping or "good enough" rule is chosen (suggested: every entry has at least 6 rounds).
- [ ] The first visit of a day shows up to 3 rounds only while some entry in the current mode has fewer than 6 rounds, checked before every round; in maintenance it shows nothing (section 14.1).
- [ ] There is no stored phase flag; build-up vs maintenance is always computed with `needs_rounds` (section 14).
- [ ] Only watched entries (at least one watch log) take part: picking, scores, the 5-entry minimum and `needs_rounds` all ignore watchlist entries (section 3.1).
- [ ] When an entry becomes eligible (created as watched, or first watch log added), an overlay opens with rounds that each include it via `pick_round(entries, include=entry)`: up to 6 (with "Later") if every other eligible entry has 6+ rounds, otherwise 1 (section 14.2).
- [ ] An entry whose watch logs are all removed leaves the ranking but keeps its stored rating, RD and rounds for a later return (section 3.1).
- [ ] `pick_round` with `include` makes the entry the first spread seed when it has 0 rounds, and the settle seed afterwards (section 13).
- [ ] Bulk imports don't open an overlay per entry (section 14.2).
- [ ] The entry list's ellipsis menu has "Rank entries", which shows rounds one after another until the person leaves (section 14.3).
- [ ] Rounds that are never submitted change and store nothing (section 14.5).
- [ ] With fewer than 5 watched entries, no overlay appears and "Rank entries" is disabled (section 14.5).
- [ ] Entries with 0 rounds show "Unranked", have no score or certainty, and are left out of every other entry's score (sections 7, 8).
- [ ] Lists are ordered by rating (same as by score); no rank numbers are shown anywhere (section 7).
- [ ] Hovering or tapping a score shows the certainty in percent, `100 × (1 − RD / 500)` capped at 99 % (sections 8.1, 16.1).
- [ ] Every round has a unique, non-sequential `round_id` (section 15.5).
- [ ] One shared rating per entry, updated by every round in either mode (section 15.1).
- [ ] In normal mode the server picks rounds from normal entries only and never sends full entries (sections 15.2, 15.3).
- [ ] Scores are computed against the ranked entries visible in the current mode (section 15.2).
- [ ] Normal mode shows only scores and certainty: no ratings, round counts, history or "last ranked" timestamps (section 15.3).
- [ ] A round picked in one mode can't be submitted in the other: the token's mode must match (section 15.3).
- [ ] The overlay offers both drag and drop and click-in-order, in a random display order (section 16.2).
- [ ] Ties are possible in both input methods and are stored as shared places, e.g. 1, 2, 2, 4, 5 (sections 3, 6.1, 16.2).
- [ ] "Rank entries" shows a break reminder after every 8 rounds, with "Continue" as the default (section 14.3).
- [ ] No confirmation after rounds; the list refreshes when an overlay closes (section 16.3).
