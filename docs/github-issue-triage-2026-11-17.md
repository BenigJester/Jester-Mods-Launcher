# GitHub issue triage — 2026-11-17

Repository: https://github.com/BenigJester/Jester-Mods-Launcher/issues

Verified result: 92 issues reviewed, assigned to BenigJester, and labeled; 24 duplicates closed, 16 closed with instructions, 24 closed for unanswered reporter follow-up, and 28 kept open. All 92 resulting states, assignments, and planned labels were checked against GitHub with no mismatches. No open issue was left unassigned to BenigJester.

## Standing triage rules requested by BenigJester

1. Assign reviewed issues to BenigJester, retaining any existing assignees.
2. Close duplicates with a link to the main report; retain their diagnostics and attachments.
3. Close unanswered requests for reporter information/testing after 24 hours. Do not use this inactivity rule when the latest message is from the reporter or anyone other than BenigJester. A maintainer announcement about pending publication is not an unanswered reporter request.
4. Give concrete instructions and close reports that only require setup or usage guidance. Explain how to reopen if the instructions do not resolve the problem.
5. List launcher fixes supported by evidence; distinguish them from unresolved investigations and game module work.
6. Apply existing issue labels according to the evidence.
7. Close clear nonsense or empty non-actionable submissions as invalid and remove our triage replies from those threads. Preserve meaningful symptom reports, even if their body is empty.

Follow-up cleanup: closed #236, #235, #234, #208, #207, #200, #197, and #195 as invalid; removed the one triage reply from each and verified removal. Kept #181 open because its title describes an actual missing-audio symptom. This leaves 20 of the originally reviewed issues open.

## Launcher work supported by evidence

| Issue | Evidence | Concrete launcher work |
| --- | --- | --- |
| [#210](https://github.com/BenigJester/Jester-Mods-Launcher/issues/210) | Full report: Android 14; prepared package verified; preserving game files fails with `AccessDeniedException` for `/storage/emulated/0/Android/obb/com.ChillyRoom.DungeonShooter`. | Check OBB access before advancing into replacement confirmation, and provide an accurate access-denied recovery path. Preserve the existing game and save; do not bypass preservation or assume a free-space problem. Relevant code: `GameObbManager.preserveInstalled`, `GameExpansionFiles.preserveInstalled`, and the package replacement flow in `LauncherActivity`. |
| [#244](https://github.com/BenigJester/Jester-Mods-Launcher/issues/244) | Package verification succeeded; Android installer session opened; completion callback did not arrive before recovery timeout. | Correct the timeout message that currently says Android did not open the installer. Distinguish missing completion evidence from an unopened installer, and review reconciliation/retry behavior. Relevant code: `finishGameInstallerReconciliationFailure` in `LauncherActivity`. The report establishes a timeout, not its underlying cause. |

These are scoped fixes/investigations supported by the reports. This triage pass does not implement or claim to resolve them.

Subsequent implementation: OBB preservation now runs before replacement confirmation, with a distinct access-denied message. Installer callback timeout text no longer claims the installer never opened, and background installer recovery checks repeat while the Android prompt is foregrounded. These source changes are local and unpublished; affected-device confirmation remains outstanding. All 18 targeted tests pass. Full non-root suite: 423 passed, 2 skipped, 3 failures in existing `DirectPatchMigrationTest` module-config expectations (unrelated to this change). Issues #210 and #244 remain open.

## Keep open for investigation, with causes unconfirmed

- [#209](https://github.com/BenigJester/Jester-Mods-Launcher/issues/209) and [#203](https://github.com/BenigJester/Jester-Mods-Launcher/issues/203): root setup times out at `waiting_for_process` on the same Android 17 / KernelSU device with different games. Investigate process detection, waiting, and incomplete command-output diagnostics. These are related attempts, not exact duplicates, and do not establish a root-provider defect.
- [#222](https://github.com/BenigJester/Jester-Mods-Launcher/issues/222): SAS4 ANR with service timeout and rising main-thread pending time. Enough to investigate BlackBox responsiveness; not enough to identify the responsible call. Duplicate #223 points here.
- [#196](https://github.com/BenigJester/Jester-Mods-Launcher/issues/196): startup exception in pasted summary, but the attached file shows a successful update check. Requested the actual failed-launch report. Repeated attempts #205 and #206 point here.
- [#240](https://github.com/BenigJester/Jester-Mods-Launcher/issues/240): SAS4 summary with an attached Shadow Fight 2 timeout report. Requested a matching report; this mismatch alone does not prove a launcher export defect.

## Maintainer work retained

Kept #152, #149, #140, and #135 open: their latest maintainer messages describe pending module publication/testing, rather than an unanswered request for reporter input. Existing release-status labels were preserved; this pass did not verify those module releases.

Game-specific feature requests and compatibility work remain separate from the launcher fix list. Empty issues received requests for information and remain open for a reply.

## Audit artifacts

The local `temp/github-triage-plan.json` records every reviewed issue's intended state, labels, assignment, and exact comment. `temp/github-triage-actions.jsonl` records completed GitHub mutations. Each issue's state and `updated_at` were checked again immediately before editing; issues changed since review are skipped for fresh review.
