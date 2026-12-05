# Android audit and phone acceptance, 2026-11-29

Base: `031469298724f038758cd24839007f9ecbf2a733`. Local Android candidate only.
Public main and the Codespace remained on the base commit. No server, Worker,
native binary, saved route, or preference changes were deployed.

## Changes and local verification

- Preserve date-form direct GitHub retry deadlines, including a later rate-limit reset.
- Keep an IPv6 endpoint alternative only when dual-stack failover has room; keep IPv4 first.
- Decode the actual queried DNS answer and account for exact SSE body bytes in device checks.
- Ignore reordering of the same physical DNS servers but reverify if resolver membership changes.
- Release native ownership after a failed stop reply only when the core confirms it is stopped.
- Check release signing on packaging tasks, not arbitrary Gradle command-line arguments.

The new DNS-reorder and native-stop tests failed against the original behavior
and passed with the fixes. The filtered debug test that previously tripped the
signing check passed; the verifier still rejected missing signing credentials
and was present in the release bundle task plan.

Local results: 799 Android unit tests, zero failures/errors/skips; both debug
APKs built; HEV and libXray checks passed; lint 0 errors and 27 warnings;
67 server static checks and 49 Python tests passed. The replacement certificates
matched the installed backups, and both APK digests matched after installation.

App APK SHA-256: `C369BF6F706517FA163ED8F5CCC563922ED9E05ECF8541D6E55B4D1039129BB0`.

## Physical-device results

| Check | Observation |
| --- | --- |
| DNS and SSE parser checks | 5 passed on the phone. |
| Direct GitHub wake | Already-running Codespace ready via GitHub API in 995 ms. Not a cold wake. |
| Egress and DNS capture | HEV/XHTTP and Native/WS both showed a US IPv4 exit distinct from the physical exit. Both decoded a matching intercepted UDP DNS answer; reserved destination did not answer on the physical baseline. |
| Same-handle link change | Injected callback reverified the route without replacing TUN. |
| LTE outage | After 8 seconds offline, tunnel verified 4.08 s after physical network return; first fresh HTTPS completed at 5.51 s; all three completed by 8.39 s. |
| Native/WS idle | 116.3 s background interval, screen interactive; three reused requests 280-302 ms, three fresh requests 1.40-1.42 s. |
| Repeated core stops | Both recovered with working HTTPS, in 7.40 s and 7.23 s. |
| Public SSE | 3,731 events over 120.07 s; first event 1.76 s; largest observed gap 353 ms, HEV/XHTTP. Not a new authenticated AI-app test. |
| YouTube | Three-minute Native/WS window; first reported Playing at 6.29 s, 173.6 s observed Playing, zero reported post-start buffering transitions. Media-session observations, not decoded-frame or resolution measurements. |
| Concurrent transfers | Native/WS, 120 MiB synthetic payload; 159 usable HTTPS responses during the workload, 136 entirely inside bulk-request intervals. Latency across the 159: median 299 ms, p95 913 ms, max 1,152 ms. Not simultaneous video and upload. |

The tests restored mobile data and the prior disconnected VPN state. Raw local
device test outputs are in `build/device-verification-2026-11-29/`.

## Performance and release decisions

With the previous app build on the same phone and selected XHTTP profile,
an A/B/A sample of the existing upload-tuning option finished a 2 MiB upload
in 9.45 / 1.64 / 8.80 s. The 8 MiB downloads took 4.47 / 4.08 / 3.88 s.
The variant was temporary. This supports more tests for that path, not blanket
tuning or a claim that the actual fallback edge was identical throughout.

Do not infer speed or stability from the full external patch applying cleanly.
No measured basis was found to halve TCP user timeout, increase HEV buffers,
change capture order, or auto-select BBR. Keep the native core update separate:
the upstream MPTCP mitigation is real, but kernel reachability on this
Codespace was not verified. MASQUE in upstream Xray is not a configured app
fallback.

Remaining release gates: rebuild and verify updated native payloads, a signed
in-place upgrade, repeated LTE and real Wi-Fi/LTE transitions, IPv6-capable
and fail-closed checks, and sustained playback while uploading. No
all-network, leak-free, or competitor-superiority guarantee follows from
these samples.
