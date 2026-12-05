# Direct GitHub wake and Android recovery, 2026-12-03

Tested the debug candidate based on `3ff913164fae10809616ff2c48c82dcad1df828c`
on a Galaxy A52s running Android 14. The selected XHTTP profile and its
enabled direct-wake account matched the same East US 2 Codespace. GitHub
reported an effective idle timeout of 89 minutes. XHTTP port 443 was public;
optional WebSocket port 8443 was private and was not tested.

Installed both APKs in place using the existing signing certificate.
Android retained its VPN consent, profile, and direct GitHub wake setup.
Post-install SHA-256:

- App: `7D2AC551558C719C6185DB54FDF79D2BC955089F2D0545E4B0AC89001F8E3BC9`
- Instrumentation: `0AF7CAD4B416A48AEF344A15B0F98C38D54D03178CCB6F4B4EB57C9A63FA2B91`

| Check | Result |
| --- | --- |
| Cold GitHub Direct wake | GitHub reported Shutdown before the test; the phone requested Start, and GitHub progressed through Queued to Available. Auto chose Native/XHTTP. Verified tunnel after 23.77 s; first complete HTTPS response after approximately 24.47 s; all three HTTPS probes passed. No CLI start, forced stop, Worker, or alternate origin was involved. |
| Warm-origin LTE interruption | Eight-second radio outage. The tunnel verified 3.36 s after physical network return. The HTTP client retained across the outage completed its first request after 3.97 s, with 3/3 responsive before pool eviction. The trace shows new sockets, not survival of old connections. The explicit fresh-pool phase also passed 3/3. |
| Warm-origin background idle | Native/XHTTP stayed connected for a measured 116 s with the screen interactive. The first three requests with the existing client took 603-625 ms; those requests opened new sockets. Fresh-pool requests took 582-647 ms. |
| Egress and DNS | Native/XHTTP and HEV/XHTTP each reached a US public IPv4 different from the physical-network IP and decoded a matching intercepted UDP DNS response. This is not an IPv6, reboot, or process-death leak test. |
| Final state | The original profile/account check still passed. Mobile data was restored and the VPN returned to its initial disconnected state. |

Verification: 799 Android unit tests passed without errors, failures, or
skips. Functional debug and instrumentation builds, pinned native bundle
checks, and lint (0 errors, 11 warnings) passed.

The one-second early poll is covered by a simulated acknowledged start;
subsequent polls retain their normal cadence and ambiguous responses do not
issue another POST. The live timings characterize this single recovery
sample, not a before/after speedup or a guarantee of the next cold start.
No idle keepalive or scheduled stop/start loop was added. No server or Worker
changes were required.
