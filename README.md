# ishell-android

App Android nativo do [ishell](https://github.com/2gab/ishell), player de música e podcast pensado para rodar bem no celular.

The name "ishell" and the logo are not covered by the GPL: see [TRADEMARKS.md](TRADEMARKS.md).

## Core Rust (`:core-ffi`)

O núcleo em Rust ([ishell-core](https://github.com/2gab/ishell-core)) entra como
git submodule em `third_party/ishell-core`, fixado num commit (nunca branch
móvel):

```sh
git submodule update --init
```

O módulo `:core-ffi` compila esse submodule para Android via `cargo ndk`
(`arm64-v8a` e `x86_64`, profile release) e gera os bindings Kotlin com o
`uniffi-bindgen` do próprio core, a partir de um build host sem strip (a
metadata do uniffi não sobrevive ao strip). Os `.so` e os bindings gerados
ficam em `core-ffi/build/` e não são versionados.

Para desenvolver contra outro checkout do core (ex. um clone irmão em
`../ishell-core`) em vez do submodule fixado, aponte `ishell.core.dir` no
`local.properties` (que já não é versionado):

```properties
ishell.core.dir=/caminho/para/ishell-core
```

Pré-requisitos no ambiente de build: Rust (toolchain fixada no
`rust-toolchain.toml` do core, instalada automaticamente pelo rustup),
`cargo-ndk`, e o NDK na versão `ndkVersion` do `core-ffi/build.gradle.kts`
(hoje 28.2.13676358) instalado via `sdkmanager`.
