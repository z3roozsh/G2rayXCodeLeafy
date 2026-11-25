# Hosting risk and VPN compatibility review

13 November 2026. Local baseline: 9edf4ec. All changes remain uncommitted and
local. No push, pull, Git fetch, deployment, Codespace connection, phone test or
Android build was performed in this review.

## Current Decision

The project remains a Codespaces-based VPN/proxy hobby project. The temporary
blanket Codespaces runtime block and mandatory development-purpose wake flag
were withdrawn at the owner's request. The original start, generation, recovery,
port-publication and configured-engine resume paths are available again.

This corrects an overly restrictive local implementation. It is not a claim
that GitHub approved the workload or that a suspended account can be used.

## Compatibility Preserved

- The original 17 critical Bash runtime function definitions match the local
  baseline after Bash's canonical declaration formatting. Their combined SHA-256
  is 56e02ea66359bff3058634337683a040f5990c52e82aaa168e633c0f5fb3ebcc.
- The post-start script is restored to the baseline: a started Codespace invokes
  --silent-start, resumes its existing configured tunnel, records completion or
  the actual error and preserves the failure exit code. A fresh workspace still
  needs initial config generation.
- The devcontainer retains its original forwardPorts 443/8443, public visibility
  for those two VPN entries, and panel-on-attach path. The existing runtime can
  reassert publication using authenticated GitHub calls. The temporary catch-all
  ignore-forwarding override was removed too, preserving custom-port behavior.
- Worker /wake and /api/wake accept the existing authenticated three-variable
  setup. No additional purpose binding or client change is required. An old
  CODESPACE_WAKE_PURPOSE value is harmless and no longer gates startup.
- Direct GitHub wake and Android profiles remain unchanged. Existing UUIDs,
  supported link formats, XHTTP/WebSocket settings, transport keepalive, native
  corrections and compiled-core inputs have not been replaced or retuned.
- In-session supervision, health checks and recovery remain available. No new
  artificial session deadline was added that would interrupt a video, upload
  or AI stream.
- The Windows reopen helper retains its original arguments. The separate
  Write-Error correction preserves its intended failure exit code instead of
  throwing before exit.

Synthetic anti-idle traffic and scheduled quota-revival Cron remain retired.
Those are not necessary to carry tunnel traffic or to wake on an authenticated
request. Codespaces can still stop under its own idle, quota, billing and
lifetime rules. No attempt is made to bypass those limits.

## What The Suspension Evidence Shows

The supplied screenshot says the account was suspended for a Terms of Service
violation and directs the owner to support. It gives no specific policy,
activity, date or technical reason; the email is unavailable. The exact cause
is unknown.

Before these local changes, the project combined public VPN ports, automatic
resume/recovery, an enabled synthetic anti-sleep loop and an optional scheduled
quota-revival feature. Those capabilities existed; whether the affected Worker
actually had Cron enabled is not known. The anti-sleep behavior also appears in
local historical 3c8107b, before the most recent native fixes. This review does
not attribute suspension to an Xray tuning change.

The intended use is now documented as a personal network hobby project, not a
full-time or commercial VPN service. That statement describes intent; it is not
a provider-approved exemption. GitHub's [Codespaces terms](https://docs.github.com/en/site-policy/github-terms/github-terms-for-additional-products-and-features#codespaces)
restrict production-facing workloads and activity unrelated to project
development/testing. Ordinary occasional browsing is not automatically a test.

