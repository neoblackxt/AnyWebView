# Compile-only libxposed API 100 interface sources

The ten `.java` files under `src/main/java/io/github/libxposed/` are unmodified copies from
[`libxposed/api`](https://github.com/libxposed/api) commit
`e2588ee24b` (`e2588ee24b` — 2023-08-15, "Remove extras"), licensed under Apache-2.0 (see `LICENSE`
in this directory; the upstream repository has no separate `NOTICE` file).

This is the annotation-style API 100 interface implemented by official LSPosed v1.9.x and
JingMatrix LSPosed v1.11.0 (`JingMatrix/Vector` tag `v1.11.0`, whose `libxposed/api` submodule commit
`54582730315ba4a3d7cfaf9baf9d23c419e07006` has byte-identical copies of `XposedInterface.java`,
`XposedModule.java`, `XposedModuleInterface.java` and the three annotation files — all SHA-256 hashes
below match both commits). It was never published to Maven Central (`io.github.libxposed:api:100` on
the public repository is a different, unreleased hooker-object design).

These classes are referenced ONLY via `compileOnly`. The frameworks supply
`io.github.libxposed.*` at runtime; packaging them into the module APK is explicitly rejected by
LSPosed and breaks module loading. `SHA256SUMS` records the exact file hashes for auditing.

```text
7f6849d4c1b1f733877c1a31bc27c7859e878be3ad595501f2eef881783d9ce3  io/github/libxposed/api/XposedInterface.java
5d91b68cf8590d98b800627fc8061a73e78b23058a2e9af5e45e6cd157e822f1  io/github/libxposed/api/XposedInterfaceWrapper.java
e637243513822de90613cdcae59ddfd2eb3468e2f071de3f5469ebbc4c5db357  io/github/libxposed/api/XposedModule.java
3d895b070274331b0731c7a9c78437017664fd988417f81384c2a6e837f1742a  io/github/libxposed/api/XposedModuleInterface.java
0c5b2708045e6a7d7ee8ed27e6600e3700433d96d0d456ade1bb8a80b7fd132e  io/github/libxposed/api/annotations/AfterInvocation.java
56eb5f7d81150f4732f282b445cff51f586edc23df4b5765de10c055f1bacc1c  io/github/libxposed/api/annotations/BeforeInvocation.java
73ab091f7deafb8d5e7d83561dff96673b58c697f0909b3151e4659b871e7afc  io/github/libxposed/api/annotations/XposedHooker.java
c6c8254f8ebcd7df4327d642071cc55d30fa35d0b44e58b7da84b94fe03e17af  io/github/libxposed/api/errors/HookFailedError.java
ca0477dd87e3ff9ede752611745e837ce9c56e70bc87903a9b483d85ece6ce05  io/github/libxposed/api/errors/XposedFrameworkError.java
f8e974c0208865609627caac921d188e15f8c1400f53b6fd7796c9eb836a4e73  io/github/libxposed/api/utils/DexParser.java
```
