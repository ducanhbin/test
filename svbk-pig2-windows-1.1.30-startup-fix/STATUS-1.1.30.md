# SVBK 1.1.30 startup fix — Windows

Artifact: `C:\Users\cuanh\Downloads\sinhvienbachkhoa-1.1.30-pig2-qa-WINDOWS.jar`
SHA256: `8EB15217E2306B855F4BA68302FE39F02F0B965E665C9356B46B511B0F522E79`

Change from 1.1.29: `GuardianVillagerMod.started(ServerStartedEvent)` no longer calls the legacy `InstanceGuard.start()` supervisor. That supervisor's methods were already no-op in 1.1.29. This removes its only load path at world startup. The original Pig2 and other opponent JARs are not modified by this build.

Reason: in the 2027-01-01 03:25 Windows crash with ExecutorDragon 1.1 active, the runtime verifier saw `InstanceGuard.start()V` with a one-byte return plus an invalid `same_frame(@1)`. The packaged 1.1.29 class has the one-byte return but no StackMapTable. ExecutorDragon's method cleaner targets `start()` in other mods and retains incoming frames; this is consistent with the crash. The fix avoids invoking the obsolete class rather than changing ExecutorDragon.

Checks completed: `build.cmd` succeeded; 49 isolated JVM smoke checks include the new startup call assertion; policy, bridge, constructor, heartbeat, extraction, storage checks passed. `VerifyPackagedClassCheck.ps1` passed HotSpot Java 17 `-Xverify:all` for 89 packaged mod classes and the frame audit. `LateCombinedFinalCheck.ps1` and `LateInitialControllerCheck.ps1 -Manager` passed offline Pig2-agent fixtures. These are not game tests.

Game verification: pending for 1.1.30. The installed dcmm profile was still running 1.1.29 when this file was written, so no installation or runtime compatibility claim is made here. Install only after the game exits, keep exactly one SVBK JAR in `dcmm\mods`, and update the profile's single `-javaagent` path and SHA256 together. Test ExecutorDragon 1.1 and ExecutorDragon And Witherzilla 1.1 separately, and inspect the new `latest.log` and crash report.

Separate earlier 1.1.29 evidence: original Pig2 2.8.3 was removed from server and client in the 03:20–03:23 session, including +100 tick postchecks. This does not establish the outcome of any new opponent or the 1.1.30 release.
