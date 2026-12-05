# Modern Elevators and Escalators

Unofficial Minecraft 1.21.1 NeoForge port of Modern Elevators and Escalators
3.1.6. This branch contains version 1.0.1. The Forge 1.20.1 port is maintained
on the `forge` branch.

## Building

Use JDK 21 and the included Gradle wrapper:

```shell
sh ./gradlew check runGameTestServer jar
```

On Windows, use `gradlew.bat` instead. The distributable is written to
`build/libs/`. Gradle downloads the required build dependencies on the first
build. The mod targets NeoForge 21.1.252 or newer within the 21.1 series.

## Attribution

The original mod is by Jonathan Ho. See [LICENSE](LICENSE) and
[upstream/PROVENANCE.txt](upstream/PROVENANCE.txt) for attribution and
details about the reference source and included assets.
