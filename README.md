# Modern Elevators and Escalators

Unofficial Minecraft 1.21.1 Fabric port of Modern Elevators and Escalators
3.1.6, based on the NeoForge 1.0.1 port. This branch contains version 1.0.1;
the NeoForge and Forge ports are maintained on their respective branches.

Install Fabric Loader 0.16.14 or newer and Fabric API 0.116.19+1.21.1 or
newer for Minecraft 1.21.1 on both client and server. Clients connecting to a
server running this mod need a compatible Fabric build.

Client settings are in `config/mtr-client.json`. Render distance is in chunks
(0 follows Minecraft's view distance); the render-distance ratio ranges from
0 to 15 and the dynamic texture resolution from 0 to 7. Restart the client
after editing the settings.

## Building

Use JDK 21 and the included Gradle wrapper:

```shell
sh ./gradlew check build
```

On Windows, use `gradlew.bat` instead. The distributable is written to
`build/libs/`; the distributable ends in `1.0.1-fabric.jar`, not `-sources.jar`.
Gradle downloads the required build dependencies on the first build. `check`
runs the regression suite in isolated Fabric server and client test runtimes;
the ordinary Gradle JUnit worker is disabled because it does not load Fabric.
The client regression run initializes a Minecraft client and exits after testing.
The user has confirmed the Fabric build works; real multiplayer still requires testing.

## Attribution

The original mod is by Jonathan Ho. See [LICENSE](LICENSE) and
[upstream/PROVENANCE.txt](upstream/PROVENANCE.txt) for attribution and
details about the reference source and included assets.
