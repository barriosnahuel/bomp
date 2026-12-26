# Welcome! 🙌

*Here are some useful notes when making changes on this project.*

But, before going deeper I suggest you to take a look to the [opensource.guide](https://opensource.guide/), there are many things to learn from there! 😃

## Table of contents 📋
- [Local setup](#local-setup-)
- [Directory structure](#directory-structure-)
- [Debugging tools](#debugging-tools-)
- [Continuous integration](#continuous-integration-)
- [Sources of truth for platform decisions](#sources-of-truth-for-platform-decisions-)
- [Testing](#testing-)
- [Performance](#performance-)
- [Gradle upgrade](#gradle-upgrade)
- [Firebase config file](#firebase-config-file-)
- [Backup & restore testing](#backup--restore-testing-)
- [Logcat](#logcat-)
- [Resources](#resources-)
- [Signing](#signing-)
- [Release builds](#release-builds-)
- [Bundled audio files](#bundled-audio-files-)
- [Store listing](#store-listing-)
- [Copy guide](#copy-guide-)
- [Error tracking](#error-tracking-)
- [Analytics events](#analytics-events-)
- [BigQuery export](#bigquery-export-)
- [Labels & milestone examples](#labels--milestone-examples-)
- [Third-party notices](#third-party-notices-)

## Local setup ⚙

1. Clone/Fork this repo.
2. Install a **JDK 21** and make sure it is discoverable (`/usr/libexec/java_home -v21` on macOS). `gradle/gradle-daemon-jvm.properties` pins the Gradle daemon to Java 21, so Gradle will not start a daemon on any other major — [ADR 0027](docs/adr/0027-jdk-21-daemon-jvm.md) explains why 21 (detekt's embedded compiler cannot host a newer JVM) and how to move the pin. Without a JDK 21 the daemon refuses to start, naming the version it wants; on an unpinned setup the symptom is subtler — detekt fails with `Invalid value (NN) passed to --jvm-target`.
    - **Android Studio** launches its own daemon with its bundled JBR, which runs several majors ahead. Set *Gradle JDK* to `GRADLE_LOCAL_JAVA_HOME` (Settings → Build, Execution, Deployment → Build Tools → Gradle) — that macro reads `java.home` from the project's `.gradle/config.properties`, which is gitignored and per-worktree, so point it at your own JDK 21. Otherwise detekt fails inside the IDE and Gradle forks a second daemon to satisfy the criteria.
3. The repo commits scrubbed dummy `google-services.json` files at `app/src/debug/google-services.json` and `app/src/release/google-services.json` so the build works out of the box. To run the app against the maintainer's Firebase projects (`bomp-debug` for the `.debug` build, `bomp-prod` for release) or your own fork, replace those two files with the real ones downloaded from Firebase Console, then follow [Firebase config file](#firebase-config-file-) to keep your real keys out of git.
4. Run:
    > ./gradlew check

    It must return **`BUILD SUCCESS`**.
5. *(Optional)* To let Claude Code diagnose CI failures, set up the CircleCI MCP server — see [§ Continuous Integration](#continuous-integration-). An agent can wire it up; you provide the token and restart Claude Code.
6. *(Optional)* To let Claude Code read **deobfuscated** Crashlytics stacks, install the Firebase CLI (`npm install -g firebase-tools`) and wire the Firebase MCP — per-user, not committed (`claude mcp add -s local firebase -- firebase experimental:mcp --dir .`), then `firebase login` + restart Claude Code. An agent can wire it up; you provide the login. When to use it (deobfuscated traces) vs BQ (aggregation): [§ BigQuery export](#bigquery-export-).
7. *(Optional, maintainer)* To re-arm the weekly executive report on a fresh machine, follow [§ BigQuery export → Weekly executive report](#weekly-executive-report-versioned-source-of-truth) — it rebuilds the scheduled task from scratch (prerequisites → create → wire → validate).

## Directory structure 🎄
- [app/](/app) Android application module which depends on all other submodules to be the great app you're building. The Add Button flow lives at `app/src/main/java/com/github/barriosnahuel/vossosunboton/feature/addbutton/`.
- [commons_android/](/commons_android) Android library module for Android-related foundation staff.
- [commons_file/](/commons_file) Android library module for File handling staff.
- [config/](/config) contains code analyzers configuration files.
- [gradle/wrapper/](/gradle/wrapper) contains Gradle's binary in order to be able to run this project everywhere.
- [model/](/model) Android library module containing our business logic.
- [store-listing/](/store-listing) contains the Play Store listing — copy per locale, brand mark, fonts, and SVG sources for icon and feature graphic. See the [Store listing](#store-listing-) section for the export workflow.

## Debugging tools 🐛
We use some really useful tools like:
- [LeakCanary](https://square.github.io/leakcanary/)
- [Flipper](https://fbflipper.com/)

Please refer to their docs for setup & guidelines.

### Seeding sample My Sounds (debug only) 🌱
A clean debug install starts with an empty "My Sounds" board, so manually re-adding real audios after every reinstall gets tedious. `scripts/install-debug-seeded.sh` installs the debug build and launches it with a debug-only intent flag that copies a few of the bundled Explore samples into "My Sounds" as if you'd saved them yourself:

```bash
./scripts/install-debug-seeded.sh
```

Seeding is **idempotent** — re-running never duplicates entries. The audio source is the bundled debug audio (`model/src/debug/res/raw/`), so a checkout without those files seeds nothing. Debug-only by construction: the release `CustomBuildTypeApplication` seam is a no-op, so the flag is ignored entirely in release builds. Implementation: `DebugSoundSeeder` (`app/src/debug/`), reached from `LandingActivity` through the `CustomBuildTypeApplication` debug/release source-set swap — the same pattern used by `StrictModeConfigurator`.

## Continuous Integration ➿
We use Circle CI, so if you're gonna change the [config.yml](.circleci/config.yml) file you can check the config using the local CLI.
- https://circleci.com/docs/2.0/local-cli

> circleci config validate

### Diagnosing CI failures from Claude Code
Claude Code can read remote pipeline/job logs via the official [CircleCI MCP server](https://github.com/CircleCI-Public/mcp-server-circleci) (`@circleci/mcp-server-circleci`). Setup is **per-user, not committed**: a personal CircleCI API token in your env (carries full account access — treat as a secret) + `claude mcp add -s local …`. Follow the package README for the current commands, or just ask an agent to wire it up.

**Gotcha:** the token resolves at Claude Code launch. If you get `401`, fully quit and relaunch Claude Code from a shell that has the token exported — a `/mcp` reconnect reuses the old env and won't pick it up.

### Instrumented UI tests are local-only
The instrumented suite under `app/src/androidTest/` is **intentionally not run on CircleCI**. It needs a booted emulator and is meant to replace manual end-to-end QA on the contributor's machine. Setup, run commands, and synchronization helpers live in [Testing → Local UI test suite](#testing-); rationale lives in [ADR 0001](docs/adr/0001-local-ui-test-suite.md).

## Sources of truth for platform decisions 📚

CLAUDE.md § *Sources of truth for Android / Kotlin / Compose decisions* has the invariant — consult the authoritative source first and cite it, don't answer from training memory in version-sensitive areas, mark heuristic if the source is unreachable. The routing table:

| Area | Authoritative source |
|---|---|
| Jetpack Compose: state, recomposition, side-effects, performance, lifecycle | https://developer.android.com/develop/ui/compose |
| Navigation in Compose | Linked skill `navigation-3` |
| XML view → Compose migration | Linked skill `migrate-xml-views-to-jetpack-compose` |
| Edge-to-edge / system bars / insets | Linked skill `edge-to-edge` |
| Coroutines, Flow, StateFlow, dispatchers, `runTest` | https://kotlinlang.org/docs/coroutines-guide.html + https://developer.android.com/kotlin/coroutines |
| Lifecycle: `repeatOnLifecycle`, `collectAsStateWithLifecycle` | https://developer.android.com/topic/libraries/architecture/lifecycle |
| App architecture (UI/domain/data, UDF, ViewModel + UI state, UI events) | https://developer.android.com/topic/architecture + .../ui-layer/events |
| DataStore (Preferences/Proto), migration from SharedPreferences | https://developer.android.com/topic/libraries/architecture/datastore |
| Background work, WorkManager, foreground services, exact alarms | https://developer.android.com/develop/background-work |
| Permissions / runtime permissions / scoped storage | https://developer.android.com/training/permissions |
| Accessibility in Compose (semantics, click labels, custom actions, large text) | https://developer.android.com/develop/ui/compose/accessibility — pairs with WCAG 2.2 AA (CLAUDE.md § Accessibility) |
| AGP 9 migration | Linked skill `agp-9-upgrade` |
| R8 keep rules audit | Linked skill `r8-analyzer` |
| Play Billing | Linked skill `play-billing-library-version-upgrade` |
| Kotlin idioms, conventions, KEEP proposals | https://kotlinlang.org/docs/coding-conventions.html + KEEP at https://github.com/Kotlin/KEEP |
| Project-specific architectural decisions | `docs/adr/*.md` — read the relevant ADR before changing that area |

## Testing 🧪

Testing rules and invariants live in `CLAUDE.md` (§ *Bug fixes — TDD workflow*, § *Features — test coverage workflow*, § *Test naming convention*, § *Activity smoke tests*, § *Pre-PR and pre-push checklists*). This section covers the *operational* side: setup, run commands, conventions you need at the keyboard — plus the full Pre-PR / Pre-push checklists themselves.

### Bug fixes — TDD procedure

The trigger and the "skip only when..." invariant live in CLAUDE.md § *Bug fixes — TDD workflow*. The full three-step procedure:

1. **Write a failing test first** that reproduces the bug. Run it to confirm it fails for the right reason.
2. **Fix the production code** with the minimum change to make it pass.
3. **Run the full test suite** (`./gradlew test`).

Skip TDD only when the bug lives exclusively in UI rendering or platform wiring that can't be exercised by unit / Robolectric tests (e.g. a pure layout glitch). Note in the PR description why TDD was skipped.

For **production bugs reported by users** (not local-repro), scope frequency, affected versions, OS distribution, and recurring stack frames in Crashlytics + BigQuery first — see § *BigQuery export* below.

### Features — test coverage procedure

The trigger and the three-axis gate live in CLAUDE.md § *Features — test coverage workflow*. This is the worked template — produce all three axes before writing production code. They cover the bug classes a pre-PR checklist structurally can't: state-model gaps and device-only gaps surface in manual testing precisely because they were never enumerated in the plan.

**(a) Platform surfaces touched.** For each Android surface the feature hits, name the known gotcha and read the relevant ADR/skill first (ADRs are read-on-demand — nothing auto-loads them):

| Surface | Gotcha | Source |
|---|---|---|
| `resolveActivity()` / implicit intent | API 30+ package visibility needs a manifest `<queries>` entry, or it returns null and the affordance silently never appears | — |
| `singleTask` / exported Activity | a new intent on the live instance needs `onNewIntent`, or the screen shows the previous intent's stale data | — |
| full-screen / immersive UI | content draws under the status/nav bars; system-bar icon legibility over your own background | `edge-to-edge` skill |
| new color role / control fill | must map to a semantic role from `AppTheme.kt`; contrast | § *Design system*, ADR 0010 |

**(b) State & transition model.** Enumerate every state a new user-facing control can be in and every transition between them, then derive one test per transition. The transitions that have bitten us:

- **Rapid-repeat of an action** — deleting several items before the undo snackbar fades; only the last stuck (#1174).
- **A new intent while the screen is open** — a share arriving over an open Edit screen showed stale data (#1165).
- **Resource state mid-transition** — preview audio still playing when the save-success morph appeared (#1183 / `bbaa669`).
- **Concurrent reactive re-emit** — a DataStore write re-ran `loadSounds` and repopulated a cache just mutated (#1174).
- **What's rendered/seekable behind a dismiss gesture** — predictive-back revealed a bare window because the base wasn't composed behind (#1171 / `5404b7a`).

Check each state against CLAUDE.md § *Stateful Composables* (durable state → `rememberSaveable`; the focus incantation). Agree the minimum scenarios up front (happy path + these boundaries + smoke test, § *Activity smoke tests*); implement tests **alongside** the feature, not after. Anything unlisted is out of scope — note the scope cut in the PR (follow-up work you found but won't do goes to the private `../push-me-backlog/` (absent → note it in the PR too), per CLAUDE.md § *Handoff notes & issue tracking*).

**(c) Device-only verification — route to the existing guardrail first.** Don't hand-check what tooling already covers:

- **Palette contrast** is covered by `AppThemeContrastTest` (critical role pairs, both modes) + the `Color(0x…)` / magic-alpha grep in `check-adr-invariants.sh`. Adding a *new* designed role pair → add its assertion to `AppThemeContrastTest`; don't re-verify existing ones by hand.
- **Residue those can't see** → flag it: inset overlap, system-bar icon legibility over a gradient (forced-dark fix, #1183), animation/scrub visual behavior (the scrubber visually reset though seek worked, #1183), a control fill on a non-bar surface collapsing to invisible (dark-mode CTA, #1170 → ADR 0010). Convert to an instrumented assertion where feasible (#1183 added a status-bar-inset guard); else record a named manual check — interactive: a pre-merge checklist item; overnight: a *manual verification suggested* line in the PR's `### Code review tips`.

**Acceptance criteria are concrete** for any generated or derived content, so a plausible-looking stub doesn't pass self-review — e.g. the immersive waveform shipped synthetic before the real amplitude envelope was specified (#1183). Define "done" in the plan.

Skip an axis item only when it lives exclusively in platform wiring not exercisable by unit / Robolectric tests. Note why.

### Activity smoke tests

The rule (every `Activity` needs one; what to mock; when a full-screen Composable needs a `createComposeRule()` smoke test) lives in CLAUDE.md § *Activity smoke tests*. The Activity snippet:

```kotlin
ActivityScenario.launch(MyActivity::class.java).use { scenario ->
    assertThat(scenario.state).isEqualTo(Lifecycle.State.RESUMED)
}
```

Canonical: `LandingActivityTest` (mocks `PlayerControllerFactory`, which crashes under Robolectric), `AboutScreenTest` (full-screen Composable with PackageManager + raw-resource access).

### Pre-PR checklist

Before opening a PR for any feature or bug fix, verify:

- [ ] Happy path is covered by at least one test
- [ ] Failure modes at system/external boundaries have tests (file I/O, MediaPlayer, permissions, network, Play feature delivery)
- [ ] New `Activity` has a smoke test (CLAUDE.md § *Activity smoke tests*)
- [ ] New full-screen Composable with business logic has a `createComposeRule()` smoke test
- [ ] Composables with durable state (text input, opened overlays/sheets, sub-screens, in-flight error) have at least one `scenario.recreate()` test (CLAUDE.md § *Stateful Composables*)
- [ ] Any skipped scenario is explicitly noted with a reason
- [ ] Self code review: re-read every changed file as a reviewer, not author — logic gaps, missing edge cases, unclear naming

Then run the **Pre-push checklist** below.

### Pre-push checklist

CI linters that must pass:

- **KtLint** — style (part of `check`; auto-fix `ktlintFormat`)
- **Detekt** — static analysis (config `config/detekt/detekt-config.yml`; max line length 150)
- **Spotless** — AGPLv3 headers (part of `check`; auto-fix `spotlessApply`)
- **Android Lint** — rules in `config/android/android-lint.xml`

Run `./gradlew check -x test && ./gradlew test` before pushing — catches the same failures CI reports without waiting for a full CI run.

**Enforced locally by `.githooks/pre-push`** (run through a stub that `scripts/install-hooks.sh` writes, re-armed each session). On every `git push` it runs CI's cheap checks fail-fast, cheapest first — the pure grep guards (`check-adr-invariants.sh`, `check-security-test-count.sh`, `check-analytics-wrapper.sh`, `check-test-assertions.sh`; the latter two are the shared scripts the `analytics-wrapper-guard` / `test-assertion-guard` CI jobs also call), then `./gradlew ktlintCheck detekt spotlessCheck`. A failing check blocks the push and prints the auto-fix command (`ktlintFormat` / `spotlessApply`) where applicable.

- **Heavy path is opt-in:** `PREPUSH_FULL=1 git push` also runs `./gradlew test` + `:app:lintDebug :app:lintRelease`. Kept out of the default path so the hook stays fast; CI runs them regardless.
- **No manual bypass** ([ADR 0033](docs/adr/0033-pre-push-has-no-manual-bypass.md)): never push with `--no-verify`. The hook skips the Gradle linters by itself when a push only touches files they don't read (Markdown, shell scripts, `.githooks/`, `.github/`, `.circleci/`, `.claude/`); the grep guards always run.
- The instrumented UI suite is **not** part of the hook (it cold-boots an emulator) — run it via `./scripts/run-instrumented-tests.sh` for functional changes as above.
- **Claude Code sessions auto-format first:** a committed `PreToolUse` hook (`.claude/hooks/pre-check-ktlint-format.sh`, registered in `.claude/settings.json`) runs `ktlintFormat` before any Gradle check command, so the pre-push hook's `ktlintCheck` never trips on an auto-fixable violation. Best-effort (always exits 0, never blocks the command, no-ops in microseconds on non-check commands); it does not replace running `ktlintFormat` by hand in a plain terminal.

**Functional changes also require the local UI test suite** (see § *Local UI test suite → When to run* below). If the change touches Composables, ViewModels, intents, navigation, deep links, or persistence — run `./scripts/run-instrumented-tests.sh` before pushing (it cold-boots the emulator; never run the Gradle task directly against a warm AVD). CircleCI does not execute it. Cosmetic-only changes (CHANGELOG, copy strings, README, comments) are exempt.

### Test assertions

Bare `kotlin.assert(...)` is forbidden in test sources — it's a silent no-op without JVM `-ea`. Use Truth (`assertThat`), JUnit (`assertEquals` / `assertTrue` / `assertNotNull`), or the Compose UI Test API (`assertCountEquals`, `assertIsDisplayed`). Full rationale and the incident that prompted the rule (PR #1117) live in [ADR 0006](docs/adr/0006-no-kotlin-assert-in-tests.md). Enforced by the CircleCI `test-assertion-guard` job and by `scripts/check-adr-invariants.sh`. Run the same check locally before pushing:

```bash
grep -rnE '(^|[^[:alnum:]_])assert[[:space:]]*\(' --include='*.kt' \
    app/src/test app/src/androidTest \
    commons_android/src/test commons_file/src/test model/src/test
```

Empty output = clean. Any hit is a hard failure — fix the call-site, do not add an exclusion.

### Security test tagging (OWASP MASVS)

The write-time rule — which tests must carry an `OWASP MASVS-…` KDoc and how to pick the control — lives in CLAUDE.md § *Security boundaries → Security test tagging*. Guard mechanics:

- `scripts/check-security-test-count.sh` (CircleCI `security-test-count-guard`) counts the literal marker `OWASP MASVS-` across `app/src/test`, `app/src/androidTest`, `commons_android/src`, `commons_file/src`, `model/src`.
- It fails the build when the count drops below `EXPECTED_COUNT` — a drop signals an accidentally-removed security test. Restore it, or for a deliberate removal bump `EXPECTED_COUNT` in the script and explain why in the PR.

### Awaiting multiple async inputs

The write-time invariant — await *every* upstream a value is folded from, not just the signal you triggered — lives in CLAUDE.md § *JVM tests — await every async input*. Worked example: a user property folded from `library` + `collections`, asserted after awaiting only the signal the test fired, flakes because the reactive `loadSounds` populating `allSoundsCache` hasn't arrived on a loaded CI machine. Await each upstream before the triggering action — after `save`, `vm.library.first { it.has(id) }`; after a tag, `awaitAnalyticsEvent(...)` **and** `collections.first { it.contains(...) }`. Canonical: `SoundsViewModelAnalyticsTest`.

**Bound every `runBlocking` await with `withTimeout`.** An unbounded `runBlocking { … .first/.collect/.await/.single … }` that never resolves hangs the test until CircleCI's 10-min no-output timeout kills the whole job with a useless generic message (the PR #1186 hang). Wrap the await in `withTimeout(TIMEOUT_MS)` so it fails in seconds, by name. Pattern: `SoundsViewModelVisibilityTest`. A ratchet in `scripts/check-adr-invariants.sh` (job `adr-invariants`) enforces this for **new** test code via a grandfathered per-file baseline — a new file may not introduce one, and a baselined file may not grow past its count; the baseline only shrinks as the existing offenders are swept. Escape hatch for a genuinely-needed one-off: a trailing `// await-ok`. Multi-line `runBlocking {` openings are out of scope (most are legit setup).

**Build a real `SoundsViewModel` with `buildLoadedSoundsViewModel(...)`** (`app/src/test/.../ui/home/SoundsViewModelTestBuilder.kt`). It constructs the VM — forwarding the optional dependencies tests override (`ioDispatcher`, `searchDebounceMs`, `welcomeStore`, `shareFeature`, `draftStore`) — and blocks until `isInitialLoadComplete` opens, bounded by the single `INITIAL_LOAD_TIMEOUT_MS` (10 s, CI-load headroom); a load that never lands fails with an `AssertionError` naming the gate. Pass `createdViewModels` as `trackIn` so `cancelAndJoinAll()` still tears the VM down if the await times out. It does not install an analytics fake — that stays the test's choice. Why: a VM whose init DataStore load lands *after* the test injects state (by reflection or a first action) silently overwrites it mid-test (the PR #1340 flake). A guard in `scripts/check-adr-invariants.sh` (job `adr-invariants`) fails any other `SoundsViewModel(` in `app/src/test` / `app/src/androidTest`; when a test must observe the load itself (it asserts the gate, or its dispatcher is parked so a blocking await would deadlock), construct it directly with a trailing `// vm-await-ok: <reason>` on that line.

### Work that outlives a test

A JVM test that mounts a screen can start coroutines that finish **after** it does. `AbstractRobolectricTest` mocks `Tracker` per test and `unmockkAll()` tears it down, so late work finds either no stub (`MockKException: can't find stub Tracker`) or the real `Tracker`, which needs a Firebase that `TestApplication` does not have. Either way the exception escapes into the coroutines exception collector and is reported against **whichever Compose test drains it next** — an innocent one. That is why these read as unrelated flakes, fail under some class orders only, and are far more reliable in CI than locally.

Recognise it by the *stack*, not the summary line: read the full trace from `app/build/test-results/testDebugUnitTest/*.xml` (the one-line console summary names the victim, never the source). The frame under `Tracker.log` is the real culprit.

Fix by stopping the work, not by re-mocking: stub the source in `@Before`. Mounting `ImmersiveListenHost` over a seeded audio, for instance, starts a waveform decode that fails (no real file behind it) and reports through `Tracker`:

```kotlin
mockkObject(WaveformExtractor)
coEvery { WaveformExtractor.extract(any(), any<Sound>(), any(), any()) } returns null
every { WaveformExtractor.cached(any()) } returns null
```

The same decode reaches the recorder: mounting `RecorderHost` over a restored draft finds no live envelope and decodes the clip off the main thread, so a seeded take — an empty temp file behind an unresolvable `content://` URI — fails the same way. Stub the `Uri` overload there, and give the host a `FakeAnalyticsTracker` too, since it logs its screen view through the provider (`RecorderHostTest`). A third call-site sits latent behind `rememberTrimEnvelope`, gated on the trim editor being open: no JVM test opens it today, so the first one that does will need the same stub.

The other known source is `rememberPreviewMedia`'s metadata read on `AddButtonScreen`. Its fix is the other shape of the same idea — take the screen out of the composition from the subclass `@After` (`disposeAddButtonScreen`), which JUnit runs *before* the base un-mocks `Tracker`. Reach for that shape when the work is the screen's own and has no single object to stub.

A test driving the **real** `PlayerControllerImpl` also needs `AnalyticsTrackerProvider.setForTest(FakeAnalyticsTracker())`: its listen engine reports transport use through the provider, so without a fake it builds the real tracker from a player callback.

**Enforced on every push.** `scripts/check-outliving-work.sh` fails when a JVM test mounts one of the known hosts without neutralising its work — locally via `.githooks/pre-push`, and in CI via the `outliving-work-guard` job. Add a host to its `HOSTS` list when you introduce one; the guard only sees what it is told about. Escape hatch for a mount that genuinely cannot start work: a trailing `// outliving-ok`.

**Reproducing the timing: sampling does not work, and starvation needs contention.** Looping the suite proves nothing here — six back-to-back full-suite runs came out green both before and after a real fix, because an idle machine lets the late work land in time. Write a probe that records *whether the `Tracker` call arrived before or after the test body returned* (the subclass `@After` runs before the base un-mocks `Tracker`), which answers the question in one run. When the probe says the work lands in time but CI disagrees, starve the IO dispatcher:

```bash
./gradlew :app:testDebugUnitTest --tests "*TheSuspectTest*" -PstarveTests=1 --rerun-tasks
```

Three measured caveats. **`--rerun-tasks` is mandatory** — without it the task stays `UP-TO-DATE`, the flag does nothing, and you get a "does not reproduce" from a run that never happened. **Shrinking the pool alone changes nothing**: one IO thread is plenty when nobody competes for it, so the test also has to occupy the dispatcher (`repeat(4) { CoroutineScope(Dispatchers.IO).launch { Thread.sleep(4_000) } }`); pool-of-one *plus* an occupant is what makes the work land after teardown. **Aim it at one test, never the suite** — over the whole suite it manufactures its own timeouts in `AddButtonScreen` tests and drowns the signal. It applies to `:app` only. Toggling the flag re-runs configuration, since the property is a configuration-cache input.

The step-by-step triage lives in the `jvm-flake-triage` skill (`.claude/skills/`), which agents pick up on their own.

**Reproduce before concluding anything.** These are invisible in a single run; loop the whole suite and dump the stack on the first red:

```bash
for i in 1 2 3 4 5; do ./gradlew :app:testDebugUnitTest --rerun-tasks || break; done
```

`scripts/flaky-report.sh` does **not** help here — it reads the instrumented history only (§ *Local UI test suite*). JVM flakes have no recorded history, so each one is investigated from scratch.

### Test fixtures: `clearForTest()`

Every DataStore-backed store ships a `@VisibleForTesting(otherwise = NONE) suspend fun clearForTest()` so test setUp can reset state without poking the file system. Mirror the pattern when you add a new store. References: `WelcomeStickerStore`, `DataStoreFirstFlagStore`, `DataStoreCounterStore`.

For tracker substitution use `AnalyticsTrackerProvider.setForTest(FakeAnalyticsTracker())` — never mock `AnalyticsTracker` directly. The fake lives in `:commons_android` test fixtures, pulled into call-site tests via `testImplementation testFixtures(project(":commons_android"))`.

### Local UI test suite

Instrumented UI/functional tests live under `app/src/androidTest/`. They drive a real emulator using Compose UI Test + Espresso + UI Automator + Espresso Accessibility Checks. CircleCI does not run them — see [ADR 0001](docs/adr/0001-local-ui-test-suite.md) for the rationale.

#### When to run

- After any change to a Composable, ViewModel, intent flow, navigation, deep link, or persistence layer.
- Not required for: CHANGELOG, copy strings, README, comments, off-device tooling config.

#### Setup (one-time)

```bash
# Creates the AVD `Android_14_API_34` (idempotent, ~5 min the first time including system image download)
./scripts/setup-test-emulator.sh
```

#### Run the full suite

```bash
./scripts/run-instrumented-tests.sh
```

The wrapper cold-boots the AVD with wiped userdata, waits for it, then runs `./gradlew :app:connectedDebugAndroidTest` against that emulator only (it pins the serial, so a physical device attached at the same time is ignored). The cold boot launches with `-gpu host` and widened resources (`-cores 6 -memory 4096`) so the guest renders on the host GPU instead of in software — faster and less flaky than the AVD defaults. Override per run with `EMULATOR_GPU` (use `auto` if `host` misbehaves on your machine), `EMULATOR_CORES`, `EMULATOR_MEMORY`.

**Always go through the wrapper — do not run `./gradlew :app:connectedDebugAndroidTest` against an already-running emulator.** A warm emulator degrades across back-to-back runs (`system_server` watchdog ANRs, hundreds of skipped frames), which surfaces as `ComposeTimeoutException` / `ComposeNotIdleException` flakes or an outright `Process crashed`. A cold boot resets that — a clean run finishes in ~3 min; a degraded one takes 15+ min or never completes. Rationale: [ADR 0001 § *Cold boot per run*](docs/adr/0001-local-ui-test-suite.md).

**When the run ends, so does the emulator — unless there is a failure on it to inspect.** The wrapper keeps the AVD up in exactly one case: the last run ended with **red tests**, so you can open the app on that device and read the state that failed. Every other outcome reclaims it (green: nothing left to see; boot failure: never a usable device; infra failure: no test ran; stall: the AVD is wedged and already killed). When it is left up it tells you on stderr, with the serial spelled out:

```bash
adb -s emulator-5554 emu kill                          # what the wrapper tells you to run
KEEP_EMULATOR=1 ./scripts/run-instrumented-tests.sh    # keep it even when green (debugging a flake)
KEEP_EMULATOR=0 ./scripts/run-instrumented-tests.sh    # always reclaim, even on red (chained/unattended runs)
```

With `RUNS>1` the decision follows the **last** run, since that is whose device is still standing. Rationale: [ADR 0001 § *Emulator lifetime after the run*](docs/adr/0001-local-ui-test-suite.md).

To hunt flakes, run several cold-booted passes in a row:

```bash
RUNS=3 ./scripts/run-instrumented-tests.sh
```

#### The run always ends — reading the exit code

The wrapper supervises the run under a watchdog, so it can no longer hang forever waiting on a wedged emulator (it used to: past ~test 100 the emulator could freeze and the run would simply never return, unnoticed for hours — [ADR 0001 § *Bounded termination*](docs/adr/0001-local-ui-test-suite.md)). **Read the exit code before you read the test report** — it tells you whether the reds are even real:

**Only one exit code means "go read the test report".**

| Exit | Meaning | What to do |
|---|---|---|
| `0` | All runs passed | — |
| `1` | Real test failures | Debug the test. Triage first with § *Is the red the emulator, or a real bug?* below |
| `124` | **Stall / hard cap — the emulator hung** | **Not a test failure.** Re-run the suite. Do not go debugging the test it died on — it never finished running |
| `3` | The build/install never reached the tests (compile error, `INSTALL_FAILED`, no device) | Read the Gradle log. There is no test report — no test ran |
| `2` | The emulator never booted | Check the emulator log; usually a broken AVD or a busy port |

While it runs, the wrapper prints a live per-test counter (`103/134 SearchOverlayTest#pinsACustomSound`), parsed from AndroidJUnitRunner's own logcat narration. That is the progress signal Gradle never gave you: a healthy run and a hung one used to look identical from the outside (both silent).

Three clocks bound the run, all env-overridable. There are two stall clocks rather than one because a run has two regimes, and using the tight one on the build phase is how a watchdog starts killing healthy runs:

- **`STALL_TIMEOUT_SECONDS`** (default `420`) — **test phase only**, i.e. after the runner announces `run started:`. From here TestRunner narrates every test, so silence really does mean the guest stopped executing. Floored at the runner's on-device `timeout_msec` (read from `app/build.gradle`): a value at or below it is raised automatically, because a deadlocked test is silent until that fires and names it — a tighter clock would kill the run blind, as a stall, right when the runner was about to report the deadlock as a real red.
- **`BUILD_STALL_TIMEOUT_SECONDS`** (default `900`) — **build phase**. Gradle's output isn't a tty, so there's no progress bar: a cold daemon, a cold Kotlin/Compose compile, or dependency resolution on a slow network are each legitimately silent for minutes.
- **`HARD_CAP_SECONDS`** (default `2700`) — total wall clock for one run, whatever it's doing. Backstop for a hang that keeps dribbling output; the stall clock is the primary detector, so this stays deliberately generous (2.3× the slowest complete run measured, 1186 s) — erring low would false-abort a healthy cold-cache run, which the calibration runs (warm-cache, same-commit) never exercised. It discounts an observed host sleep like the stall clock does, so a suspend doesn't cap a healthy run.

The defaults come from 8 measured runs (ADR 0001 § *Bounded termination*), and `STALL_TIMEOUT_SECONDS` is **not** sized against the slowest test (35 s) — it's sized against `timeout_msec` (300 s, `app/build.gradle`). A test deadlocked on-device goes completely silent until *its own* timeout fires and names it, so a stall clock under 300 s kills the run blind exactly when the runner was about to tell you which test hung. If you raise `timeout_msec`, raise this with it; `flaky-report.sh` warns when the two cross.

On a stall, a diagnostics bundle lands in `$TMPDIR/push-me-instrumented/diagnostics/run-<n>/` (per run, so a later stall doesn't wipe an earlier one's evidence): `summary.txt` — the phase, the test it died on, its index, and a **liveness probe** saying whether the *emulator froze* or the *device was fine and Gradle/ddmlib was stuck* (different bugs, different fixes) — plus the heartbeat, the TestRunner capture, the Gradle log, the emulator log and a full logcat. Read `summary.txt` first.

Two things the watchdog deliberately does **not** do: it never runs `./gradlew --stop` (that would kill every daemon on the machine, including the one your IDE is mid-sync on — killing the emulator is what actually frees a daemon wedged in ddmlib), and it never `pkill`s by emulator port (that would take down an unrelated emulator you happen to have on `5554`; it matches on the AVD name instead).

#### Run history & flaky detection

Every run — green, red, stalled, or dead on boot — appends itself to a local history. Read it with:

```bash
./scripts/flaky-report.sh          # all recorded runs
./scripts/flaky-report.sh 10       # just the last 10
```

It exists to answer the one question a red actually raises: **is this a known flaky, or did I just break it?** Without history that gets answered by feel, and both wrong answers are expensive — call a real regression "flaky" and you re-run it until it's green and ship the bug; call a flaky a "regression" and you lose an afternoon debugging a test that was already lying to you last week.

**Verdicts are decided per commit, and that is the entire algorithm.** Pooling runs across commits isn't a simplification, it's the bug: a test that was green for a month and that you broke today has "passed on other runs", so a pooled view would call it *flaky* and invite you to re-run a real regression until it goes green. Only same-commit evidence means anything.

- **🟡 FLAKY** — passed **and** failed within a single commit. That is what proves non-determinism: identical code, different outcome. Re-running is legitimate.
- **🔴 CONSISTENT** — failed *every* run of the commit it most recently failed on, and that commit ran more than once. Re-running will not help; this is a real red.
- **⚪ UNKNOWN** — seen failing, but only once for that commit. Not enough to tell the two apart, so it doesn't guess. **Re-run it** — that's what settles it.
- **⚠ truncated runs** — a run that recorded fewer tests than the runner announced. The instrumentation process died under a test (a StrictMode kill, a native crash) and everything after it never ran. It exits `1` like any red, so nothing else tells you that a "single failure" also skipped the other 110 tests — and its silence about them is not evidence they pass.
- **💤 stalls** — runs that never finished, grouped by where they died and whether **the host was asleep** (see below). A stall is not a test result: the tests after it never ran, so they can't be judged. Neither is a failed boot or a build error — those contribute no evidence about any test, because they executed none.
- **slowest tests (p95)** — the headroom left on `STALL_TIMEOUT_SECONDS`, counting only tests that *finished*. A red's `time=` is the clock that ran out, not work done: a test killed at `timeout_msec` reports a flat 300 s, and letting that count as "the slowest test" would calibrate the timeout against its own failure mode. The report also warns if the stall clock ever drops below `timeout_msec`.

Where it lives: `.instrumented-history/` in the **primary worktree** (resolved via `git rev-parse --git-common-dir`, so runs launched from sibling worktrees append to the *same* history instead of fragmenting it). Gitignored, and outside `build/` so `./gradlew clean` doesn't erase it. `runs.jsonl` is the permanent ledger — one line per run, forever, **carrying each red with its exception**, so the flaky memory outlives the artefacts. The per-run artefact dirs (result XML, heartbeat, full forensics for a stall) are pruned to the newest 30; once a run's artefacts are gone its reds are still named, they just stop contributing a denominator.

This covers the **instrumented** suite only. JVM flakes live in `./gradlew test` and are not recorded here.

#### If a run hangs, suspect your laptop before the emulator

The original "the emulator freezes past test 100" turned out to be **the Mac going to sleep**. A full suite outlasts the default idle-sleep timer, so kicking off a run and walking away is exactly what suspends the host mid-run: the guest freezes along with it, the instrumentation link doesn't survive the wake, and the run hangs forever — looking, from outside, just like a wedged emulator.

The wrapper now holds sleep off with `caffeinate -i` while it runs, and if the host suspends anyway it discounts that time instead of blaming the device (`summary.txt` reports `host_slept:`). If you ever see a stall with `host_slept: ~900s`, confirm with `pmset -g log | grep Sleep` — the bug is your power settings, not the AVD.

HTML report: `app/build/reports/androidTests/connected/debug/index.html`. Raw XML: `app/build/outputs/androidTest-results/connected/debug/`.

#### Is the red the emulator, or a real bug?

Before re-running, classify by **determinism and timing** — not every red is the degraded emulator:

- **Emulator flake** — `ComposeTimeoutException`, `ComposeNotIdleException`, `Process crashed`. Non-deterministic, varies run to run, usually on a slow pass. A clean cold boot (or freeing host load) makes it pass. Re-run via the wrapper.
- **Deterministic bug** — `Failed to inject touch input. Reason: Expected exactly '1' node but found '2'`, or an `assertCountEquals` mismatch. Fails **instantly and identically every run**, cold boot included. The `inject touch` wording is misleading: Compose resolves the single target node *before* sending input, so this throws in the test process and the emulator is never invoked. It means matcher ambiguity — two real nodes in the tree (read the dump: two distinct rows) — i.e. a **test-isolation / seeding bug**, not the AVD. **Re-running never helps.** Fix the data the test renders. Rationale: [ADR 0001 § *Not every red is the emulator*](docs/adr/0001-local-ui-test-suite.md).

#### Run a single test class

Any extra arguments are passed straight through to Gradle:

```bash
./scripts/run-instrumented-tests.sh \
  -Pandroid.testInstrumentationRunnerArguments.class=com.github.barriosnahuel.vossosunboton.ui.home.SearchOverlayTest
```

#### Synchronization

`waitForIdle()` only flushes Compose recompositions — not the `DataStore → StateFlow → render` chain (canonical race, PR #1111). For nodes whose existence depends on ViewModel/DataStore state, use the `awaitNode*` helpers in `app/src/androidTest/.../ComposeTestExtensions.kt` (rationale in KDoc):

```kotlin
composeRule.awaitNodeWithContentDescription(pinLabel()).performClick()
composeRule.awaitNodeWithText(homeTabLabel()).assertIsDisplayed()
composeRule.awaitNode(hasSetTextAction()).performTextInput(name)
```

Bare `waitForIdle()` / `waitUntil { onAllNodes(...).isNotEmpty() }` is still correct after deterministic actions (`performClick`, `pressBack`), before negative assertions (`assertCountEquals(0)`), before `.onFirst()` chains, and when the matcher would multi-match (the helpers' terminal `onNode*` throws on multi-match). The one-line rule also lives in `CLAUDE.md` § *Local UI test suite*.

## Performance 📈

Three complementary layers — reach for the one that matches the question:

| Layer | What it does | When to reach for it |
|---|---|---|
| **Baseline Profile** (`app/src/main/baseline-prof.txt`) | AOT-compiles the cold-start path so first launches are fast | Make startup faster; regenerate when the startup path changes (§ *Baseline Profile* below) |
| **Macrobenchmark** (`:macrobenchmark`) | Statistical on-device numbers for cold start, scroll and the first-run journey — the **assertable regression gate** for slow-frame jank | Prove or measure a regression with numbers; validate the Baseline Profile |
| **Frozen-frame crash gate** (debug JankStats) | **Fails loud** in manual debug on a repeated main-thread block, like StrictMode | Catch an egregious block the moment you hit it by hand — no script, no watching logcat |

Rule of thumb: slow-frame jank is *measured* (Macrobenchmark); a *frozen* frame — a main-thread block — is *gated* (the crash gate). Complementary, not redundant. The first two are documented immediately below; the gate is § *Frozen-frame crash gate (JankStats)*.

The `:macrobenchmark` module (`com.android.test`, AndroidX Macrobenchmark) measures LandingActivity's cold start and sound-list scroll on a **real device or emulator** — the on-device half of the entry-screen jank investigation (Firebase Performance flags the regimes; these reproduce them with numbers). It targets the app's release-like `benchmark` build type (non-debuggable, minified, profileable), so the numbers track what users get — not the debug build. Architecture + rationale (why synchronous atomic seeding, why not real files, relationship to ADR 0004): [ADR 0015](docs/adr/0015-macrobenchmark-seeding-architecture.md).

### Run it

```bash
./gradlew :macrobenchmark:connectedBenchmarkAndroidTest
```

Needs a connected device/emulator (API 28+; metrics are most reliable on API 29+, where the build is profileable). Results land in `macrobenchmark/build/outputs/connected_android_test_additional_output/` (JSON + Perfetto traces), with a summary in the Gradle output. In Android Studio, run a benchmark class from the gutter. CircleCI does not run benchmarks (no device), same as the instrumented suite (§ *Local UI test suite*).

### What it measures

- **`StartupBenchmark`** — cold start across three `CompilationMode`s: `None` (no AOT — fresh install), `DEFAULT` (warmed), and `Partial(Require)` (the committed Baseline Profile). Brackets the AOT spread and validates the profile.
- **`ScrollBenchmark`** — `FrameTimingMetric` while flinging the sound list at **20 / 50 / 200** items, to expose whether scroll jank scales with list size (hypothesis H2 — Fase 3 found it does not). The list is seeded to exactly N synthetic sounds via a launch-intent extra handled by the benchmark build type's `CustomBuildTypeApplication` (a release-like override; never reaches release or debug). Seeding is synchronous and atomic so the measured scroll always traverses exactly N — see [ADR 0015](docs/adr/0015-macrobenchmark-seeding-architecture.md).
- **`TapLatencyBenchmark`** — tap-to-sound latency: how long from tapping a sound row's Play button until playback starts, measured through the `BompTapToSound` async trace section emitted at the ViewModel boundary (engine-agnostic, so numbers stay comparable across playback-engine changes). Taps a seeded row backed by real audio bytes; `StartupMode.COLD` so every iteration is a first tap against a fresh player. **Physical device only** — emulator audio/disk starvation makes latency numbers meaningless. Budget: **≤ 100 ms** (ADR 0022). The current number is the **last row of `macrobenchmark/RESULTS.md`** — read it there, not here, and read the median: a single run's own samples span tens of ms, so a small delta between rows is not a signal.

  **When to run it (manual, like the rest of the module — CI has no device):** before merging any change to the playback engine or the tap dispatch path (`PlayerControllerImpl`, `MediaPlayerHelper`, `SoundsViewModel.playOrStop`, the trace-span wiring), and once per release alongside the Baseline Profile validation. **There is no automatic ms threshold** — Macrobenchmark reports statistics (min/median/max + JSON under `macrobenchmark/build/outputs/connected_android_test_additional_output/`); the run fails only on execution errors (row not found, trace section missing). The gate is the human comparing the median against the ≤100 ms budget and the previous baseline, exactly like the Baseline Profile flow. **Every run appends a row to `macrobenchmark/RESULTS.md`** — the committed, append-only series that answers "what was it before?". Run just this benchmark with:

  ```bash
  ./scripts/run-tap-latency.sh                      # set ANDROID_SERIAL if several devices are attached
  ```

  **Go through the wrapper, not the Gradle task.** In the 2026-09-17 session four runs (~20 min of
  builds) were thrown away on conditions `adb` answers in two seconds: a locked screen — which
  surfaces 15 s later as `Playable seeded sound didn't render within 15000 ms`, naming the symptom
  and never the cause — a battery below AndroidX's 25% floor, which it reports only *after* the
  ~4 min build, a `versionCode` downgrade while measuring an older tag as a control, and the device
  locale. The wrapper checks all of them **before** starting Gradle, re-probes the device when a run
  fails so the message names the real cause, and maps the outcome onto four exit codes: **only `0`
  means there is a number, only `1` means go look at the app**; `2` is "the bench could not measure"
  and `3` is "the build never got there".

  **Comparing two builds.** A row measured on a different OS build is not a comparison — it is a
  different bench (see the 2026-09-17 note in `RESULTS.md`, where that mistake nearly became a
  recorded regression). So: check the baseline ref out in a **sibling worktree** (§ *Creating a new
  worktree*) — never let a measurement move `HEAD`, the `google-services.json` overrides are
  per-worktree — and **alternate runs**, A then B then A then B, in one session on one device, so a
  drift in the phone lands on both sides. From the older worktree the script does not exist yet;
  invoke it by absolute path from the primary one. Append **every** run to `RESULTS.md`, controls
  included: those control rows are what make the next comparison cheap.

- **`FirstRunJourneyBenchmark`** — `FrameTimingMetric` + `StartupTimingMetric` over a brand-new user's first session, the context where low-tier devices report their LandingActivity slow frames in the field: `pm clear` (no sounds, welcome audio and its swipe hint not yet consumed) → cold start → play the welcome audio → onboarding tour through all 3 steps → the Import Hub sheet it lands on, opened and closed → 10 s idle on the welcome-only list. Two `CompilationMode`s: `None` (a fresh install, first-run JIT included) and `Partial(Require)` (the committed Baseline Profile) — the gap between them is the JIT cost, what remains is steady rendering cost. Nodes are found by resource-id (Compose test tags exposed through `testTagsAsResourceId` on LandingActivity's root and on the Hub sheet's own window), so it runs in any device locale. Needs a device **with a microphone** — without one the Hub is skipped and the run fails, saying so. 10 iterations per mode, ~40 s each (6.5–17 min per mode on an emulator, where some iterations stalled for minutes). Emulator numbers only prove the journey runs; the signal comes from **physical low-tier devices**, which is what Test Lab is for (below).

- **`InteractionToNextPaintBenchmark`** — an Android analog of web [Interaction to Next Paint](https://web.dev/articles/inp): per tap, the time from the tap's `ACTION_UP` reaching the system to the **present** time of the first app frame drawn after the app handled it (`inpTapToPresentMs`, one sample per tap, so the JSON carries p50/p90/p95/p99), plus the input-handling part alone (`inpTapHandledMs`). It walks the onboarding tour's 3 steps (the open-the-tour part runs in setup, untraced) twice: `…PulseOn` (`animator_duration_scale 1`, the tour's infinite pulse running) and `…PulseOff` (`0`, which the app reads as reduce-motion — pulse static). Same device, same build, so the gap between the two is what the pulse costs a tap. The metric (`InteractionToNextPaintMetric`, a `TraceMetric`) needs no app instrumentation: it reads the injected input events, the app's `deliverInputEvent` and `Choreographer#doFrame` slices, and FrameTimeline's SurfaceFlinger display frame from the trace Macrobenchmark already records. It can under-read by one vsync when a tap is consumed inside a frame whose recomposition already ran. The test sets the global animator scale and restores the original after each test. Physical device for numbers (Test Lab command below, with `--test-targets "class com.github.barriosnahuel.vossosunboton.macrobenchmark.InteractionToNextPaintBenchmark"` and `--timeout 20m`; Test Lab ships animations off, which is why the "on" variant sets the scale itself).
  - **What the span covers — same span as web INP, not end-to-end.** Finger-to-pixel latency has four legs; the metric measures only **B**:

    ```
    finger on glass → panel/driver detects → system gets UP → app handles → app draws → SurfaceFlinger presents → display scans to the row → pixel changes
    |------------------ A ------------------|-------------------------- B (measured) --------------------------|------------ C ------------|---- D ----|
    ```

    **A** touch panel + driver (≈ 10–30 ms on phones; absent here because UiAutomator injects the event), **C** display scan-out down to the tapped row (0–1 refresh), **D** LCD pixel response (≈ 5–10 ms). A/C/D are typical-phone estimates, not measured on our devices. Web INP also starts at the OS input event and ends at frame presentation, so **compare `inpTapToPresentMs` against INP's thresholds (≤ 200 ms "good"), not against the ~100 ms "feels instant" budget, which is end-to-end (A+B+C+D)**. A, C and D are identical across `…PulseOn` / `…PulseOff`, so the gap between variants is exact up to the one-vsync under-read. For a true end-to-end number, film a real finger at ≥ 240 fps.

### Run on Firebase Test Lab (physical devices)

The app APK is the `benchmark` build type; the test APK is `:macrobenchmark` (self-instrumenting, so the test APK runs the instrumentation and drives the app as a separate package):

```bash
./gradlew :app:assembleBenchmark :macrobenchmark:assembleBenchmark
gcloud firebase test android run \
  --type instrumentation \
  --app app/build/outputs/apk/benchmark/app-benchmark.apk \
  --test macrobenchmark/build/outputs/apk/benchmark/macrobenchmark-benchmark.apk \
  --test-targets "class com.github.barriosnahuel.vossosunboton.macrobenchmark.FirstRunJourneyBenchmark" \
  --device model=lion,version=34 \
  --device model=a16,version=35 \
  --timeout 45m \
  --no-performance-metrics \
  --no-record-video \
  --directories-to-pull /sdcard/Android/media/com.github.barriosnahuel.vossosunboton.macrobenchmark
```

- **Devices:** `lion` (moto g04, nearest sibling of the field's moto g04s) and `a16` (Galaxy A16) are the bad-tier models; add a low-end that looks fine in the field (e.g. `java`, moto g20) and a Pixel as controls. Confirm ids with `gcloud firebase test android models list` first — the catalog changes.
- **Results:** with no output-dir argument, Macrobenchmark writes `<test package>-benchmarkData.json` plus one Perfetto trace per iteration to the test package's media directory — the path above. `--directories-to-pull` copies it into the matrix's results bucket; open the traces in [ui.perfetto.dev](https://ui.perfetto.dev).
- **No instrumentation args.** `androidx.benchmark.suppressErrors` exists for emulators and debuggable builds; a physical device running the `benchmark` build type needs none, and suppressing there would hide a real misconfiguration. Leave the orchestrator off (the default): each iteration already resets app state with `pm clear`.
- **`--no-performance-metrics` / `--no-record-video`:** Test Lab's own CPU/memory sampling and screen recording run on the device during the test; turning them off keeps that load out of the frame timings.
- **Timeout:** the two tests took 23 min together on an emulator (one mode 6.5 min, the other 17 with stalled iterations), and a low-tier device is slower — so ask for the physical-device max of 45 min, and if a device still times out, run each test as its own matrix with `--test-targets "class com.github.barriosnahuel.vossosunboton.macrobenchmark.FirstRunJourneyBenchmark#firstRunJourneyNoCompilation"` (and the same for `#firstRunJourneyBaselineProfile`).
- **Firebase config:** build the APKs from a set-up worktree (§ *Firebase config file*), same as any local benchmark run.
- **Deprecation:** Firebase Test Lab shuts down on 2027-09-30 ([gcloud reference](https://docs.cloud.google.com/sdk/gcloud/reference/firebase/test/android/run)); its replacement is Google Cloud's Developer Device Platform (`gcloud beta device-run sessions submit instrumentation`, with `--apps`, `--device=lion-34`, `--paths-to-pull`, `--instrumentation-timeout`). Same APKs and paths.

### Baseline Profile (manual, no plugin)

The cold-start hot path is AOT-compiled from `app/src/main/baseline-prof.txt`, which AGP bakes into the release/`benchmark` APK (`assets/dexopt/baseline.prof`). We **don't** use the `androidx.baselineprofile` plugin: it would auto-create variants that overlap our `benchmark` build type and rewire the `:macrobenchmark` module (consolidating onto the plugin is a deferred follow-up). Instead the profile is generated by hand and committed; regenerate it when the startup path changes meaningfully.

The profile must reflect the **real release startup path** with **real (non-obfuscated) names** (so AGP remaps them through R8 when it bakes the profile into the minified release), so generation runs against the **`nonMinifiedRelease`** build type — the real release code (its own `CustomBuildTypeApplication` in `src/nonMinifiedRelease` mirrors `src/release` — source sets resolve by build-type name, not `initWith`) but un-minified. (Generating against `debug` would capture debug-only code: StrictMode, the seeder, the debug `Application`; against the minified `benchmark` it would capture obfuscated names.) One command does it — install `nonMinifiedRelease`, run the `BaselineProfileGenerator`, pull into `app/src/main/baseline-prof.txt`:

```bash
./scripts/generate-baseline-profile.sh        # set ANDROID_SERIAL if several devices are attached
```

**Run the whole flow on a physical device** — generation *and* validation on the same handset, in one pass. Generation itself is device-agnostic (the profile is a code-path snapshot, not a timing, so any device or emulator would collect identical rules), but the **mandatory validation step only works on real hardware**: emulators report inverted AOT numbers, so they can't tell you the profile actually helps. Since a real device is required for validation anyway, generating on it too removes a second pass and the recurring "device or emulator?" decision — there is no scenario where reaching for an emulator helps here. After generating, review the diff and commit, then **validate**: `StartupBenchmark.startupBaselineProfile` (`CompilationMode.Partial(Require)`) should land near `startupDefaultCompilation` and well under `startupNoCompilation`.

### Frozen-frame crash gate (JankStats)

Debug-only, the rendering sibling of StrictMode. `JankStatsLogger` installs JankStats per Activity (logs janky frames by screen to Logcat); `FrozenFrameGate` turns a **repeated frozen frame** into a process crash. Source of truth: `app/src/debug/.../FrozenFrameGate.kt` + `JankStatsLogger.kt`. Decision + full rationale (why frozen-only, why not `isJank`, why not total frame duration, why log-only under instrumentation): [ADR 0016](docs/adr/0016-jankstats-frozen-frame-crash-gate.md).

**What fires it** (two tiers, after each screen's 5 s startup settle and minus the allowlist): a **single egregious frame ≥ 1.5 s** crashes immediately (an unambiguous block, even one-shot on a screen you visit once); in the ambiguous **700 ms–1.5 s** band — a main-thread block, *not* GPU slowness — it takes the **2nd** frozen frame within a 5 s window (a lone one, or two far apart, is absorbed as an environmental hiccup). Crash message: `JankStats: frozen frame exceeded 700ms (debug jank gate)`.

**When it does NOT fire:** under instrumentation (`connectedAndroidTest` / the local UI suite) the crash is **suppressed** — the cold-boot emulator emits multi-second frozen frames from its own starvation that aren't real blocks (ADR 0016). Those runs keep the log; the line `frozen-frame crash gate log-only — under instrumentation` confirms it. The gate's home is **manual / real-device** debug use.

**Triage when it fires** (same order as the StrictMode tree, § *Terminal: StrictMode violations*):

1. **Top app-code frame is ours** (`com.github.barriosnahuel.vossosunboton.*`) → a real main-thread block on that screen. Fix the production code (move the work off the main thread). Don't allowlist.
2. **A known-legit heavy render we own** (e.g. the first paint of a deliberately huge list) → add a `KnownHeavyFrame` to the allowlist in `FrozenFrameGate.kt` (grep marker `frozen-frame-allowlist`), same spirit as StrictMode's `KnownThirdPartyViolation`.
3. **Suspected environment** (a thermally-throttled real device) → it already needs 2 frozen frames within 5 s; if it still misfires on real hardware, that's the signal to tune the constants — see ADR 0016.

## Platform upgrades
### API Level
⚠️ Remember to change not only the compile/target API levels but the tests config too. Check [`AbstractRobolectricTest`](/app/src/test/java/com/github/barriosnahuel/vossosunboton/AbstractRobolectricTest.kt).

### Gradle upgrade
As described at [Gradle docs#Adding wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html#sec:adding_wrapper) you must run:

    > ./gradlew wrapper --gradle-version ${desiredVersion}

## Firebase config file ⚙️

The repo commits **scrubbed dummies** at `app/src/debug/google-services.json` and `app/src/release/google-services.json` (real `project_id` / `project_number` / `package_name`, fake `mobilesdk_app_id` and `api_key`) so CI can compile and GitGuardian doesn't flag real Firebase API keys. Two Firebase projects back the build types: `bomp-prod` (release) and `bomp-debug` (debug). The Google Services Gradle plugin auto-resolves the per-variant JSON by `package_name`.

To run local builds against the real Firebase projects, swap the dummies for the files downloaded from Firebase Console, then mark them skip-worktree so accidental edits don't reach the index:

    > cp /path/to/real/google-services-release.json app/src/release/google-services.json
    > cp /path/to/real/google-services-debug.json   app/src/debug/google-services.json
    > git update-index --skip-worktree app/src/release/google-services.json
    > git update-index --skip-worktree app/src/debug/google-services.json

### Creating a new worktree

Worktrees live as **siblings of the primary worktree**, never nested under `.claude/` — a nested worktree gets indexed by the IDE as a separate project in the same window, cluttering navigation. Name them `push-me-<topic>`:

```bash
git worktree add ../push-me-<topic> -b <branch> origin/develop
```

A committed `WorktreeCreate` hook (`.claude/hooks/create-sibling-worktree.sh`, registered in `.claude/settings.json`) applies the same layout to worktrees the Claude Code harness or its subagents create — they land as `../push-me-<name>` instead of the harness default `.claude/worktrees/<name>`. The hook resolves the primary worktree root via `git rev-parse --git-common-dir`, so it works even when invoked from inside a linked worktree.

The dummies land checked-in on the new worktree but the real configs, the release signing files and the bundled audio files don't follow — the swap-and-skip-worktree state is per-worktree. The `WorktreeCreate` hook runs `./scripts/setup-worktree.sh` automatically when the Claude Code harness creates the worktree. For worktrees created by hand, run it once from the new worktree's root:

```bash
./scripts/setup-worktree.sh
```

The script is idempotent — re-running on an already-set-up worktree exits without changes. Equivalent manual sequence (for reference / when the script is unavailable):

```bash
cp "$(git rev-parse --git-common-dir)/../app/src/release/google-services.json" app/src/release/google-services.json
cp "$(git rev-parse --git-common-dir)/../app/src/debug/google-services.json"   app/src/debug/google-services.json
git update-index --skip-worktree app/src/release/google-services.json
git update-index --skip-worktree app/src/debug/google-services.json
mkdir -p model/src/debug/res/raw
cp "$(git rev-parse --git-common-dir)/../model/src/debug/res/raw/"*.mp3 model/src/debug/res/raw/ 2>/dev/null || true
cp "$(git rev-parse --git-common-dir)/../model/src/debug/res/raw/"*.ogg model/src/debug/res/raw/ 2>/dev/null || true
install -m 600 "$(git rev-parse --git-common-dir)/../"{nahuelbarrios.keystore-appbundle.pkcs12,secure.properties} . 2>/dev/null || true  # gitignored; § Signing
```

This is distinct from the swap-from-disk procedure above (used the first time you set up a fresh clone). The worktree-copy variant assumes the primary worktree already has the real files in place.

### Cleaning up merged worktrees

Worktrees created per task — by the `delegate` Claude Code skill (user-level, **not** in this repo), by harness subagents, or by hand — accumulate after their PR merges: `deleteBranchOnMerge` drops the *remote* branch, but the **local** worktree and branch linger. `scripts/cleanup-merged-worktrees.sh` removes them automatically. The full rationale (why keyed on the PR's merged commit and not git ancestry/branch name, why not `core.hooksPath`, how it relates to the harness's own cleanup) is in [ADR 0014](docs/adr/0014-worktree-lifecycle-sibling-layout-and-cleanup.md) — this section is the operator's how-to.

**Trigger.** The committed `.githooks/post-merge` hook runs the script on the `git pull` of `develop` that follows a merge (only on `develop`; always exits 0, so it can never block a pull).

**What it does.** For each linked worktree, it removes the worktree + its local branch **only if** a `MERGED` PR for that head landed this exact commit (`headRefOid` == the worktree's tip) and no PR is still `OPEN`; then `git fetch --prune`s dead `origin/*` refs. It never touches the primary worktree, protected branches (`develop`, `gh-pages`, `feat/gh-pages-*` — the `PROTECTED_BRANCHES` list at the top of the script), detached or dirty worktrees (kept with a warning, never `--force`), or orphan local branches with no worktree (e.g. `backup/*`). Any `gh` failure or tip mismatch ⇒ *keep* (fail-safe).

Preview without changing anything (side-effect-free):

```bash
./scripts/cleanup-merged-worktrees.sh --dry-run
```

**Tests.** `scripts/test-cleanup-merged-worktrees.sh` is a self-contained behaviour test (pure bash + git — no network/`gh`/extra tooling: it builds a throwaway repo with real worktrees and shims `gh`), mutation-tested to fail if the keep/remove decision regresses. Runs in CI as the `worktree-cleanup-test` job; run it locally the same way:

```bash
./scripts/test-cleanup-merged-worktrees.sh
```

**Installation.** `scripts/install-hooks.sh` writes a stub into `$(git rev-parse --git-common-dir)/hooks` for each file in `.githooks/`. The stub runs the current branch's version of that hook ([ADR 0032](docs/adr/0032-git-hooks-installed-as-stubs.md)). A committed `SessionStart` hook in `.claude/settings.json` re-arms it every session (a fresh clone self-arms on its first session; the stubs then persist for terminal `git pull`s). Arm it by hand for a clone you won't open in Claude Code — **not** via `core.hooksPath`, see [ADR 0014](docs/adr/0014-worktree-lifecycle-sibling-layout-and-cleanup.md):

```bash
./scripts/install-hooks.sh
```

### Editing the committed dummy

To **edit the committed dummy itself** (rare — only when adding fields the plugin needs, or when scrubbing differently). Naively running `--no-skip-worktree` then `git add` would stage the real file from the working tree and leak `AIza…` keys, so use this safe sequence per file:

    > # 1. Stash the real file outside the worktree
    > mv app/src/release/google-services.json /tmp/google-services-release-real.json
    > # 2. Drop skip-worktree and restore the dummy from HEAD
    > git update-index --no-skip-worktree app/src/release/google-services.json
    > git checkout HEAD -- app/src/release/google-services.json
    > # 3. Edit the dummy and stage it
    > $EDITOR app/src/release/google-services.json
    > git add app/src/release/google-services.json
    > # 4. Restore the real file and re-arm skip-worktree
    > mv /tmp/google-services-release-real.json app/src/release/google-services.json
    > git update-index --skip-worktree app/src/release/google-services.json

Repeat for `app/src/debug/google-services.json`. Before committing, verify with `git diff --cached app/src/release/google-services.json` (and the debug one) — if you see an `AIza…` key or a non-dummy `mobilesdk_app_id`, abort and restart the sequence.

## Backup & restore testing 💾

To manually verify Auto Backup saves and restores custom sound metadata, use `bmgr` via `adb`:

1. **Trigger a backup:**

       adb shell bmgr backupnow com.github.barriosnahuel.vossosunboton.debug

2. **List available backup sets** (to find the restore token):

       adb shell bmgr list sets

3. **Restore from a backup set:**

       adb shell bmgr restore <token> com.github.barriosnahuel.vossosunboton.debug

4. **Wipe the backup for this app from the active transport** (e.g. start over from scratch on Drive):

       adb shell bmgr list transports                                                # find the active (*) Drive transport
       adb shell bmgr wipe <transport> com.github.barriosnahuel.vossosunboton.debug

   Scoped to the package — other apps' Drive backups are untouched. Pair with `adb shell pm clear com.github.barriosnahuel.vossosunboton.debug` to also wipe local state, otherwise the next `backupnow` re-uploads what is still on the device.

> Requires a device or emulator with Google Mobile Services. Does not work on stock AOSP emulators.

### On-device data paths

When debugging what the app actually persists, these are the two files/directories to inspect (paths use the `.debug` suffix from `applicationIdSuffix`; release builds drop it):

| What | Path |
| -- | -- |
| Sound metadata (DataStore Preferences, JSON-encoded `StoredSound` list) | `/data/data/com.github.barriosnahuel.vossosunboton.debug/files/datastore/bomps.preferences_pb` |
| Custom audio files (the actual `.mp3` saved from the share sheet) | `/storage/emulated/0/Android/data/com.github.barriosnahuel.vossosunboton.debug/files/Music/` |

The DataStore file is binary Protobuf wrapping our `sounds_json` string — the JSON itself is plain text inside, so `strings` reveals the contents without needing protoc:

```bash
# List the datastore directory
adb shell run-as com.github.barriosnahuel.vossosunboton.debug ls -la files/datastore/

# Dump the JSON payload (readable)
adb shell run-as com.github.barriosnahuel.vossosunboton.debug cat files/datastore/bomps.preferences_pb | strings

# Pull a copy locally (for diffing across runs, attaching to a bug, etc.)
adb exec-out run-as com.github.barriosnahuel.vossosunboton.debug cat files/datastore/bomps.preferences_pb > bomps.preferences_pb

# List the audio files
adb shell ls -la /storage/emulated/0/Android/data/com.github.barriosnahuel.vossosunboton.debug/files/Music/
```

The audio directory is app-private external storage — no special permission needed for `adb shell ls`, but `run-as` is required for the internal `dataDir`.

## Logcat 😿

### Android Studio: Remove all dev tools (*a.k.a. !Dev Tools*)

| Field     | REGEXP |
| --        | -- |
| TAG       | `^(?!(?:FirebasePerformance|FA|LeakCanary|FirebaseRemoteConfig|zygote|Choreographer|OpenGLRenderer|Adreno|vndksupport|SoLoader|ApkSoSource)$).*$` |
| Package   | `com.github.barriosnahuel.vossosunboton` |

### Terminal: Only Firebase Performance Monitoring 💯

You can filter logcat messages by:

> adb logcat -s FirebasePerformance

### Terminal: StrictMode violations 🚨

The debug build's `StrictModeConfigurator` silences known third-party noise and routes every surviving violation through `Tracker.track`, so the logcat line uses the `Tracker` tag and the message starts with `StrictMode: <ViolationClass>`. The cleanest filter is to grep for the prefix:

```bash
adb logcat -d | grep StrictMode
```

If you also want to scope by tag (cuts unrelated `Tracker.track` non-fatals from MediaPlayer, etc.), combine:

```bash
adb logcat -d -s Tracker:E | grep StrictMode
```

Empty output means every detected violation matched a `KnownThirdPartyViolation` entry — none reached Crashlytics either. When one does show up, triage in this order (the order CLAUDE.md § *StrictMode debug audit* summarizes):

1. **Top app-code frame is ours** (`com.github.barriosnahuel.vossosunboton.*`): fix the production code. Don't filter.
2. **Scopable to a known-OK call-site we own** (e.g. SDK init that legitimately reads disk on first call): wrap with `StrictMode.allowThreadDiskReads()` + `try/finally` at the call-site. Canonical: `AnalyticsTrackerProvider.createTracker`. Don't add a matcher.
3. **Third-party class running its own code** (Compose, Espresso, GMS, framework finalizers): add a `KnownThirdPartyViolation` with a comment naming the library + upstream issue (when public). Use `methodNameContains` when the class prefix would over-match (`android.os.StrictMode` itself does); use `fileNameContains` when classes are obfuscated and unstable (GMS Dynamite ships as `m7.*` etc.).

## Resources 🎨
- **Color palette:** Neo-Club (ink × acid), a custom palette designed for Bomp. Single source of truth is [`app/src/main/java/com/github/barriosnahuel/vossosunboton/ui/theme/AppTheme.kt`](app/src/main/java/com/github/barriosnahuel/vossosunboton/ui/theme/AppTheme.kt) — see `CLAUDE.md` § "Design system" for the role mapping and contrast guarantees.
- **Launcher icon:** rendered from the SVG masters under [`store-listing/brand/`](store-listing/brand/) (`launcher-fallback.svg` for Android < 8; the adaptive vector at [`app/src/main/res/mipmap-anydpi-v26/app_ic_launcher.xml`](app/src/main/res/mipmap-anydpi-v26/app_ic_launcher.xml) for Android 8+). Export pipeline (`rsvg-convert`) is documented in `CLAUDE.md` § "Store listing asset generation".
- In-App icons using: [Material Symbols](https://fonts.google.com/icons)

**Semantic role → intent mapping** — the full table CLAUDE.md § *Design system* points to. `AppTheme.kt` (`LightColors` / `DarkColors`) is the source of truth for the per-mode token; this is the reach-for-it reference:

| Role | Light | Dark | Used for |
|---|---|---|---|
| `primary` | AcidDark | Acid400 | Nav text, active labels |
| `primaryContainer` | Acid400 | Acid400 | FAB, buttons, swipe-pin bg, search accent |
| `onPrimaryContainer` | Ink1000 | Ink1000 | Text/icons on acid fills |
| `secondary` | Ink1000 | Ink900 | Top-bar backgrounds (always dark) |
| `onSecondary` | Paper | Paper | Top-bar title and icons |
| `surfaceVariant` | Ink50 | Ink900 | Card backgrounds, bottom-nav background |
| `onSurfaceVariant` | Ink500 | Ink300 | Card muted text, unselected nav icons |
| `inverseSurface` | Ink800 | Paper | Snackbar background |
| `inversePrimary` | Acid400 | AcidDark | Snackbar action button text |
| `error` / `errorContainer` | Blood scale | Blood scale | Swipe-delete background, error states |

## Signing 🔑

The following files must be located into the root dir (neither is committed):
- `nahuelbarrios.keystore-appbundle.pkcs12`
- `secure.properties` — holds `key.alias`, `key.password`, `store.password`

Debug builds use the included debug keystore, so no signing setup is needed for them.

Without both files, any task that signs a release (`bundleRelease`, `assembleRelease`, `installRelease`, `build`, …) **fails at `validateSigningRelease`** with a "keystore not found" error pointing at a `MISSING-release-signing-files…` path — a release signed with the debug key is rejected by Play. In a linked worktree `./scripts/setup-worktree.sh` copies both files from the primary — re-run it in worktrees created before this rule. For a throwaway release build that never reaches Play (CI does this), opt in with `-PallowDebugSignedRelease=true`. Release tasks that don't sign (`lintVitalRelease`, `compileReleaseSources`) and the `benchmark` / `nonMinifiedRelease` build types don't need the key.

**Temporary — routine build is `./gradlew app:assembleDebug`, not `app:build`.** `build` includes `assembleRelease`, so since [#1382](https://github.com/barriosnahuel/bomp/pull/1382) it fails on any checkout without the signing files (fresh clones, outside contributors, agent worktrees whose primary lacks them). Stopgap until release signing stops needing per-worktree secret copies — planned in `../push-me-backlog/tech-debt/2026-11-23-release-signing-secrets-copied-per-worktree.md` (Keychain-backed signing after the AGP 9.4.1 bump); revert this note when that lands.

## Release builds 📦

Release-only Gradle commands (need the signing files above in the project root):

```bash
./gradlew app:lintVitalRelease   # Android lint, release variant — the release lint gate
./gradlew app:bundle             # Build the AAB for Play Store upload
```

### Versioning

**Calendar Versioning** — the user-facing version and the GitHub tag are the same string (bar the `v` prefix): cut month plus a monthly counter.

- **`versionName`** (what the Bomper sees in Play / "Acerca de") is **`YYYY.MM.N`** — cut month + a 1-based counter within the month (e.g. `2026.07.1`; a second July release is `2026.07.2`). The date *is* the version: it tells the Bomper how fresh the app is, and the `.N` matches the release tag / title / CHANGELOG header 1:1, so an "Acerca de" string maps straight to a GitHub release. No SemVer `MAJOR.MINOR.PATCH`. Two same-month releases differ by `.N` (and by `versionCode`). Rationale for carrying the counter here (not just on the tag): [ADR 0025](docs/adr/0025-versionname-carries-monthly-counter.md).
- **`versionCode`** stays a **monotonic integer**, bumped +1 per release, independent of `versionName` (Play Store requirement). It is the true build identity.
- **GitHub tags + `CHANGELOG.md` headers** are **`vYYYY.MM.N`** — the `v`-prefixed cut month plus a 1-based counter within the month (e.g. `v2026.07.1`; a second July release is `v2026.07.2`). The counter keeps tags unique at any cadence, and — unlike a cut *date* — the name is knowable before the cut, which is what lets a **milestone** exist while PRs are still being opened (CLAUDE.md § *Labels and milestone*; the cut creates the next one, [ADR 0029](docs/adr/0029-one-open-milestone-invariant.md)); git already records the cut date on the tag. Rationale + trade-off vs the earlier day-precision scheme: [ADR 0023](docs/adr/0023-monthly-sequential-release-tags.md).
- **The GitHub release *title*** (the release name, separate from the tag) is **`vYYYY.MM.N - <short description>`** — the same version anchor plus a warm one-line hook in the What's New voice (§ *Copy guide → Store "What's New" voice*), e.g. `v2026.07.1 - Your Vault comes with you`. Content-forward and warm (say *what* shipped), not technical. The tag and CHANGELOG header stay bare `vYYYY.MM.N` — the milestone is named after the bare tag — so only the cosmetic title carries the description. Rationale: [ADR 0026](docs/adr/0026-release-title-carries-short-description.md).
- **Forward-only frontier:** releases through `v2.3.0` were SemVer and stay as-is in tags / CHANGELOG / history. CalVer governs from the first cut after this change onward.

### Pre-release checklist

A **seed** — expand it as the release process is formalized (the Play rollout that follows the cut is in § *Publishing to Play*). Before cutting a release:

- [ ] **Hold the device for the whole benchmark session** — one cabled physical device (wireless ADB drops ~25–30 min in), unlocked, English locale. **Setup once:** `adb shell svc power stayon true`; **teardown once, after the last run:** `adb shell settings put global stay_on_while_plugged_in 0` (or the value it had). Restoring between runs lets a secure keyguard lock the phone and the next run aborts.
- [ ] **Regenerate the Baseline Profile** — `./scripts/generate-baseline-profile.sh`, then validate on a **real device** (`StartupBenchmark.startupBaselineProfile` near `DEFAULT`, well under `None`). It's a frozen snapshot of the cold-start path (§ *Baseline Profile*); refresh it so accumulated startup changes are precompiled. **Append the three `StartupBenchmark` medians** to `macrobenchmark/RESULTS.md`.
- [ ] **Compare against the release Play ships today, in the same session** — if the newest `RESULTS.md` rows came from a different OS build (the *Device* column), they are a different bench: check the last shipped tag out in a sibling worktree and alternate release → control → release → control for both `run-tap-latency.sh` (invoked by absolute path from the release worktree) and `StartupBenchmark#startupBaselineProfile` (`adb uninstall` the `.debug` and `.macrobenchmark` packages before each run, or the older `versionCode` fails as a downgrade). Append **every** run, controls included. A speed claim in the store notes needs this same-session pair; across sessions, phone drift alone moved cold start ~110 ms on 2026-11-22.
- [ ] **Run the tap-to-sound latency gate** — `./scripts/run-tap-latency.sh` on a **real device** (§ *Performance → What it measures*). It refuses a device that cannot measure (locked, low battery, throttling, wrong locale) instead of failing 4 min into the build, and prints the row to paste. Median must stay **≤ 100 ms** (ADR 0022). Comparing against an earlier row only means something if that row came from the same OS build — otherwise re-measure the baseline ref first. **Append this run's row** to `macrobenchmark/RESULTS.md` (there is no automatic threshold).
- [ ] **Finalize `CHANGELOG.md`** — stamp `## [unreleased]` as `## [vYYYY.MM.N] - YYYY-MM-DD`, the cut month + the month's next counter (`.1` for the month's first release), keeping the Keep-a-Changelog publish-date suffix (§ CLAUDE.md *Changelog*). **The date is the day the release is actually published — the UTC date `gh release view <tag> --json publishedAt` reports — not the day you stamp it**; if the cut slips, re-stamp before tagging, or the header claims a date the release never had. Not a one-off: five of the six releases since `v2.0.0` drifted 1–3 days this way, and near midnight the local date differs from UTC, which is why the command above is the tiebreaker. The tag must match the open milestone — if it was carried over from an earlier no-release month, rename it first to the cut month plus the month's next counter (§ *Creating the GitHub release*, step 6).
- [ ] **Bump `versionCode` + `versionName`** in `app/build.gradle` — `versionCode` +1; `versionName` to the CalVer `YYYY.MM.N` cut month + monthly counter, the same string as the tag / CHANGELOG header without the `v` (§ *Versioning*).
- [ ] **Release lint gate** — `./gradlew app:lintVitalRelease` green.
- [ ] **Build the AAB** — `./gradlew app:bundle`.
- [ ] **Write the store change notes** — `store-listing/{en-US,es-AR}/changelog-<versionCode>.txt`; the GitHub release notes are sourced from the en-US file (§ *Creating the GitHub release*).
- [ ] **Manual analytics smoke** — verify events in DebugView before merging (§ *Analytics events*); aggregated Reports lag 24–48 h.

### Creating the GitHub release

After the checklist above is green and the version bump is merged to `develop`:

1. **Build the release bundle** — `./gradlew app:bundleRelease` (or `app:bundle`). The Crashlytics Gradle plugin auto-wires `uploadCrashlyticsMappingFileRelease` into this task (verify: `./gradlew :app:bundleRelease --dry-run | grep Crashlytics`), so with the **real** `google-services.json` active it uploads the R8 mapping to Firebase as part of the build — no separate command. **Do NOT pass `-x uploadCrashlyticsMappingFileRelease`** when cutting a real release: that flag is **CI-only** (CI builds against the scrubbed dummy config, where the upload 400s). Passing it — or building without the real `google-services.json` — is the most likely cause of past releases shipping obfuscated: `injectCrashlyticsMappingFileIdRelease` still embeds the `r8-map-id` into the app, but the matching `mapping.txt` never lands in Firebase, so Crashlytics/MCP can't de-obfuscate (§ *BigQuery export* → *Stack frames come R8-obfuscated*).
2. **Create the release + tag from `develop`**, notes from the store change file, attaching **only** the R8 mapping as the single asset:

   ```bash
   gh release create vYYYY.MM.N --target develop --title "vYYYY.MM.N - <short description>" \
     --notes-file store-listing/en-US/changelog-<versionCode>.txt \
     app/build/outputs/mapping/release/mapping.txt
   ```

   `<versionCode>` is the value in `app/build.gradle`. The `<short description>` in the title is a warm one-line hook in the What's New voice, derived from the release's hero (§ *Versioning*; § *Copy guide → Store "What's New" voice*) — the tag (first arg) stays bare `vYYYY.MM.N`. Add a footer line linking to the full `CHANGELOG.md` on `develop` if the notes file omits it.
3. **Attach nothing else.** The mapping is a backup for offline `retrace`; **never** attach the keystore, `secure.properties`, the real `google-services.json`, or the `.aab` (the `.aab` carries no mapping anyway).
4. **Verify the asset landed** — `gh release view vYYYY.MM.N --json assets -q '.assets[].name'` must list `mapping.txt`. Print an explicit line for the maintainer to confirm, e.g. `✅ mapping.txt attached to vYYYY.MM.N` (or ⚠️ + re-run `gh release upload vYYYY.MM.N app/build/outputs/mapping/release/mapping.txt` if missing).
5. **Verify Firebase actually got the mapping** — the build log must show `uploadCrashlyticsMappingFileRelease` *ran* (not skipped). Within minutes, a fresh crash on this version should de-obfuscate in the Console / via the Firebase MCP (real frames, **not** `r8-map-id-…`). This step exists because past releases shipped **without** the mapping (§ *BigQuery export* → *Stack frames come R8-obfuscated*) — so Crashlytics couldn't deobfuscate them either.
6. **Roll the milestone — create, sweep, close, in that order** ([ADR 0029](docs/adr/0029-one-open-milestone-invariant.md)); exactly one milestone is open at every instant, and every PR takes that one (CLAUDE.md § *Labels and milestone*). Commands in § *Labels & milestone examples → Milestone operations*.

   1. **Create** `vYYYY.MM.<N+1>` — the cut month, counter +1 (cutting `v2026.09.1` creates `v2026.09.2`). **Before** closing, so no instant passes with nothing open to assign.
   2. **Sweep** every still-open PR off the closing milestone onto the new one — a PR in flight at the cut did **not** ship in this release, and GitHub's only signal is a closed milestone with `open_issues > 0`, which nobody watches.
   3. **Close** the release's milestone, now empty of open PRs.

   Deferring the create until the next PR opens is what files a post-cut PR under the release that already shipped — until the new milestone exists there is nothing correct to assign. If the month then ends with no second release, rename the open milestone to the next month (`v2026.09.2` → `v2026.10.1`, § *Versioning*) — the rename absorbs the counter guess.

Why archive the mapping: even when Firebase holds it for Console/MCP de-obfuscation, a GitHub-release copy keyed to the tag is a durable offline `retrace` backup independent of Firebase retention — and the safety net for exactly the case above, where the Firebase upload didn't happen.

### Publishing to Play

Upload the signed `.aab` **once**, then promote that same bundle track by track — never rebuild or re-upload it between tracks, so what reaches production is byte-for-byte what testers ran:

1. **Closed testing** — upload `app/build/outputs/bundle/release/app-release.aab` and paste the en-US / es-AR notes from `store-listing/{en-US,es-AR}/changelog-<versionCode>.txt`. Install it from Play on a real device and smoke the basics (open, play a Bomp, unlock the Vault): this is the first run of the exact bundle Play signs and serves.
2. **Open testing** — promote the closed-testing release (Play Console → the release → *Promote release*), same notes.
3. **Production, staged** — promote again with a partial rollout (e.g. 20%) and watch Crashlytics for this `versionName` for a couple of days before raising it to 100%. A regression at this point is a halted rollout, not a rebuild: fixes ship as the next `versionCode`.

## Bundled audio files 🔊

The following directory must be populated manually after cloning — it is not version-controlled:

```
model/src/debug/res/raw/
```

Place the bundled `.mp3` and `.ogg` files there. Without them the debug build still compiles and runs, but the **Explore** tab will be empty. Release builds are unaffected.

## Store listing 📄

Everything that goes into the Google Play Store listing — copy, brand mark, feature graphic, icon, screenshots — lives under [`store-listing/`](/store-listing), organized by locale. The directory layout and the upload checklist are in [`store-listing/README.md`](/store-listing/README.md).

### How the assets are generated

The icon and feature graphic are rendered from **SVG masters** committed in the repo, not authored in a raster editor. This makes them reproducible: same command, same output. The `*.png` files under `store-listing/<locale>/images/` are derived artifacts — regenerate from source rather than editing pixels.

Pick a tool depending on what you're doing:

| Tool | Fidelity | Effort | When to use |
|---|---|---|---|
| **`rsvg-convert`** (librsvg) | High for shapes; text falls back to system sans if the declared font is missing | `brew install librsvg` (~10 MB, no GUI) | **Default**. Reproducible CLI, great for scripts and CI. |
| **Inkscape** | Maximum (kerning, complex text, filters) | `brew install --cask inkscape` (~250 MB, GUI + CLI) | Only when you need to tweak typography by hand before export. |
| **`qlmanage`** | Acceptable for simple shapes; text often breaks | Already installed on macOS | Last resort if you can't install anything else. Avoid for typography-heavy assets. |

### Before you export: install the brand fonts

The feature graphic SVG declares `Inter, Roboto, system-ui, sans-serif`. If **Inter** isn't installed system-wide, the renderer falls back to the next match — usually Helvetica/SF Pro on macOS — and the output drifts from what you see in the browser preview.

Inter is committed as a single zip at [`store-listing/brand/fonts/Inter.zip`](/store-listing/brand/fonts/Inter.zip) (SIL Open Font License 1.1; `OFL.txt` is inside the archive). We keep it zipped so the directory stays clean — we never read the TTFs from there at runtime, only install them once. On macOS:

```bash
unzip -j -o store-listing/brand/fonts/Inter.zip "*.ttf" -d ~/Library/Fonts/
```

`-j` (junk paths) flattens the nested `static/` subdirectory; `-o` overwrites silently. This installs all 56 TTFs (54 static + 2 variable) directly into your user font directory.

If you add a new font dependency for any future asset, drop its zipped distribution at `store-listing/brand/fonts/<Family>.zip` (license file inside) and update this section.

### Exporting the icon (512×512)

The canonical wrapper SVG is `store-listing/<locale>/briefs/icon-512.svg` — full-bleed Ink1000 background with the brand mark centered at ~80%, ~10% margin so Play's rounded mask doesn't bite.

```bash
rsvg-convert -w 512 -h 512 \
  store-listing/es-AR/briefs/icon-512.svg \
  -o store-listing/es-AR/images/icon-512-es-AR.png

open store-listing/es-AR/images/icon-512-es-AR.png
```

If you want to reevaluate the composition (e.g. a Paper-background variant), create a sibling wrapper (`icon-512-paper.svg`), generate both PNGs, compare in Preview, and collapse back to a single canonical wrapper after the decision.

### Exporting the feature graphic (1024×500)

```bash
rsvg-convert -w 1024 -h 500 \
  store-listing/es-AR/briefs/feature-graphic.svg \
  -o store-listing/es-AR/images/feature-graphic-1024x500-es-AR.png

open store-listing/es-AR/images/feature-graphic-1024x500-es-AR.png
```

Verify visually — fonts, alignment, safe zone (~15% margin).

### Screenshots — captured, not exported from SVG

The 4 phone + 2 tablet screenshots come from the running app, not from SVG. Workflow:

```bash
./gradlew app:installDebug
adb shell am start -n com.github.barriosnahuel.vossosunboton/.LandingActivity
# Navigate to the screen described in the screenshots brief, then:
adb exec-out screencap -p > shot.png
```

Then compose the header strip (Ink1000 background + headline in Paper) on top in Inkscape or GIMP per the layout in `store-listing/<locale>/briefs/screenshots.md`. Store the final PNGs in `store-listing/<locale>/images/{phone,tablet-7,tablet-10}/`.

### Verifying every export

```bash
file store-listing/<locale>/images/*.png   # confirms dimensions and color depth
ls -lh store-listing/<locale>/images/*.png # confirms weight (Play caps icon at 1024 KB)
```

## Copy guide ✍️

Hard rules and brand-DNA invariants for user-facing copy live in `CLAUDE.md` § *Copy & localization*. This section collects the **pedagogical examples** — concrete calques we hit (and fixed) during real listings — so contributors writing or reviewing copy can recognise the failure modes without re-deriving them.

### Store "What's New" voice

The store *What's New* (`store-listing/{en-US,es-AR}/changelog-<versionCode>.txt`) is **marketing copy, not a `CHANGELOG.md` mirror**. `CHANGELOG.md` is a factual ledger (Keep a Changelog, one flat sentence per entry); the store note is the pitch the Bomper reads *before* updating. Don't paste the CHANGELOG bullets in — rewrite them:

- **Lead with the benefit / what it unlocks, not the mechanism.** The reader cares what they can now *do*, not how it's wired. A media-notification feature isn't "a notification appears for immersive playback" (the plumbing) — it's "your treasured Vault audios come with you: background playback, screen off, on the go" (the payoff). Name the trigger only as much as the benefit needs. This is the exact miss that shipped once as a duration framing ("Long listens…") when the real hook was portability of the audios you treasure.
- **Fixes can be a playful before/after.** For corrections, an exaggerated "before X — who wants that? — now Y" reads warmer and more human than a flat "Fixed Z". Use it where it fits; keep each to a line so the note stays scannable.
- **Native voice per locale** (§ above): en-US → contractions, concrete nouns; es-AR → voseo + warmth. es-AR is *not* a translation of en-US — write it native.
- **500-character hard cap per locale, counted *with* the trailing newline** (Play truncates over it). es-AR runs longer than en-US, so it's the binding constraint — count it (`python3 -c "print(len(open('path').read()))"`), don't eyeball. If four benefit-led + before/after bullets don't fit, compress the before/after to one-liners or drop the lowest-value bullet — never ship a truncated note.
- All brand-DNA invariants, reserved-term and policy-contradiction checks in `CLAUDE.md` § *Copy & localization* still apply.

**The voice — a note from Nahu (first person, signed).** This is the canonical What's New identity; keep it consistent release to release. Every note reads as if Nahu, the person who makes Bomp, is talking to the reader directly.

- **Open with a warm hook, never a label.** The first line is the one everyone reads — spend it on what this release is about, in Nahu's voice (e.g. `I'd been waiting for this one more than anyone:`). Never open with `What's new in this version.` / `Novedades de esta versión.`: the store already titles the section "What's new", so the label is redundant and burns that line.
- **Tell the bullets from the maker's side.** Still benefit-led (rule above), but voiced as what bugged him or what he wanted you to have; the playful before/after for fixes still applies.
- **Sign it.** Close with the canonical signature — `Hugs, Nahu` (en-US) / `Un abrazo, Nahu` (es-AR). It echoes the manifesto ("a hug you can hear" / "un abrazo que se escucha") and puts a person behind the note. This replaces the old `Thanks for bomping.` / `Gracias por bompear.` close. Native per locale, never a calque (`A hug, Nahu` would be one).
- **No emojis** — the warmth comes from the words.
- Applies from the next cut onward — the already-shipped `changelog-6…9` predate this voice and stay as they shipped. The same voice is the GitHub release body (sourced from the en-US file) and feeds the release-title short description (§ *Versioning*).

### Calque examples (en-US listing post-mortem)

Phrases that read natural in the source but are wrong in the target:

- **"save a day"** — calque of *salvar un día*. Correct English idiom: `save the day`. Caught during the en-US listing review.
- **"on the other side"** — calque of *del otro lado*. In English this means *the afterlife*; the phone-call idiom is `on the other end`.
- **"your audios"** — calque of *tus audios*. `audio` is a mass noun in English; the natural plural for voice messages is `voice notes` / `voice clips` / `voice memos`. The category descriptor is fine for ASO; the literal plural is not.

The general failure mode: phrases natural in source can be wrong in target. Match the register the locale expects — US English marketing → contractions, short sentences, imperatives, concrete nouns; Spanish-AR → voseo and warmth. Verify with a native speaker or a current idiom reference, not Google Translate.

### Reserved-term reminders

Before using any term from `../push-me-backlog/docs/brand-dna.md` or the Product Language glossary, verify it isn't reserved for a non-shipped feature:

- `Inmortal` / `immortal` — state descriptor for a Bompión synced via Saved Games SDK (Pro, **not shipped yet**). ❌ "Tus Bomps son inmortales" overstates Auto Backup. ✓ "Tus Bomps quedan respaldados en tu Google Drive".
- `Bompardo`, `Bompión` — Escala Richter levels 4 and 5, gated by share milestones. Don't apply to a generic Bomp.
- `Bomptástico` — internal telemetry only, never in UI.

### Read-aloud check

Before shipping any locale, read every paragraph aloud as a native speaker. Stumbles, false friends, weird tense, "wait, what?" reactions are blockers — fix before submitting.

## Error tracking 📡

Non-fatal exceptions go to Crashlytics via the `Tracker` wrapper at
`commons_android/.../error/Trackable.kt`. The canonical rules and rationale
live in [`CLAUDE.md` § Error tracking (non-fatals)](CLAUDE.md#error-tracking-non-fatals);
TL;DR for human contributors:

- Wrap the cause: `Tracker.track(RuntimeException("Static description of the failure", e))`. Keep the message stable — it becomes the Crashlytics issue title.
- Attach dynamic per-event context as a breadcrumb on the line right above `Tracker.track(...)`:
  `Tracker.log("module.field=value")`. Module is the feature directory (`share`, `addbutton`, `playback`, `about`, …). Use as many breadcrumbs as needed — one per key.
- Don't say "button" in messages or comments. These are "audio" internally, "Bomp" in user-facing copy.
- Verify locally with `adb logcat | grep -E "Tracker|FirebaseCrashlytics"` — the `log(...)` call should appear immediately before the `recordException(...)` line. Crashlytics DebugView surfaces the breadcrumb under the event detail panel.
- In unit tests that exercise a site that emits a breadcrumb, mock both methods (`every { Tracker.log(any()) } answers { nothing }`) and assert the contract with `verify(atLeast = 1) { Tracker.log(any()) }` alongside the existing track assertion. Don't assert exact breadcrumb text (overspecification). To capture the throwable for inspection, override the global stub: `every { Tracker.track(capture(slot)) } answers { nothing }`.

## Analytics events 📊

The app emits Firebase Analytics through the `AnalyticsTracker` wrapper at
`commons_android/.../analytics/`. Three sibling files form the catalogue:
`AnalyticsEvent` (sealed class, one subclass per custom event),
`CanonicalScreenName` (every `screen_view` literal), and
`AnalyticsUserProperty` (user property names + lifetime counter keys). The
full contract with rationale per event lives at
[`plans/04-firebase-analytics-core-funnel.md`](https://github.com/barriosnahuel/bomp-backlog/blob/main/plans/04-firebase-analytics-core-funnel.md)
in the sibling backlog repo.

Firebase auto-tracking of `screen_view` is **disabled** in
`AndroidManifest.xml` so reports never get coupled to class names that break
on refactor — every screen calls `tracker.logScreen(CanonicalScreenName.X)`
manually.

**Co-evolution with the weekly report.** Adding, renaming, or removing an
analytics event/param/track → update `.claude/skills/exec-report/SKILL.md` in
the **same PR** (kin to the [Third-party notices](#third-party-notices-) rule).
That skill is the versioned source of truth for the weekly executive report
(§ [BigQuery export](#bigquery-export-)); if the instrumentation moves and the
skill doesn't, the report silently goes blind to the new event.

### Naming rules

- `snake_case` lowercase. Reserved Firebase event names are forbidden — check
  <https://firebase.google.com/docs/analytics/events> before naming.
- **Length limits.** User property names ≤ **24** chars; event and param names
  ≤ 40. Firebase drops an over-length name silently (`E/FA Name is too long…`)
  so it never reaches BigQuery — invisible until someone reads logcat.
  `AnalyticsUserPropertyNameTest` enforces the user-property bound at build time.
- Describe the **product fact**, not the **UI mechanic**: `about_credits_open`,
  not `about_credits_expand`.
- `screen_view` for full destinations; custom events for discrete actions.
  Never create a custom event for "user opened screen X" when a `screen_view`
  covers it.
- No `_intent` / `_done` suffixes — `screen_view` IS the intent signal, the
  custom event firing IS the done signal.
- `_open` only for in-screen reveals without a dedicated destination
  (`about_credits_open`, `about_license_open`).
- `first_*` is emitted by the wrapper when the event declares
  `hasFirstVariant = true` — never reference it from a call-site.
- `milestone_*` for one-shot numeric thresholds (the call-site gates emission
  via `tracker.markFiredOnce(...)`).
- `surface` param on actions that fire from multiple UI entry points
  (`sound_play`, `share`). Values MUST match `CanonicalScreenName` — when a
  new surface ships, add it to both lists in lockstep.
- No PII in params. Lengths, counts, booleans derived from input are fine
  (`name_length`, `query_length`); the literal text is not.
- Prefer Firebase recommended events (`share`, `select_content`, …) over
  custom when the semantics match — gives access to pre-built reports and
  BigQuery schema compatibility.

### When adding a new tracked action

1. Decide: full screen → `tracker.logScreen(CanonicalScreenName.X)` and add
   the constant. Discrete action → add an `AnalyticsEvent` subclass; decide
   `hasFirstVariant`.
2. Update the event table in plan 04 §4.2 (sibling backlog repo).
3. Add a wrapper-level test in `commons_android/src/test/.../analytics/`.
4. Add the simple class name (or screen name) to
   `EVENTS_WITH_REGRESSION_TEST` / `SCREEN_VIEWS_WITH_REGRESSION_TEST` /
   `USER_PROPERTIES_WITH_REGRESSION_TEST` in `AnalyticsCoverageMatrixTest`.
   The meta-test fails until you do — that is the regression net working.
5. Add at least one call-site test that triggers the action and asserts via
   `FakeAnalyticsTracker.assertEmitted(...)` / `.assertScreenView(...)`.
   Tests pull the fake via `testImplementation testFixtures(project(":commons_android"))`.
6. **Manual smoke before merging** — required, see below. The aggregated
   `Reports → Engagement / Events / Realtime` dashboards are NOT a substitute
   (24–48 h delay, never confirm a single new event).

### Manual verification

Two complementary paths. DebugView for params + user properties; logcat for
"did the SDK fire it at all?". Run BOTH the first time you add a track.

```bash
# Firebase DebugView (per device, runtime-only — phone reboot resets it)
adb shell setprop debug.firebase.analytics.app com.github.barriosnahuel.vossosunboton.debug
adb shell am force-stop com.github.barriosnahuel.vossosunboton.debug
# Then exercise the track and watch Firebase Console → DebugView (10–30 s).

# Local logcat (immediate)
adb shell setprop log.tag.FA VERBOSE
adb shell setprop log.tag.FA-SVC VERBOSE
adb logcat -s FA FA-SVC
```

## BigQuery export 🗄️

`bomp-prod` exports Crashlytics, Analytics, and Performance to BigQuery (`us` multi-region, daily, no streaming) so we can query accumulated history with SQL — useful for post-mortem on crashes that no longer fit the 90-day Crashlytics retention, or for pivot tables across events that GA4 Explorer makes painful.

**Scope: release only.** `bomp-debug` does not export. Debug builds intentionally crash on StrictMode violations (see `CLAUDE.md` § *StrictMode debug audit*); exporting that noise to BQ would pollute queries and waste daily-export quota.

### Tooling install (one-time, macOS)

```bash
brew install --cask google-cloud-sdk
```

Then authenticate. The login opens a browser — run it via the `!` prefix in Claude Code so the output lands in the conversation:

    > ! gcloud auth login
    > gcloud config set project bomp-prod
    > bq ls --project_id=bomp-prod

### Expected datasets

After enabling the BQ export, the first daily run lands ~24 h later. `bq ls --project_id=bomp-prod` should then list:

| Dataset | Tables |
|---|---|
| `firebase_crashlytics` | `com_github_barriosnahuel_vossosunboton_ANDROID` (one row per non-fatal/fatal; `event_timestamp`, `issue_id`, stack trace, sessions when enabled) |
| `analytics_<GA4_PROPERTY_ID>` | `events_YYYYMMDD` (one row per event, params nested) — property ID is numeric, distinct from project ID, visible only after the first dataset materializes. **`screen_view` gotcha:** the screen name is in `event_params` under key `firebase_screen` (class in `firebase_screen_class`), **not** `screen_name` — Firebase renames the reserved `SCREEN_NAME` param in the export, so querying `key='screen_name'` returns NULL for every row. |
| `firebase_performance` | `com_github_barriosnahuel_vossosunboton_ANDROID` — one row per perf event; `event_type` ∈ {`DURATION_TRACE` (incl. `_app_start`), `SCREEN_TRACE` (`_st_<Activity>`, carries `screen_info.slow_frame_ratio` / `frozen_frame_ratio`), `TRACE_METRIC`, `NETWORK_REQUEST`}; segment by `app_build_version` (versionCode) + `device_name`. No cold/warm/hot dimension. |

### Sanity-check query

```sql
SELECT COUNT(*) AS issue_count
FROM `bomp-prod.firebase_crashlytics.com_github_barriosnahuel_vossosunboton_ANDROID`
WHERE event_timestamp >= TIMESTAMP_SUB(CURRENT_TIMESTAMP(), INTERVAL 7 DAY)
```

Returns `0` early on if no crashes — that's a feature, not a bug.

### When to use BQ instead of the Console

- The Crashlytics dashboard caps per-issue stack traces at the most recent N occurrences. BQ retains all of them.
- Cross-cutting questions (e.g. "of users who hit `StrictModeViolation`, how many later opened the share flow?") need a SQL JOIN across the Crashlytics + Analytics datasets — only possible because both datasets live in the same `us` region (cross-region JOINs incur egress).
- Performance regressions across releases — easier to diff trace medians via `WITH` clauses than to flip between Console screens. Before treating a weekly-report perf alarm as a code bug, run the **`/perf-report-triage`** skill (`.claude/skills/perf-report-triage/`). Past investigations: `docs/perf-investigations/`.

The Console is still right for: real-time DebugView, alert configuration, single-issue triage. BQ is for *retrospectives* across N events / users / days.

### Weekly executive report (versioned source of truth)

The weekly Bomp executive report (business / product-funnel / quality / growth / performance, delivered in Spanish) is generated by the committed **`/exec-report`** skill (`.claude/skills/exec-report/`) — that file is the single source of truth for its queries, methodology, and output format. Edit the report by editing the skill (PR-reviewable), not by re-pasting a prompt.

It runs as a **Claude Code Desktop Scheduled Task** (Fridays 18:00 GMT-3). The skill is versioned, but **the task trigger that fires it is not** — it lives in the Claude app's own config, so on a clean machine ("setup de 0") it has to be rebuilt. The full from-scratch rebuild, no prior context assumed:

**Prerequisites**

- Claude Code (Desktop) installed and signed in.
- This repo cloned, with the working dir checked out to a branch that has `.claude/skills/exec-report/` (i.e. `develop` once this lands).
- The **"Google Cloud BigQuery" connector** (added from the Claude app's connector settings) authenticated with read access to `bomp-prod` — it provides the query tools + auth, so no `.mcp.json` or service-account is needed.

**Rebuild steps**

1. **Create the task.** New Claude Code Desktop **Scheduled Task** → schedule it **Fridays 18:00 GMT-3** → attach the "Google Cloud BigQuery" connector → grant it **project access** to this repo directory (so it can resolve the committed skill).
2. Set the task's Instructions to a one-liner — a *thin pointer* to the committed skill, not a re-pasted prompt. Paste exactly this into the Instructions field:

   ```
   Run the /exec-report skill and deliver its result in this conversation.
   ```
3. Validate with **Run now**. The skill must be on the branch the repo dir is checked out to (it lives on `develop` once merged) — don't repoint the live task before the skill is on that branch, or the run can't resolve it.

**Durability:** the task trigger can't be versioned in this (public) repo. Keep a copy of the task's exported JSON in the private `../push-me-backlog/` so a clean-machine rebuild is copy-paste rather than from-memory.

The report's Performance/Quality axes apply the same anti-false-alarm methodology as `/perf-report-triage` (median + per-device + min-N guard) so a single bad device can't manufacture a release regression — when the report flags a perf regression, run `/perf-report-triage` to confirm it's same-device before treating it as a code bug.

### Stack frames come R8-obfuscated — read the trace in Crashlytics, not BQ

Frames carry `blame_frame.file` = `r8-map-id-…` (a mapping UUID, not a source path) and R8-renamed symbols (`ki2.q`, `et2.n`). Crashlytics — Console **and** the Firebase MCP (§ *Local setup*) — de-obfuscate server-side, **but only if the R8 mapping for that build was uploaded to Firebase.**

**Today it usually isn't.** CI excludes the mapping upload (§ *Release builds*) and release builds haven't been reliably uploading it, so shipped crashes read `r8-map-id-…` frames **even in Crashlytics / the MCP** — verified live on the 2.1.0 `sounds_json` issue: `at x83.a(r8-map-id-…:42)`. Only the exception **message** is human-readable (a static `Tracker.track` wrapper message — which is the *only* reason that crash was diagnosable). So the fix is **not** "use the MCP instead of BQ" — it's making every release **upload + verify** its mapping (§ *Release builds* → *Creating the GitHub release*). Once the mapping is in Firebase, the Console/MCP show real frames; the BQ export never deobfuscates regardless.

Tooling division (once mappings are present): **reading a single crash's stack** → Console or Firebase MCP (the agent-accessible path); **aggregation / trends / JOINs** → BQ.

**Wiring the Firebase MCP (one-time, per-user — not committed):**

```bash
npm install -g firebase-tools
claude mcp add -s local firebase -- firebase experimental:mcp --dir .
firebase login          # interactive (browser) — run via the ! prefix in Claude Code
```

Restart Claude Code so it loads the server's tools. The MCP auto-detects the Android Crashlytics SDK and exposes read tools (`crashlytics_get_report`, `crashlytics_batch_get_events`, `crashlytics_get_issue`, `crashlytics_list_events`, …) that return frames **deobfuscated when the mapping is present** (else still `r8-map-id-…`). `firebase login` is per-user auth, like the CircleCI token (§ *Continuous Integration*).

Those tools need the **Firebase App Id** (not a secret — it ships inside the APK; the secret is the API key in `google-services.json`):

| Project | App Id | Package |
|---|---|---|
| `bomp-prod` (release) | `1:383291838647:android:8f96908ee8b49821da3d32` | `com.github.barriosnahuel.vossosunboton` |
| `bomp-debug` (debug) | `1:947596384148:android:1ecfa2fa66603e42e52181` | `com.github.barriosnahuel.vossosunboton.debug` |

`bomp-debug` does not export to BQ and rarely has real crashes; for crash triage use the `bomp-prod` App Id.

## Labels & milestone examples 🏷️

The *rule* (one type label + optional concern labels; the one **open** milestone assigned at PR creation) and the bare label names live in CLAUDE.md § *Labels and milestone*. Full "when to use" per label, then worked combinations:

### Milestone operations

**A PR never creates or derives a milestone** — it takes the one that is open ([ADR 0029](docs/adr/0029-one-open-milestone-invariant.md)). Creating is the cut's job (§ *Creating the GitHub release*, step 6), which names the new one `vYYYY.MM.<N+1>` from the cut month. **Deriving `N` from scratch** is only needed when nothing is open at all (project start, or a milestone closed out of band): take the next counter after the month's last cut — check existing `vYYYY.MM.*` tags and closed milestones — and `.1` only if the month has not cut anything yet. `gh` has no first-class milestone commands, so use the API:

```bash
gh api repos/{owner}/{repo}/milestones --jq '.[] | "\(.number) \(.title)"'   # the open one: what a PR takes
gh api repos/{owner}/{repo}/milestones -f title="v2026.09.2"                   # create (at cut, before closing)
gh pr list --search 'milestone:"v2026.09.1" is:open' --json number             # sweep: PRs in flight at the cut
gh api -X PATCH repos/{owner}/{repo}/milestones/<number> -f state=closed        # close (after the sweep)
gh api -X PATCH repos/{owner}/{repo}/milestones/<number> -f title="v2026.10.1" # rename on a no-release month
gh pr create --milestone "v2026.09.2" ...                                      # assign at PR creation
```

### Type — user-facing (appear under `### Added/Changed/Fixed/Removed` in CHANGELOG)

| Label | When to use |
|---|---|
| `a:feature` | Adds new user-facing functionality |
| `a:fix` | Corrects a user-visible bug |
| `an:enhancement` | Improves existing user-facing functionality (UX polish, copy, behavior) — strictly user-facing, not a catch-all |

### Type — internal (appear under `### For nerds 🤓` or omitted)

| Label | When to use |
|---|---|
| `a:refactor` | Restructures code without changing observable behavior |
| `a:test` | Test infrastructure, flaky-test fixes, new test suites or helpers |
| `a:build` | CI, Gradle, linters, repo tooling, dependency bumps |
| `a:docs` | Contributor-facing docs: CLAUDE.md, ADRs, README, CONTRIBUTING, `.github/` templates |

### Concern — cross-cutting (orthogonal, stackable, also apply to issues)

| Label | When to use |
|---|---|
| `c:accessibility` | WCAG: contrast, content descriptions, touch targets, screen reader |
| `c:performance` | User-perceivable performance (cold start, scroll, app size, frame budget) |
| `c:security` | Security boundaries: input validation, exported components, backup hygiene |
| `c:i18n` | Localization: translations, locale-aware copy, adding/maintaining a locale (a new locale's store listing is `c:i18n` + `c:aso`) |
| `c:aso` | App Store Optimization: store-listing copy, feature graphic, screenshots, keywords, custom listings — the store *presence* itself, in any locale |
| `c:observability` | Analytics instrumentation, Crashlytics, logging, BigQuery |
| `c:dependencies` | Library / plugin / Gradle-wrapper version bumps (auto-applied by Dependabot with `a:build`) |

### Issues and lifecycle

| Label | When to use |
|---|---|
| `a:bug` | Issue reporting something broken |
| `a:feature-request` | Issue requesting functionality not yet implemented |
| `stale` | No recent activity — candidate for closing |

### Worked combinations

- WCAG contrast fix: `a:fix` + `c:accessibility`
- New screen with localized copy: `a:feature` + `c:i18n`
- URI validation hardening: `a:fix` + `c:security`
- AAB size optimization: `an:enhancement` + `c:performance`
- Dependabot bump: `a:build` + `c:dependencies` (auto-applied)
- New Firebase Analytics event: `a:build` + `c:observability`
- Flaky test stabilization: `a:test`
- README rewrite: `a:docs`
- Seasonal custom store listing (existing locale): `a:docs` + `c:aso`
- New locale's full store listing: `a:docs` + `c:i18n` + `c:aso`

## Third-party notices 📜

`app/src/main/res/raw/app_third_party_notices.txt` lists all runtime dependencies with their license attribution. **Update it whenever you add or remove a runtime dependency** (`implementation`, not `testImplementation` or `debugImplementation`).

Each entry follows this format:

```
--------------------------------------------------------------------------------
Library Name
Copyright (C) Author
License Name
https://project-url
--------------------------------------------------------------------------------
```

## License 📄

This project is licensed under the **GNU Affero General Public License v3.0 (AGPLv3)**.
By submitting a pull request you agree that your contribution will be distributed under
the same AGPLv3 terms. See [LICENSE](LICENSE) for the full text.

All `.kt` source files must include the AGPLv3 copyright header. Run `./gradlew spotlessApply`
to apply it automatically to any new files you add — CI will reject files without it.

When adding a runtime dependency, also update `app/src/main/res/raw/app_third_party_notices.txt`
with the library name, copyright holder, license, and project URL.