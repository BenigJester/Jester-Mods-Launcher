# Retain WebView ownership across guest-bind retries

Issue: https://github.com/BenigJester/Jester-Mods-Launcher/issues/260

The report identifies `all_owners_busy` during WebView setup. One source path
could consume several slots inside a single process: successful suffix setup
was followed by another binding failure before `mBoundApplication` was assigned.
The next bind acquired another lease, overwrote the retained reference and tried
to configure Chromium again. The older locks had no deterministic cleanup.

A process owner now configures the suffix once and retains that same lease
across retries for the same canonical ownership root and guest identity. A
different identity fails closed. If suffix configuration itself throws, only
that uncommitted lease is released. Failures later in binding retain ownership
because Chromium's profile choice is already process-wide.

The four stable profiles, existing data and exclusive OS locks are unchanged.
No profile deletion, forced reclamation, extra profiles or other-process kills
are introduced. Four genuinely live owners still produce `all_owners_busy`.

Validation: six lease tests pass, covering twelve bind retries with one suffix
configuration, failure cleanup, cross-process exclusion, alternate exhaustion,
identity separation and typed failure privacy. The Bcore production Java compiles.
This fixes the verified retry leak; it does not prove which owners were present
on the original reporter's device. Keep the issue open for release and retesting.
