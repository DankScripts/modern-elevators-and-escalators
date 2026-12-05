# Modern Elevators and Escalators

Unofficial Minecraft 1.20.1 Forge backport of Modern Elevators and Escalators
3.1.6. This branch contains version 1.0.1. The NeoForge 1.21.1 port is maintained
on the `neoforge` branch.

## Building

Use JDK 17 (or a Gradle JVM with a JDK 17 toolchain) and the included Gradle wrapper:

```shell
sh ./gradlew check runGameTestServer jarJar
```

On Windows, use `gradlew.bat` instead. The distributable is written to
`build/libs/`. Use the jarJar output, not the slim JAR. Gradle downloads the
required build dependencies on the first build. The mod targets Forge 47.4.28
or newer within the 47.x series.

## Attribution

The original mod is by Jonathan Ho. See [LICENSE](LICENSE) and
[upstream/PROVENANCE.txt](upstream/PROVENANCE.txt) for attribution and
details about the reference source and included assets.
