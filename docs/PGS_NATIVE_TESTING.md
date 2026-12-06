# Native test paths / Caminhos de testes nativos

## Linux CI (no device)

- The existing `native-regressions` job discovers Python host wrappers (`pgs/test/test_*_native.py`).
- The `native-host-fixtures` job runs `python -B pgs/native_host_harness.py` and compiles/runs 27 reviewed standalone C++ fixtures, including policy, ranking, diagnostics and controller fixtures. It needs only a Linux C++17 compiler; assertions remain enabled. `--list` lists the allowlist; pass individual stems to repeat selected tests.
- The scene cache fixtures are `pgs_scene_cache` (the weak header without its implementation: every helper degrades to the plain search) and `pgs_scene_cache_impl` (the implementation against a fake il2cpp universe: cached map, generation bumps, 500 ms retry window, unsorted search method, shared base, non-owner thread, one search per pulse). The harness also syntax-checks `pgs_scene_cache.cpp` on every run.
- The Nearby fixture is `pgs_nearby_snapshot` (the snapshot reader against a fake runtime transport: silence with the view closed/off/stale, Unavailable when the runtime echoes a session without a snapshot, stop on session end, fresh session re-read, stop no-op, wrong-thread silence). It syntax-checks `pgs_nearby_snapshot.cpp` on every run.
- This allowlist is not a claim that every other C++ file requires a device. The remaining fixtures must be classified by dependencies, linking strategy and runtime before promotion to host CI. Do not blindly invoke all C++ files.
- Failure or timeout is a CI failure. A host test uses simulated state and does not establish Android ABI, live game or physical device compatibility.

## Optional Android / NDK harness

`python -B pgs/native_harness.py TEST_STEM --abi arm64-v8a` compiles selected Android fixtures with the configured NDK; it does not execute them. Only with an explicitly supplied `--serial DEVICE_SERIAL` does it push and run against a reviewed matching native library on that authorized device. Never make a physical device or signing secret a requirement of routine source CI.

## Opt-in per-frame timing (pulse_perf)

Off by default: the only cost is one relaxed atomic load per probe. Turn it on with

```sh
adb shell setprop debug.pgs.perf 1
```

(read every few seconds, so no restart is needed) and read it with

```sh
adb logcat -s PGSPref
```

Each 5 s window prints the frame pacing seen from the Unity loop (time between pulses), the time spent in each native host's tick, and the natural camera getter hook. Sub-steps averaging 5 µs or peaking at 300 µs in a window are listed on a second line. Nothing is measured or logged while it is off. The probes live in `pgs/native/pgs_pulse_perf.h` (`PGS_SCOPE` / `PGS_LAP`); the runtime host calls `pgs_perf::frame()` / `flush()` once per pulse.

## Português (Brasil)

A CI Linux mantém os testes host existentes e acrescenta 27 fixtures C++ independentes, compiladas e executadas sem Android, ADB, jogo ou segredos. Os demais testes precisam de classificação de dependências antes de inclusão. O harness Android permanece separado: sem serial ele apenas compila; com serial explícito executa testes selecionados usando a biblioteca revisada e ABI correspondente. Nenhum desses resultados substitui a homologação em aparelho físico.

A medição opt-in de tempo por quadro (`pulse_perf`) fica desligada por padrão: ligue com `adb shell setprop debug.pgs.perf 1` e leia com `adb logcat -s PGSPref`. Cada janela de 5 s mostra o ritmo de quadros, o tempo por host nativo e o getter da câmera. Nada é medido ou registrado enquanto estiver desligado.

The v0.3.9 integration also syntax-checks the new native Auto Max and PokéStop Tour sources against the migrated headers. A full linked Android NDK build remains necessary.
