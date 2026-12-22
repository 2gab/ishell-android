# ishell-android

App Android nativo do [ishell](https://github.com/2gab/ishell), player de música e podcast pensado para rodar bem no celular.

The name "ishell" and the logo are not covered by the GPL: see [TRADEMARKS.md](TRADEMARKS.md).

## Instalar o 1.0.0-rc3

Precisa de Android 8.0 ou mais novo, num celular de 64 bits (`arm64-v8a`).

1. Baixe o `ishell-1.0.0-rc3.apk` em
   [Releases](https://github.com/2gab/ishell-android/releases).
2. Abra o arquivo no celular e permita a instalação por essa origem, se o Android pedir.

Pelo computador, com a depuração USB ligada: `adb install ishell-1.0.0-rc3.apk`.

Para conferir que o APK é o oficial, rode, com o `apksigner` do build-tools do Android:

```sh
apksigner verify --print-certs ishell-1.0.0-rc3.apk
```

O SHA-256 do certificado tem que ser (o `apksigner` mostra em minúsculas e sem os `:`):

```
7C:90:D1:99:A6:3A:1E:7E:D1:EC:AB:03:9A:A7:2F:CB:A3:84:96:B3:12:AD:1A:0E:75:05:72:21:A4:D7:AC:F5
```

O que mudou em cada versão está no [CHANGELOG.md](CHANGELOG.md); como gerar e conferir uma
versão, em [docs/release.md](docs/release.md).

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
`cargo-ndk`, e o NDK na versão `ndk` do `gradle/libs.versions.toml`
(hoje 28.2.13676358) instalado via `sdkmanager`.
