# Native test paths / Caminhos de testes nativos

## Linux CI (no device)

- The existing `native-regressions` job discovers Python host wrappers (`pgs/test/test_*_native.py`).
- The `native-host-fixtures` job runs `python -B pgs/native_host_harness.py` and compiles/runs 17 reviewed standalone C++ fixtures, including policy, ranking, diagnostics and controller fixtures. It needs only a Linux C++17 compiler; assertions remain enabled. `--list` lists the allowlist; pass individual stems to repeat selected tests.
- This allowlist is not a claim that every other C++ file requires a device. The remaining fixtures must be classified by dependencies, linking strategy and runtime before promotion to host CI. Do not blindly invoke all C++ files.
- Failure or timeout is a CI failure. A host test uses simulated state and does not establish Android ABI, live game or physical device compatibility.

## Optional Android / NDK harness

`python -B pgs/native_harness.py TEST_STEM --abi arm64-v8a` compiles selected Android fixtures with the configured NDK; it does not execute them. Only with an explicitly supplied `--serial DEVICE_SERIAL` does it push and run against a reviewed matching native library on that authorized device. Never make a physical device or signing secret a requirement of routine source CI.

## Português (Brasil)

A CI Linux mantém os testes host existentes e acrescenta 17 fixtures C++ independentes, compiladas e executadas sem Android, ADB, jogo ou segredos. Os demais testes precisam de classificação de dependências antes de inclusão. O harness Android permanece separado: sem serial ele apenas compila; com serial explícito executa testes selecionados usando a biblioteca revisada e ABI correspondente. Nenhum desses resultados substitui a homologação em aparelho físico.

The v0.3.9 integration also syntax-checks the new native Auto Max and PokéStop Tour sources against the migrated headers. A full linked Android NDK build remains necessary.