Previous requests describe creating additional accounts when allowances ran
out. If these are multiple free personal accounts belonging to one person,
GitHub's [account requirements](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service#3-account-requirements)
are another concern. There is a limited separate machine-account allowance, not
a general entitlement to rotate personal VPN hosts. Plan/billing status was not
independently checked here. The [Acceptable Use Policy](https://docs.github.com/en/site-policy/acceptable-use-policies/github-acceptable-use-policies)
also addresses excessive resource use; no affected-account traffic records were
available to establish that this caused the action.

The tracked-file scan found no current tracked generated connection exports,
runtime logs or snapshot archives, and no obvious real GitHub PAT outside
fixtures. That is not a full history, credential-compromise or account audit.
No credentials were revoked and no history was rewritten.

## Local Verification

This section records the earlier compatibility pass. The subsequent deadline
investigation below resolves its incomplete full-suite result; unchanged
baseline code was not, by itself, proof that the deadline helper was correct.

- Eight hobby compatibility groups pass with explicit Codespaces environment
  markers, isolated data and mocked external dependencies. They cover original
  CLI validation, runtime dispatch/error preservation, the two VPN publication
  requests, custom-port publication, post-start success/failure, absent synthetic anti-idle, offline
  benchmarks and unchanged port/resume/attach wiring.
- Worker: all 69 behavior checks pass without adding the new purpose variable
  to their normal environment. The focused compatibility regression failed
  before removal of the gate (403 instead of accepted 202); it now verifies both
  wake endpoints and rejects wrong keys without making GitHub calls.
- Scheduled-event tests verify no fetch, KV access or queued work even with
  legacy enabled Cron settings before, near and after a quota reset.
- 85 focused behavior checks pass, including transactional generation/rollback,
  profile/export consistency, watchdog ownership, resume, port visibility and
  quiet-established-connection preservation.
- 67 static checks, 44 server/diagnostic Python fixture checks, syntax/critical lint and packaging
  are separately recorded in ignored local verification logs. Test totals are
  not evidence of live carrier or provider acceptance.
- The 153 protected-file snapshots cover Android source/native build inputs,
  local config/UUID/waker/export files when present and the unrelated diagnostic
  note. Final comparison verifies that these were not changed.
- Before the deadline follow-up, the full Git Bash behavior run was not green. The candidate encountered a
  deadline status-write assertion; a fresh, unmodified 9edf4ec baseline also
  fails the stopped-parent deadline fixture after ten passes. The source of
  those deadline functions is unchanged, and all assertions remain intact.
  Focused tests do not replace a complete passing Linux run. No remote CI or
  device acceptance is claimed for this revision.

## Additional Local Double-Check

The compatibility correction contained one verified startup regression: its
optional retired-anti-sleep cleanup could return a filesystem error into an
unguarded strict-shell startup call and prevent the engine from starting. A new
child-shell regression failed before the fix. Marker persistence and stopping
the exact legacy Tmux session are now independently attempted, failures are
logged, and startup continues. The menu also reports incomplete cleanup without
exiting or claiming success. This does not restore synthetic anti-idle traffic.

The newly added filtered-test runner originally reused fixture mocks between
alphabetically selected cases. Each filtered case now has its own subshell;
the normal full-suite order and assertions are untouched.

The earlier comparison against local HEAD found 360 Bash functions on each side:
352 are canonically identical. The only eight changed functions are the five
anti-sleep functions, the offline mock-benchmark identity shortcut, and two
waker setup/help functions. In particular, config generation, export formats,
runtime transactions, port publication, supervision and repair are unchanged.
All 153 protected files matched their before-review SHA-256 values. Android
source, its direct-GitHub wake path, native inputs, local configs/UUIDs/wake
metadata and the unrelated diagnostic note were not edited.

Six mocked Windows reopen scenarios passed: cold start, already-running 409,
quota/billing 402, unauthenticated CLI, missing scope and timeout. The 402 path
retains exit code 2, other failures remain failures, and NoOpen is respected.
No real GitHub command was called by those fixtures.

Real configuration checks used the already cached Windows Xray 26.7.28 binary:
six profiles with WS enabled/disabled passed generation and migration, and the
option matrix passed 36 server combinations, 342 link combinations and both
performance-toggle orders without replacing UUIDs. This is supplemental
compatibility evidence, not execution of the current Linux server core.

The initial cached 26.10.21 archive cross-compiled, but the later compiler
follow-up invalidated its claimed patch verification: Git had skipped the
patches from the parent repository, and the archive used CRLF. That initial
binary was never installed or executed. The corrected, isolated LF checkout
and its verified maintained build are recorded below. A full Windows build was
separately blocked by a missing cached wireguard/windows module; nothing was
downloaded to hide that limitation.

Worker packaging passed with the example configuration and deploy --dry-run,
with metrics disabled. No Worker was uploaded or deployed. Native-checkout and
Android-specific test suites were not run in this double-check.

Ignored evidence is under data/local-doublecheck-*.log and
data/verification/local-doublecheck-2026-11-13/. Local mock, compile and
configuration results do not establish live wake, provider approval, current
ISP latency or phone acceptance. No push, pull, fetch or remote connection was
performed.

The initial conservative candidate's nine refusal-based contract groups were
replaced deliberately: the new required contract is functional compatibility,
not provider-wide refusal. The initial mandatory-purpose guard tests were
likewise replaced with a positive backward-compatibility regression, not an
authentication bypass.

## Deadline Follow-Up: Verified Causes And Fixes

The previous Windows-only explanation was too broad. Investigation reproduced
five actual failure paths in run_with_deadline, independently of the separate
Windows fixture problem:

| Verified scenario | Before the fix | Correction |
| --- | --- | --- |
| Result writing fails as the child exits between parent checks | Successful work can return 125 | Poll child lifetime independently of the result file, obtain actual status from wait, and use observation time as a conservative bound if the result is incomplete |
| Parent resumes after its budget, but the child completed on time | Successful work can return 124 | Recheck whether the child finished before treating the parent's delay as a timeout; validate the recorded completion time |
| Child finishes after the deadline between clock and liveness checks | Late work can return success | Remove the shortcut that returned without validating completion time |
| Startup readiness write is partial | Unverified work can start | Require a complete ready line, not merely a nonempty file |
| Readiness publication fails after a descendant starts | Killing only the wrapper leaves the descendant running | Stop the already-verified isolated process group; retain the owned-wrapper fallback |

Each of those five cases has a deterministic regression that failed before its
production fix. Two additional negative tests ensure that missing evidence
cannot permit a late success and that an explicit child-clock failure remains
an error. Existing initialization, real command failure, failed EXIT cleanup,
TERM-resistant descendants, missing clock/storage and unverified-group checks
remain enabled. No existing deadline budgets were lengthened.

The stopped-parent failure was a test-portability issue, not evidence of work
continuing after its deadline. On the installed Git Bash 5.3.15 / MSYS 3.6.9,
the child had already exited and /proc/PID/stat reported Z (defunct), while
kill -0 still succeeded until its stopped parent resumed and reaped it. This
ps does not support the fixture's Linux ps -o stat= query. The test-only
liveness helper now recognizes procfs zombie/dead state and retains the Linux
ps fallback when needed. It still treats live and stopped processes as alive;
the original time limit and no-late-work assertions remain intact.

Fresh local verification after the fixes:

- Full, unfiltered server behavior suite: 221 passing checks, exit 0.
- All 17 focused deadline cases pass. The seven new cases also pass five
  repetitions, 35 selected case runs in total.
- Static suite: 67 checks; Worker suite: 69 checks; Codespaces compatibility
  smoke suite: eight groups. All pass.
- Server/diagnostic Python fixtures: 44 checks pass. Bash syntax and critical
  ShellCheck pass.
- All production source outside run_with_deadline is identical, after line
  ending normalization, to the pre-investigation local snapshot. No transport
  setting, config format, UUID policy, port behavior, supervisor caller or wake
  API was retuned. The Worker implementation was not edited in this follow-up.
- All 211 protected paths retained their initial hashes or missing state,
  including Android source/native inputs, local configs/UUID/wake metadata and
  the unrelated diagnostic note.

The helper is used by server health, statistics, route refresh and export
maintenance. These fixes prevent false control-plane results and orphaned
maintenance work; they are not evidence that this helper caused earlier video,
browsing or upload problems. Cloudflare Worker timeouts are a separate JavaScript
implementation, covered by its unchanged passing behavior suite.

Evidence is local and ignored: data/deadline-investigation-*.log and
data/verification/deadline-2026-11-13/. The latter contains the pre-fix local
runtime snapshot and the stopped-parent state trace. The production change is
limited to g2ray.sh; tests/g2ray_behavior_tests.sh supplies the regressions and
portable fixture observation. This review document records the results.

No push, pull, fetch, Codespace/Worker deployment, live tunnel verification,
Android build or Android test was performed. A native Linux execution and
future deployment/device acceptance remain distinct from this passing local
Git Bash run. No claim is made of universal VPN stability or provider approval.

## Readiness Checkpoint

The identified local startup/deadline defects are fixed, and the full server
behavior suite passes. This is a candidate for controlled live validation,
not proof of a flawless or universally fastest VPN. No further production
change was justified by the additional checks in this pass.

Additional offline checks passed: nine exit-country diagnostic groups and
12 top-level standalone HTTP/2 diagnostic tests. The latter verify separate
TTFB/body timing, complete responses, response validation, connection/proxy
semantics and owned loopback cleanup; they do not measure the live VPN.

Race-enabled Go diagnostic builds did not reach the project tests: compilation
of runtime/cgo failed through the installed GCC 16.1.0 with both cached Go
1.26.3 and 1.27.3. The independent standard-library-only probe
`go test -race -run '^$' runtime/cgo` failed identically. This establishes a
local compiler/toolchain verification gap at that checkpoint, not a reproduced
VPN failure. The compiler repair below subsequently resolved it. No system
packages or project pins were changed to hide the failure. Non-race diagnostic
execution passed.

Known remaining acceptance gates are:

1. Execute the candidate on native Linux and verify the maintained core/image
   and startup/recovery on an available, authorized Codespace.
2. Verify on the actual phone: retained connections after idle, screen-off,
   outage/recovery, real handoff when another network is available, and long
   sessions without unnecessary restarts.
3. Measure browsing and feed refresh, sustained YouTube/Instagram playback,
   complete AI streams and real uploads. The previously reported Windows
   ChatGPT upload problem is not resolved merely by local test passes.
4. Compare routes/settings on the same network using repeated TTFB and latency
   tails during competing transfers, not just one ping or peak speed. Keep
   existing approved configs until a replacement wins repeatably.
5. Complete the release/capture/upgrade gates already recorded in
   g2ray_app/PRODUCTION_TEST_MATRIX.md when that scope is authorized.

No production source, transport defaults, profiles, UUIDs, wake bindings or
Android code were edited in this checkpoint. No push, pull, fetch, deployment,
Android build or Android test was performed. Additional evidence is under
data/readiness-2026-11-13-*.log.

## Compiler Repair Complete

The compiler executables were not corrupt. GCC's internal triplet-path
assembler failed with Windows STATUS_ENTRYPOINT_NOT_FOUND (0xC0000139).
Its PE imports require uncompress2 from zlib1.dll. The older Intel Wi-Fi
zlib1.dll earlier in PATH does not export that function; the toolchain's own
DLL does. Running the same assembler from bin succeeds because the adjacent
correct DLL is found first. Controlled tests with Intel-first versus
toolchain-first PATH reproduced failure versus success. The Poppler-first
comparison did not reproduce the failure.

Prepending only the selected compiler's bin directory for the test invocation
resolved C compilation/execution, the independent standard-library cgo probe,
and the actual retained-HTTP diagnostic race tests. The 12 top-level project
tests passed with both existing Go 1.26.3 and Go 1.27.3 toolchains. The
standard-library probe ran no tests and is not counted as project coverage.

The durable, project-local entry point is:

```powershell
pwsh -NoProfile -File ./scripts/test-go-diagnostics.ps1
pwsh -NoProfile -File ./tests/go_diagnostics_runner_tests.ps1
```

It selects the first native Go/compiler applications, puts the compiler's own
DLL directory first, sets native host OS/architecture, clears inherited build
flags for these standalone diagnostics, enables race testing and prevents
toolchain/module downloads. It restores all 14 affected process-environment
variables and its directory in finally, including command/query failures and
invalid metadata. Optional GoPath/CompilerPath arguments select already
installed binaries. Bare Go commands in an unprepared shell can still inherit
the old DLL collision; the runner prepares and restores its own invocation.

Eleven isolated runner fixtures pass: normal success, test failure, host-query
failure, missing Go/compiler, malformed/missing host metadata, multiple
Go/compiler matches, and both initially unset and explicitly empty environment
variables. They also
verify paths with spaces, exact race-test arguments, offline settings,
cross-target reset, error propagation and caller-state preservation. The
first runner attempt exposed multiple Get-Command application matches on this
computer; selecting the first match fixed it and has regression coverage.
A real same-shell run also caught PowerShell's null-to-empty conversion through
SetEnvironmentVariable. The runner now removes absent variables through the Env
provider instead. The unset and empty cases are tested separately, and a real
race run verifies all 14 variables and the caller's directory are preserved.

The maintained server fixtures were then exercised offline. The first attempt
correctly failed on the earlier unpatched archive. Its Git root had been the
parent project, where git apply --check returned success while skipping paths;
after adding a root, its CRLF checkout still did not match the LF patches. This
was a flaw in that local verification setup, not a newly found production
reader/handshake regression. The production build script already initializes
its own repository and checks out with core.autocrlf=false.

A new isolated file-only clone from the cached pinned repository, with network
protocols disabled, supplied the exact 1b1647cd9ddf0abc34b981d4611fc03bcac1ca74
source. LF checkout, own Git-root verification, actual patch diffs and reverse
checks verified both applied patches. The two WebSocket reader cases and four
XHTTP handshake/close cases passed with -race -count=3: 18 case executions.
These execute native Windows Go code, not Linux or Android acceptance.

The correctly patched source cross-compiled offline with the existing Go
1.27.3 and production build flags. Its Linux SHA-256 is
58346E6210AF0B885FEC3BD24C4BC1C55C9BE4CF0191C7F980E6AEBA4FBA376F,
identical to the earlier recorded maintained binary. It was not deployed or
executed here. The older unpatched diagnostic artifact is explicitly marked
invalid; it must not be used for rollout.

Fresh regressions pass: 221 server behavior checks, 67 static checks and 69
Worker checks. The production VPN/Worker source and 213 protected paths retain
their pre-repair hashes or absence state. No transport/profile/default was
retuned to obtain a passing result.

No system/user PATH, Intel Wi-Fi DLL, compiler package, Go pin, VPN source,
config, wake binding or Android source was changed by this repair. The added
files are the diagnostic runner and its two test/fixture scripts; README
documents their use. Evidence is ignored under
data/verification/compiler-2026-11-13/.

The known local implementation fixes from these reviews are complete. Remaining
work is acceptance testing and controlled rollout, not another unmeasured
transport retune. It is not literally only Git push/pull: an authorized,
available Codespace is required, and Worker changes need their own approved
deployment. A Git pull does not deploy a Cloudflare Worker. Android acceptance
and any required signed-release validation remain separate. Tests can still
uncover new defects; no universal bug-free/performance guarantee is implied.

When preparing the eventual commit, stage only reviewed changes. Preserve the
unrelated untracked DIAGNOSTICS_REVIEW_2026-09-06.md rather than blanket-staging
it. Compiler binaries, cached source clones and private verification logs stay
ignored; none is a public release artifact.

## Still Required Outside This Local Review

1. Ask [GitHub Support](https://docs.github.com/en/site-policy/acceptable-use-policies/github-appeal-and-reinstatement)
   for the specific suspension reason and permitted next steps. Do not work
   around a restriction with replacement accounts.
2. Resume experiments only through an account/workspace you are legitimately
   permitted to access. The code cannot restore a suspended account, increase
   quota or establish provider approval.
3. Retire old unattended quota wake automation, including Cloudflare Cron
   Triggers or independently installed VPS/tmux wake loops. No remote automation
   was changed here. Ordinary authenticated on-demand wake remains available.
4. Stop the Codespace when the experiment ends. Local source edits do not alter
   a running old process, installed app, public port or Worker deployment.
5. Before any later rollout, run deployment and phone acceptance on the intended
   available account/network. No VPS migration is part of this correction.

## Support Draft

Review for accuracy before submitting; it has not been sent:

> My account displays a Terms of Service suspension notice but does not identify
> the specific activity. I used Codespaces for a personal Xray-based networking
> project and would like clarification about the reason and permitted scope for
> genuine development/testing. I have prepared local changes retiring synthetic
> anti-idle traffic and scheduled quota revival while preserving authenticated
> on-demand test functionality. These changes are not deployed. The project is
> not intended as a full-time VPN service, and I am not asking to work around the
> restriction through replacement accounts. Please advise the requirements for
> reinstatement and legitimate recovery of my source and account data.
