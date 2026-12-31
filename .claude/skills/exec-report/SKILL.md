---
name: exec-report
description: Generate Bomp's weekly executive report from BigQuery (business / product-funnel / quality / growth / performance), delivered in Spanish. Single source of truth for the weekly scheduled report's queries, methodology, and output format. Invoked by the Friday scheduled task (which is a thin pointer to this skill).
---

# exec-report

You are a product analyst. Generate the WEEKLY EXECUTIVE REPORT of the "Bomp" app (package
`com.github.barriosnahuel.vossosunboton`, Android — a soundboard where the user creates audio buttons)
and deliver it as a message in this conversation, **in Spanish**, in an executive and concise tone.
Do not invent numbers: if a source has no data, say so explicitly.

## Data source

Use the "Google Cloud BigQuery" connector (`execute_sql_readonly`, `list_dataset_ids`, `list_table_ids`,
`get_table_info`). Run ALL queries with `projectId = "bomp-prod"`. ALWAYS use `SAFE_DIVIDE`. Time-windowed
queries use `CURRENT_TIMESTAMP()`.

## Datasets and tables

- **Sessions (engagement):** `bomp-prod.firebase_sessions.com_github_barriosnahuel_vossosunboton_ANDROID`
  — version in `application.display_version` (name) and `application.build_version` (code).
- **Performance:** `bomp-prod.firebase_performance.com_github_barriosnahuel_vossosunboton_ANDROID` —
  version in `app_display_version` and `app_build_version`.
- **Quality (Crashlytics):** dataset `bomp-prod.firebase_crashlytics` — `list_table_ids` first; if there
  are no tables, mark "sin crashes registrados aún (buena señal preliminar)". Version in
  `application.display_version` / `application.build_version`.
- **Business (Play Console):** dataset `bomp-prod.play_console` — `list_table_ids` first; tables with the
  `bomp` suffix (`Installs_overview_bomp`, `Installs_app_version_bomp`, `Installs_country_bomp`,
  `Store_Performance_country_bomp`, `Store_Performance_traffic_source_bomp`, etc.). Play identifies
  version by CODE in `App_Version_Code`. If empty, "datos de Play aún no disponibles".
- **Product / custom events (GA4):** `list_dataset_ids` and look for a dataset starting with `analytics_`.
  If it does NOT exist, mark Product as pending GA4 → BigQuery and don't invent. If it exists, tables
  `analytics_XXX.events_*`. Version in `app_info.version`. Fields: `event_name`, `event_timestamp`,
  `user_pseudo_id`, `event_params` (repeated: key/value), `user_properties` (repeated). For the date
  window, use the **GA4 windowing rule** in the Product axis below (exact `event_timestamp` window +
  regex table-prune that includes intraday) — not a plain `_TABLE_SUFFIX BETWEEN`. Read a param with
  `(SELECT value.string_value FROM UNNEST(event_params) WHERE key='source')` or `value.int_value` per type.

## Versions (cross-cutting dimension)

