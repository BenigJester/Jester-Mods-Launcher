# Preserve Android activity-start command results

Follow-up to launcher issues #209, #203 and #314. Their reports time out after
`launch_command_returned`, without proving that a target process event arrived.

The native launcher previously discarded `pclose` status for `am start` and
treated any output lacking four error phrases as success. An empty command
failure therefore bypassed the existing fallback. It now checks the actual
exit status, bounds retained internal output, and recognizes additional fixed
Android error forms such as SecurityException and Error type 3. Output remains
private; reports expose only fixed accepted/failed categories and numeric status.
An accepted command still does not prove that the game opened or that injection
succeeded. Existing process-event and breakpoint waits remain authoritative.

Both bundled production injector assets were rebuilt with NDK 30, Android API 21,
static libc++, ARM64 and x86-64. Source-only changes would leave the APK running
the old helper, so the rebuilt assets are included in the same fix.

Validation: a standalone ARM64 shell fixture on the connected device checks
successful output, an empty exit-7 failure and zero-exit Android error text.
No game process is launched or attached by this fixture. Fourteen Root diagnostic
tests plus the architecture-selection test pass, including checks that both
bundled assets carry the new evidence. The original reporter's KernelSU/device
timeout still needs confirmation after release; this change does not establish
that its missing event was caused by an activity-start failure.
