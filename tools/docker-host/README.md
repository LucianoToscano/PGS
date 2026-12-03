# Host development container (task 162)

Initial Linux C++17/Python 3.12 image for the existing reviewed native host harness. This is not the Android build/signing environment. Do not include game inputs, device sockets, signing material or credentials.

Build with only the Dockerfile as context, from the repository root:

    docker build -t local-host-qa - < tools/docker-host/Dockerfile

For a clean tracked-only checkout, run with the source mounted read-only and network disabled:

    docker run --rm --network none --read-only --tmpfs /tmp:rw,nosuid,nodev,size=512m --cap-drop ALL --security-opt no-new-privileges --mount "type=bind,src=$PWD,dst=/workspace,readonly" local-host-qa --list

To run reviewed fixtures, replace --list with the selected fixture stems. The harness also checks leaf sources that need the pinned Dobby dependency; pre-stage it through the project's reviewed checksum-verified dependency preparation in the clean checkout. Do not pass --download-deps into the network-disabled container. The fixture command fails if its dependencies are absent. The image requires an explicit build step with package-network access; no external build service or publication.

The default base tag and Debian package versions are not frozen digests; this first image defines the environment, not bitwise reproducibility. Next: verify registry digest, record package versions, run list and complete host fixture suite, then document separate Android SDK/NDK requirements. No Docker build or physical-device validation claimed.