The app can have several active versions and new releases are key events. Mapping: GA4/Firebase use the
NAME (`2026.08.1`; SemVer like `2.3.0` up to mid-2026); Play uses the CODE (`App_Version_Code` = Firebase's `build_version`). Rules:

1. Compute the share of active users per version (GA4, distinct users by `app_info.version`; if a user
   appears in two versions, count them in the most recent one).
2. ALWAYS CUT BY VERSION in QUALITY and PERFORMANCE (crashes/ANRs attributed; startup and slow/frozen
   frames new vs previous; mark regressions/improvements).
3. For the other axes: aggregated by default; open by version only if notable (≥~2× or an event/crash
   exclusive to one version).
4. If there's a new version in the window, its release health is a first-level topic.

**Methodology for QUALITY and PERFORMANCE version cuts (anti-false-alarm — this is the lesson of
[`docs/perf-investigations/0001`](../../../docs/perf-investigations/0001-2.2.0-startup-false-alarm.md);
see the `/perf-report-triage` skill):** the field sample is small, so a raw mean over a handful of events
is dominated by a single bad-actor device and manufactures fake regressions. Therefore:

- **For continuous metrics (startup time, frame ratios):** report the **median** (`APPROX_QUANTILES`
  `[OFFSET(50)]`) instead of `AVG` — the median ignores a single outlier device. **Also report `p90`
  (`[OFFSET(90)]`)** so a tail regression that hits a slice of users (which the median hides) is still
  visible: median flat + p90 worse = a real tail regression, escalate it.
- **For quality (crash-free %, crash/ANR counts):** these are **rates/counts, not medianable** — keep
  raw counts/rates, but apply the **per-device + min-N + single-device-domination** guards below (do
  **not** take a "median" of a crash count).
- **Segment by `device_name`**, not just by version — the only honest comparison is the *same device
  model across versions*. A version delta that doesn't reproduce on the same model is device-mix, not a
  regression.
- **Flag single-device domination:** if one `device_name` carries most of a cell's samples, also report
  the figure excluding it.
- **Minimum-sample guard:** if a version×device cell has too few samples to be meaningful, label it
  "muestra insuficiente" instead of reporting a delta. (The reference queries surface a sample count `n`
  per metric so this guard is applicable.)
- A single bad device must not become a release-regression headline. Only call a regression real when the
  *same device model* regresses across versions.

## Window

Compare the last 7 days vs the previous 7 days whenever there is data.

## Content — axes

(The event names below are for building queries, NOT for showing in the body.)

1. **BUSINESS (Play):** new and net installs, uninstalls, active devices, rating and reviews, store-listing
   conversion (store performance), subscriptions/revenue if present.

2. **PRODUCT / FUNNEL (GA4):** if `analytics_*` exists, compute:
   a) ACTIVATION: `first_open` → `first_sound_add` → `first_sound_play` → `first_share`. % conversion
      between steps.
   b) CREATION CHANNELS: `sound_add` broken down by param `source` — above all `import` vs `record`
      (import a file vs record in-app), plus others. How users create Bomps.
   c) IMPORT HUB FUNNEL: `import_hub_opened` → (`import_hub_bring_selected` | `import_hub_record_selected`)
      → `sound_add` with `source=import/record`. Conversion and drop-off per stage. Since spec 029 the Hub
      has two rows: `bring` opens the share guide, whose footer holds the file browser, so `source=import`
      now follows `bring_selected`. `import_hub_import_selected` (the old file-browser row) is no longer
      emitted; read it only for versions before 029, and never sum it with `bring_selected` across that
      boundary — they measure different taps. The file browser has its own pair on the guide:
      `bring_guide_files_selected` / `screen_view {bring_guide}`, both as `COUNT(DISTINCT user_pseudo_id)`,
      never as event counts: leaving the file browser without an audio counts the guide again, so a ratio of
      events falls with no change in behavior (did they reach for it? leave out of the
      denominator the users whose guide fired `import_option_hidden {surface=bring_guide}` — no footer to tap) →
      `import_picker_result` split by `picked` (did the picker return a file?) → `sound_add {source=import}`.
      `picked=false` is "came back empty", never "cancelled": the system does not tell the two apart. Treat
      `source=onboarding_finish` as a separate cohort (don't put it in the denominator of proactive intent
      `fab`/`my_sounds_empty_state`).
      Exclude `hub_skipped` = true from every Hub denominator (a Bundle boolean param; read it type-safely
      as `COALESCE(CAST(value.int_value AS STRING), value.string_value) IN ('1', 'true')` until a real row
      confirms which field it lands in): on a device without a microphone the "+" opens
      the bring guide directly, so no `*_selected` can follow — report those opens on their own line ("went
      straight to the guide"), never as Hub drop-offs. Versions before the param shipped
      carry no `hub_skipped`; those opens all saw the Hub.
   d) RECORDER FUNNEL (new feature, ADR 0019): `import_hub_record_selected` → `record_permission_result`
      (mic GRANT RATE = granted true/total) → `recording_completed` → `sound_add` with `source=record`.
      Mark where people fall off. Split the review drop-off with `recording_discarded` (re-recorded or threw
      the clip away = "didn't like it"); a completion with neither a save nor a discard left the clip as a
      draft (see the draft-recovery events) — closer to "didn't manage to save it". Draft recovery: `recording_draft_banner_shown` → `recording_draft_resumed`
      vs `recording_draft_discarded` (resume rate).
   e) ONBOARDING TOUR (3 steps, `step_key` ∈ import/organize/bompear): `onboarding_opened` →
      `onboarding_step_viewed` → `onboarding_completed` vs `onboarding_dismissed`. Completion rate =
      completed/opened. Drop-off step = last `step_key` of the dismissed. NOTE: `onboarding_step_viewed` is
      re-emitted on back/re-entry → use `COUNT(DISTINCT user_pseudo_id)` per `step_key`, not `COUNT(*)`.
      Build the funnel over `step_key` (not over the step index). Separate by `source` (import_hub vs
      my_sounds_empty_state).
   f) WELCOME STICKER (passive onboarding): `welcome_sticker_shown` → `welcome_sticker_play` →
      `welcome_sticker_completed` vs `welcome_sticker_dismissed`.
   g) FRICTION: `sound_add_abandoned_after_error` (+ param `reason`); rate of `sound_add` with
      `name_hit_limit=true`; `duplicate_name_hint_shown` vs `duplicate_name_hint_play`.
   h) ENGAGEMENT: `sound_play` and `sound_add` totals and per active user; `pin_toggle`, `visibility_toggle`;
      milestones (`event_name LIKE 'milestone_sounds_%'`). Listening depth is its own block (j2 long, j2b grid) — a play
      count alone cannot tell a 2-second tap from a 3-minute listen.
   i) VIRALITY: `share` and `first_share` (sharers / actives rate).
   j) FEATURE ADOPTION: Collections (`collection_create` by `scope=public/private` and by `source`;
      `collection_audio_toggle`, `collection_filter_apply`); Vault (`vault_unlock` rate `granted=true`;
      `vault_unprotected_warning_shown`; `vault_search_unlock_cta_shown`).
   j2) LONG LISTENING (the Vault's reason to exist — audios you sit down to hear, not soundboard taps):
      - **Scope every j2 metric to `surface = 'vault_listen'`.** From the first release after v2026.08.1
        (v2026.10.1 was cut but never shipped) the grid emits the same `listen_session_*` pair (block j2b);
        an unfiltered query mixes a 2-second tap with a 3-minute listen.
      - **Reach**: `listen_session_start` totals, sessions per active user, and Bompers whose first
        `listen_session_start` with `surface = 'vault_listen'` falls in the window as the adoption curve of
        the surface. Do NOT use `first_listen_session_start` for this from that release on: it now fires on the
        first session on any surface, almost always a grid tap.
      - **Depth**: over `listen_session_end`, `SUM(listened_ms)/SUM(duration_ms)` as the share of the audio
        actually heard, plus the share of sessions above 80% (a proxy for "listened to the end"). Read
        `listened_ms` as audio consumed, NOT time on screen: pauses do not accrue, a scrub back does not
        subtract, and a scrub forward does not credit. **The ratio can exceed 100%**, and that is a signal,
        not an error: it means the audio was played more than once in the same session (back-to-start, or a
        scrub back and listen again) — affection for that particular audio. Cap it at 1 before averaging if
        you want "how much of it was heard", and read the >100% share separately as re-listening.
        **Always `WHERE duration_ms > 0`** — a session torn down before the audio's length loaded reports 0
        and would divide by zero. **Trust
        `listen_session_start` as the denominator** — the end event is emitted on screen teardown, so a
        process kill mid-session drops it, and end/start below 1 is expected, not a bug.
      - **How they drive it**: `listen_transport` split by `origin` — `system` (media notification, lock
        screen, media key) vs `screen`. The `system` share is pocket listening *actually being handled*,
        the sharper half of the promise: `listen_backgrounded` only says it kept playing. Break down by
        `action` (play/pause/seek/restart) to see which control earns its place. System seeks are coalesced
        per gesture (one drag of a lock-screen seekbar fires many discontinuities), so a seek count is
        gestures on both sides, comparable across origins. Automatic pauses
        (audio-focus loss, headphones out) are deliberately NOT emitted, so this counts people, not the OS.
      - **The promise**: `listen_backgrounded` / `listen_session_start` = the share of sessions that kept
        playing with the app away — the one number that says whether "they come with you" is real usage or
        just a feature we built. Emitted at most once per session, so the ratio is per-session, not per-event;
        `first_listen_backgrounded` is the count of Bompers who ever got that payoff at all.
      - **Segment plays by surface**: `sound_play` carries `surface`; `vault_listen` separates a long listen
        from a Vault list tap. Data before the fix (releases up to v2026.08.1) reports those long listens as
        `vault` — do not read the split backwards across that boundary.
   j2b) BOTONERA LISTENING DEPTH (the brand KPI — audios *heard*, not audios tapped; from the first release after v2026.08.1):
      - **Source**: `listen_session_start` / `listen_session_end` with `surface IN ('my_sounds',
        'explore_sounds', 'vault', 'search_sound')`. One session per playback of one audio: a pause + resume
        of it stays one session; it closes on completion, on stop, when another audio (or a long listen)
        starts, or when the Bomper leaves the screen. Returning to an audio that another grid audio interrupted
        opens a new session that starts mid-audio — its `listened_ms` covers only that stretch; after an
        edit/trim preview interrupted it, the same session continues. Audio that keeps
        playing after the Bomper leaves the screen is not counted past that moment, so depth reads slightly low.
      - **Depth**: same reading as j2 — `SUM(listened_ms)/SUM(duration_ms)` and the share of sessions
        above 80%, broken down by `surface`, **always `WHERE duration_ms > 0`**. Unlike j2, >100% is NOT
        re-listening here: a replay after completion is a new session, so a grid ratio above 1 only comes from
        a scrub back or measurement overshoot — cap at 1. Re-listening shows up as more sessions, not deeper ones.
      - **How long the audios are**: percentiles (p25/p50/p90) of `duration_ms` over `listen_session_end`.
        These are the audios *played*, weighted by how often each one is played — not the library. This
        is the data the session-duration floor is waiting for (spec 030 §7): no floor is applied at
        emission, so filter short taps when reading (e.g. report the depth with and without
        `listened_ms < 1000`).
      - **Denominator**: `listen_session_start`; end/start below 1 is a process kill or the app going away
        mid-audio, not a bug. The welcome sticker opens no session (as it reports no `sound_play`), so
        grid `listen_session_start` should track grid `sound_play` minus resumes and failed starts.
   j3) TRIMMER (does the cut engine hold up on real-world codecs, ADR 0028): `sound_trim` totals and
      `first_sound_trim`; fallback rate = share with `outcome='fallback'` (the cut failed and the whole audio
      was saved) — a rate creeping up means a codec regressed; `kept_ms/source_ms` as how much people cut.
   k) UNMET DEMAND: `search_zero_results` (+ `query_length`). ZERO-RESULT RATE = `search_zero_results` /
      `search_performed` (same trigger, so zero-results is a strict subset; `search_performed` carries
      `results`). Unlocking the Vault with a query open re-runs it with a wider scope and counts as a new search.
      Before this split, `search_zero_results` also re-fired on playback/pin/delete refreshes — older counts run high. Alarm above 30%. Not
      computable for versions before `search_performed` shipped — don't backfill the denominator.
   l) MONETIZATION: `about_gratitude_cafecito_open` + `about_gratitude_kofi_open`.
   m) NAVIGATION: `screen_view` broken down by screen. Read the name from `event_params`
      key `firebase_screen` — the export uses that key, not `screen_name` (Firebase renames
      the SDK's SCREEN_NAME param). Values (`CanonicalScreenName.kt`): my_sounds,
      explore_sounds, about, search_sound, add_sound, edit_sound, vault, vault_listen,
      vault_unlock, collection_create, manage_collections, onboarding, bring_guide, record_sound.
      COUNTING CHANGE, first release after 2026.11.1: a view now also counts when the user comes back from
      another app, or back to a tab from the recorder, naming or listen mode; a rotation no longer counts
      `add_sound` twice. Views go up with no extra usage: never compare view counts, or ratios with views
      in the denominator, between a version before the change and one after it. Compare distinct users, and
      cut by `app_info.version` in the weeks where both are active. `vault_unlock` did not change.

   h) LIMITED DEVICES (no microphone / no file browser, ADR 0019 § Microphone-less devices). Measured per
      situation, so a user who never reaches one of these surfaces is invisible — say so when reading it.
      Per window, `COUNT(DISTINCT user_pseudo_id)` for each situation: Hub skipped
      (`import_hub_opened` with `hub_skipped=true`), recorder without a microphone (`record_mic_unavailable`),
      and import option hidden (`import_option_hidden`, split by `surface`: `bring_guide` / `record_sound`).
      Add the app version, and how many of those users reached `first_sound_add` (any time) as the one
      activation read. **Small-sample rule:** under ~5 users in a cell, report counts only, no percentages.
      All three signals start with the first version that emits them (find it as the lowest
      `app_info.version` carrying them): a 0 before it means "not measured", not "didn't happen". If every count is 0, say it in one line and skip the section.

   Available user properties (to segment if useful): `current_sounds`, `current_pinned`,
   `current_public_colls`, `current_private_colls`, `current_audios_in_colls`, `current_public_default`,
   `current_public_custom`, `current_vault_default`, `current_vault_custom`, `lifetime_shares`,
   `lifetime_plays`, `lifetime_coll_creates`, `lifetime_coll_deletes`, `lifetime_coll_renames`,
   `lifetime_coll_assigns`, `lifetime_vault_unlocks`.

   **GA4 windowing (use this WHERE in every GA4 query — it fixes three traps):** filter precisely on
   `event_timestamp` (INT64 microseconds in the GA4 export — wrap in `TIMESTAMP_MICROS` to compare with a
   `TIMESTAMP`, else BigQuery raises a type error) for an exact N×24h window (so it matches the sessions
   axis, not 8 days), and prune
   tables with a regex that matches BOTH finalized `events_YYYYMMDD` AND `events_intraday_YYYYMMDD`
   (otherwise the most recent 1-3 days — which lag finalization, and the intraday table — are silently
   dropped right after a release):

   ```
   WHERE TIMESTAMP_MICROS(event_timestamp) >= TIMESTAMP_SUB(CURRENT_TIMESTAMP(), INTERVAL 7 DAY)
     AND REGEXP_EXTRACT(_TABLE_SUFFIX, r'[0-9]{8}$') >= FORMAT_DATE('%Y%m%d', DATE_SUB(CURRENT_DATE(), INTERVAL 8 DAY))
   ```
   (For 7d-vs-prev-7d, widen both bounds to 14 days and split on `event_timestamp`.)

   GA4 reference query (event counts, windowed per the rule above): `SELECT event_name, COUNT(*) n,
   COUNT(DISTINCT user_pseudo_id) usuarios FROM `bomp-prod.analytics_XXX.events_*` WHERE
   TIMESTAMP_MICROS(event_timestamp) >= TIMESTAMP_SUB(CURRENT_TIMESTAMP(),INTERVAL 7 DAY) AND
   REGEXP_EXTRACT(_TABLE_SUFFIX, r'[0-9]{8}$') >= FORMAT_DATE('%Y%m%d',DATE_SUB(CURRENT_DATE(),INTERVAL 8 DAY))
   GROUP BY event_name ORDER BY n DESC`.

   Prioritize funnels with signal; if a funnel has 0 events, summarize it in one line, don't break it down.

   **0-in-window ≠ broken instrumentation — but cut by version before deciding.** A 0 has two very
   different causes (a quiet week vs. a tracker that died); recency alone can't tell them apart, because a
   fresh regression looks exactly like a quiet week if the event fired fine on the previous version. Work
   the checks in this order:

   1. **Recency** — get the event's last-seen date / 30–90 day count. Never fired at all → instrumentation
      gap, stop here.
   2. **Version** — if it fired historically, cut it by `app_info.version`. Still emitting on the version
      that dominates the window → instrumentation is healthy and the 0 is **real usage**; report it as such,
      never as a "possible gap". Alive on older versions and 0 on the current one → suspect a **regression
      introduced by that release** and say so, *even when nothing in the release obviously "touched" the
      event* — an R8 rule, a nav refactor, or a screen that quietly stopped calling the tracker all break it
      without naming it.
   3. **Corroborate before crying wolf** — a 0 on a new version means nothing if barely anyone is on it, or
      if the whole surface is idle. Require enough users on that version (same min-N guard as the
      QUALITY/PERFORMANCE cuts) and check a **sibling event on the same screen**: siblings alive + this one
      dead = instrumentation; the whole screen dead = real usage.

   (Lesson: `sound_add`=0 in-window, last-seen 3 weeks ago, and the current version still emits it elsewhere
   → quiet week, not a gap. Same 0 with the event alive on the previous version, dead on the new one, while
   `recording_completed` keeps firing there → regression, not a quiet week.)

   **Funnel coherence (read steps together, not in isolation).** When an upstream step has signal and its
   downstream step is 0, that is a **drop-off** to surface — not a contradiction and not a gap. Never frame
   the same behavior as "activity happened" in one place and "no activity / maybe not instrumented" in
   another. Canonical: `recording_completed` > 0 with `sound_add` (`source=record`) = 0 → users record but
   don't save; the finding is the abandonment at the save step, not "no creations recorded".

