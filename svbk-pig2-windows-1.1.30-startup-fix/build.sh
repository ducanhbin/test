#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
cp_lib='input/original-1.0.4.jar:lib/asm-9.7.1.jar:lib/asm-tree-9.7.1.jar:lib/asm-analysis-9.7.1.jar:lib/lwjgl-3.3.1.jar:lib/lwjgl-opengl-3.3.1.jar:lib/joml-1.10.5.jar:lib/jna-5.12.1.jar:lib/jna-platform-5.12.1.jar'
mkdir -p build dist
java -jar lib/ecj-3.38.0.jar -17 -cp "$cp_lib" -d build src/com/guardianvillager/ProjectionControl.java src/com/guardianvillager/PackRules.java src/com/guardianvillager/client/SwapFrameGate.java src/com/guardianvillager/client/ProjectionResilience.java src/com/guardianvillager/client/ProjectionContinuity.java src/com/guardianvillager/client/ProjectionDraw.java src/com/guardianvillager/client/ExternalBridge.java src/com/guardianvillager/bootstrap/StandaloneBootstrap.java src/com/guardianvillager/bootstrap/ConstructorBootstrap.java src/com/guardianvillager/combat/GenericRemovalFallback.java src/com/guardianvillager/combat/VanillaStorageEvictor.java src/com/guardianvillager/combat/TargetDiagnostics.java src/com/guardianvillager/hybrion/HybrionBundle.java src/patch/Patch.java tests/Smoke.java
java -cp "build:$cp_lib" patch.Patch input/original-1.0.4.jar build dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar
java -Xverify:all -cp "build:$cp_lib" Smoke dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar build/harness
java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build/policy-harness @tests/policy-sources.txt
java -Xverify:all -cp "build/policy-harness:build:$cp_lib" PolicySmoke

java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build tests/BridgeSmoke.java
java -Xverify:all -cp "build:$cp_lib" BridgeSmoke
java -Xverify:all -Dsvbk.overlay.directStateWrite=true -cp "build:$cp_lib" BridgeSmoke
java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build tests/BootstrapSmoke.java
java -Xverify:all -cp "dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar:build:$cp_lib" BootstrapSmoke
java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build tests/ConstructorSmoke.java
java -Xverify:all -cp "dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar:build:$cp_lib" ConstructorSmoke
java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build tests/HeartbeatSmoke.java
java -Xverify:all -cp "dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar:build:$cp_lib" HeartbeatSmoke
java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build tests/ExtractionSmoke.java
java -Xverify:all -cp "dist/sinhvienbachkhoa-1.1.20-general-combat-WINDOWS.jar:build:$cp_lib" com.guardianvillager.client.ExtractionSmoke

java -jar lib/ecj-3.38.0.jar -17 -cp "build:$cp_lib" -d build/storage-harness tests/StorageSmoke.java tests/kakiku/pig2mod/map/MySet.java
java -Xverify:all -cp "build/storage-harness:build:$cp_lib" StorageSmoke
