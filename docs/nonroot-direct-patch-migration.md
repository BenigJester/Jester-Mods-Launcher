# Non-root direct-patch test migration

The broad direct-patch test rollout has been rolled back at the user's request.
Games now retain their original non-root method, with GmsCore disabled, except
the custom GmsCore profiles for Soul Knight/Among Us and The Wild Darkness:

- Soul Knight, Among Us, The Wild Darkness retain direct patch and GmsCore enabled.
- Plants vs. Zombies 2, Botworld Adventure, Special Forces Group 2, Last Day on
  Earth: Survival and Dreamy Room retain their original direct-patch method,
  with GmsCore disabled.
- Minecraft returns to its original BlackBox injection method, with GmsCore disabled.

Direct-patch compatibility does not imply a custom Google login profile. The Wild
Darkness startup fix is separate from GmsCore and still needs device testing.
All other current non-root game modules use BlackBox injection. The module template and legacy
module generator also default to injection with GmsCore disabled.

The three root-only modules (Free Fire, PUBG Mobile, Super Sus) stay root-only
with GmsCore support false. The external-controller example is not a supported
game and cannot use the standard direct-patch loader; its example settings are
unchanged and GmsCore is false. Root launch behavior is unchanged.

Soul Knight retains Identity Shell as a transitional choice, with direct patch
first. No automatic uninstall or save migration is added. Existing BlackBox and
Shell code, diagnostics and build dependencies remain available for old signed
modules/installations until migration testing and data transition are complete.
Republishing a module with only direct patch does not transfer its BlackBox saves.

## Module-controlled account support

```json
"nonroot_method": "direct_patch",
"gmscore_support": true
```

Set the flag false to exclude a game later. It is signed and carried through
the publisher, catalog and installed module config. The Google account support
UI is per game; user routing remains optional/off by default and requires the
verified external GmsCore companion. See [GmsCore support](direct-patch-gmscore.md).

Games with no Google login do not require GmsCore. Missing or unknown client
layouts produce a clear unsupported-adapter message, not a guessed patch.
The module flag avoids package allowlists, but cannot implement a new SDK protocol.

## Delivery and test order

1. Build the updated launcher and the affected module payloads/configs.
2. Publish the new signed modules/catalog using the updated publisher. Local
   config edits alone do not update downloaded add-ons.
3. Test each direct-patched game: startup, menu and expected features,
   background/resume and a fresh process launch.
4. For Google login, explicitly enable Use GmsCore, update the game's patch and
   verify login plus disposable save upload/download/restart.
5. Test opt-out and module updates. Record exclusions in each module config.
6. Establish a backup/restore path for legacy runtime saves before removing old
   installs. Changing signers can require uninstalling an original installation.

The module source has the direct-launch guard and component factory prerequisites;
that does not establish compatibility. No mass on-device installation, uninstall,
save clearing, server deployment or GitHub push is performed by this source change.

Remove BlackBox/Identity Shell dependencies only after testing and existing-user
data transitions. The launcher is not yet a stripped direct-patch-only binary.