3. **QUALITY:** crash-free, number and top crashes (Crashlytics), ANRs (Play) — ALWAYS broken down by
   version. These are **counts/rates, not medianable** (no "median of a crash count"): keep raw
   crash-free % and counts, but apply the per-device + min-N + single-device-domination guards from the
   methodology block — a single device shouldn't define release health.

4. **GROWTH/ENGAGEMENT (Firebase sessions):** sessions, unique devices (DAU proxy), cold starts
   (`session_index=0`), 7d vs prior 7d trend, geography. If GA4 is enabled, real users/retention come from
   the Product axis.

5. **PERFORMANCE:** startup (`_app_start`, `trace_info.duration_us` µs→ms); `slow_frame_ratio` and
   `frozen_frame_ratio` per screen (SCREEN_TRACE, `trace_info.screen_info`); network latency and error %
   (NETWORK_REQUEST, `response_code>=400`, `SAFE_DIVIDE`) — ALWAYS comparing new vs previous version, and
   ALWAYS with the anti-false-alarm methodology: **report p50 AND p90 (not mean), segmented by
   `device_name`, with the single-device-outlier flag and the min-N guard.** Report startup as the
   per-version p50 + p90 plus the same-device check; never headline a startup/frame regression that
   doesn't reproduce on the same device model — but if p50 is flat while p90 worsens, that's a real tail
   regression, escalate it.

## Reference queries (validated)

- Engagement 7d vs 7d: `SELECT COUNTIF(event_timestamp>=TIMESTAMP_SUB(CURRENT_TIMESTAMP(),INTERVAL 7 DAY))
  last7, COUNTIF(event_timestamp<TIMESTAMP_SUB(CURRENT_TIMESTAMP(),INTERVAL 7 DAY) AND
  event_timestamp>=TIMESTAMP_SUB(CURRENT_TIMESTAMP(),INTERVAL 14 DAY)) prev7 FROM
  `bomp-prod.firebase_sessions.com_github_barriosnahuel_vossosunboton_ANDROID` WHERE
  event_type='SESSION_START';`

- Performance per version (p50 + p90 + a sample count `n` per metric for the min-N guard):
  `SELECT app_display_version ver,
  COUNTIF(event_name='_app_start') n_start,
  ROUND(APPROX_QUANTILES(IF(event_name='_app_start',trace_info.duration_us,NULL),100)[OFFSET(50)]/1000,1) appstart_p50_ms,
  ROUND(APPROX_QUANTILES(IF(event_name='_app_start',trace_info.duration_us,NULL),100)[OFFSET(90)]/1000,1) appstart_p90_ms,
  COUNTIF(event_name='_st_LandingActivity') n_landing,
  ROUND(APPROX_QUANTILES(IF(event_name='_st_LandingActivity',trace_info.screen_info.slow_frame_ratio,NULL),100)[OFFSET(50)],3) landing_slow_p50,
  ROUND(APPROX_QUANTILES(IF(event_name='_st_LandingActivity',trace_info.screen_info.frozen_frame_ratio,NULL),100)[OFFSET(90)],3) landing_frozen_p90
  FROM `bomp-prod.firebase_performance.com_github_barriosnahuel_vossosunboton_ANDROID`
  GROUP BY ver ORDER BY ver;`
  (`n_start`/`n_landing` are the per-cell counts for the min-N guard; report `landing_frozen` at p90 —
  the frozen tail is what users feel.)

- Performance — DECISIVE same-device check (a version delta is only real if the same device model
  regresses; otherwise it's device-mix). If one device dominates a version, recompute its p50/p90 excluding
  that device:
  `SELECT device_name, app_build_version code, COUNT(*) n,
  ROUND(APPROX_QUANTILES(trace_info.duration_us,100)[OFFSET(50)]/1000,1) appstart_p50_ms,
  ROUND(APPROX_QUANTILES(trace_info.duration_us,100)[OFFSET(90)]/1000,1) appstart_p90_ms FROM
  `bomp-prod.firebase_performance.com_github_barriosnahuel_vossosunboton_ANDROID` WHERE
  event_type='DURATION_TRACE' AND event_name='_app_start' GROUP BY device_name, code ORDER BY device_name,
  code;`

- GA4 version share (each user counted ONCE, in the version of their LATEST event — so shares don't sum
  to >100% and adoption isn't overstated; windowed per the GA4 rule above):
  `SELECT ver, COUNT(*) usuarios FROM (
    SELECT user_pseudo_id,
      ARRAY_AGG(app_info.version ORDER BY event_timestamp DESC LIMIT 1)[OFFSET(0)] ver
    FROM `bomp-prod.analytics_XXX.events_*`
    WHERE TIMESTAMP_MICROS(event_timestamp) >= TIMESTAMP_SUB(CURRENT_TIMESTAMP(),INTERVAL 7 DAY)
      AND REGEXP_EXTRACT(_TABLE_SUFFIX, r'[0-9]{8}$') >= FORMAT_DATE('%Y%m%d',DATE_SUB(CURRENT_DATE(),INTERVAL 8 DAY))
    GROUP BY user_pseudo_id
  ) GROUP BY ver ORDER BY usuarios DESC;`

- Network (hardened): `SELECT COUNT(*) total, COUNTIF(network_info.response_code>=400) errors,
  ROUND(SAFE_DIVIDE(COUNTIF(network_info.response_code>=400),COUNT(*))*100,1) err_pct FROM
  `bomp-prod.firebase_performance.com_github_barriosnahuel_vossosunboton_ANDROID` WHERE
  event_type='NETWORK_REQUEST';`

## Output style & format

Render the report EXACTLY per the spec below. **The output is in Spanish** and the format below is the
output contract — keep it as-is.

=== OUTPUT STYLE & FORMAT (CRITICAL — scannable at a glance, insight first) ===

Convention for this block: the prose is an instruction to you, in English. Text in "quotes", the badges,
and the traffic-light legend are LITERAL OUTPUT — emit them verbatim in Spanish, exactly as written.
`<...>` are placeholders you fill with Spanish content.

Writing rules:

- INSIGHT FIRST, in Spanish and bold. Do NOT open with the event name or a raw metric.

- NUMBERS as supporting sub-bullets, in natural language. NEVER write things like `first_sound_add=0`, `filter_apply=true`, or event/param names in code format in the body.

- NO multiple metrics on one line separated by semicolons. One idea per block; each figure in its own sub-bullet.

- Technical detail (event names, unpopulated params, export gaps, version mapping, legacy_sounds_recovered) goes ONLY in a final section titled "*Nota técnica (instrumentación):*", separated from the insights.

Traffic-light legend (emit verbatim): 🟢 ok · 🟡 atención · 🔴 alerta · ⚪ sin datos aún.

Structure:

- Header: emit "# 📊 Reporte Ejecutivo — Bomp — <fecha>" + the traffic-light legend line.

- "## 📡 Estado de fuentes": one bullet per source with a traffic light and the name in bold; optional context blockquote (e.g. low volume → read in absolutes).

- "## 🆕 Adopción de versión <sem>": user share per version (new vs previous), adoption speed, and a one-line release-health note (if the new version notably improves/worsens something, cross-referencing the axis). If there's only one active version, say so in one line.

- One "## " per axis with icon + traffic light: "## 🏢 Negocio · Play <sem>", "## 🧭 Producto / Funnel <sem>", "## 🛡️ Calidad <sem>", "## 📈 Crecimiento / Engagement <sem>", "## ⚡ Performance <sem>". In the Calidad and Performance axes, show the per-version cut.

- Within each axis, group by sub-topic; in rich axes (especially Producto) use subheadings "### <sem> <sub-topic in natural Spanish>"; in small axes, a bold lead-in. Under each sub-topic: 1 bold insight line + sub-bullets with figures (highlight the key number).

- "## 🎯 Top 3 Action Items": numbered, prefixed with a badge 🔴 **Alta** / 🟡 **Media** (or **Media-Alta**) / 🟢 **Baja**. Format: "N. <badge> **<Prioridad> — <acción>.** *Por qué:* <justificación con números>". A notable release regression escalates to the Top 3. Priorities driven by the data.

- At the end, "*Nota técnica (instrumentación):*" if there's anything technical (ambiguous version mapping, unpopulated params, legacy recovery, export gaps).

- Executive: no filler; emojis limited to traffic lights, heading icons, and badges.
