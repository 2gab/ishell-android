<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# CLAUDE.md — regras de trabalho neste repositório

## Git e fluxo de PR

- Nunca commitar direto na `main`. Um branch por tarefa, prefixado por
  `feat/`, `fix/`, `docs/` ou `chore/`.
- Commits em [Conventional Commits](https://www.conventionalcommits.org/), em inglês.
- Nunca dar `git push`, abrir PR ou fazer merge sozinho. Ao terminar uma tarefa:
  escrever o corpo do PR em `~/pr-<branch>.md` (seções "O que mudou" e "Como
  testar", com comandos e passos) e entregar ao usuário os comandos prontos para
  ele rodar:
  ```
  git push -u origin <branch>
  gh pr create --base main --title "..." --body-file ~/pr-<branch>.md
  ```
- Subagentes só leem. Nenhum subagente escreve arquivo, commita ou dá push —
  isso é feito sempre pelo agente principal.
- Arquivos untracked que não pertencem à tarefa atual (ex. material de outra
  tarefa em progresso) não são adicionados, movidos nem apagados.

## Licença

- Todo arquivo novo leva o cabeçalho `SPDX-License-Identifier: GPL-3.0-or-later`
  nas primeiras linhas (comentário no formato da linguagem do arquivo).
- O ishell desktop é fork do termusic e é majoritariamente MIT (exceção:
  `lib/src/podcast/mod.rs`, GPLv3). Código MIT trazido de lá pode ser
  incorporado: o arquivo mantém o aviso de copyright original e
  `SPDX-License-Identifier: MIT` (ou `MIT AND GPL-3.0-or-later` se for
  modificado aqui de forma substancial), e nunca é relicenciado
  silenciosamente. Em caso de dúvida sobre a origem ou licença de um trecho,
  parar e perguntar.
- O script de SPDX aceita qualquer identificador; a regra GPL-3.0-or-later
  vale para arquivos novos.
- `scripts/check-spdx.sh` roda no CI e falha se faltar o cabeçalho em `.kt`,
  `.kts`, `.java`, `.rs`, `.sh` ou `.xml` versionado (exceto `build/` e gerados).
- Imagens de referência de terceiros (moodboards, prints de outros apps) nunca
  entram no repositório.

## Conteúdo

- Sem downloader no app principal; áudio nunca vai para outra pessoa (só
  controle/metadados); exemplos/testes/fixtures só com conteúdo Creative
  Commons ou domínio público; nada de contornar DRM — ver
  [docs/adr/0001-distribution.md](docs/adr/0001-distribution.md),
  [docs/adr/0003-yit.md](docs/adr/0003-yit.md) e
  [docs/adr/0004-audio-sharing.md](docs/adr/0004-audio-sharing.md).
- Fontes remotas só do próprio usuário, sem SDK proprietário — ver
  [ADR 0006](docs/adr/0006-remote-sources.md).

## Ambiente

- Android SDK em `~/android-sdk`.
- O Gradle roda com o JDK 27 instalado no sistema; o projeto usa toolchain
  Java 17 (resolvido via plugin `foojay-resolver-convention`, ver
  `settings.gradle.kts`) para compilar/testar.
- Emulador padrão: `emulator-5554` (API 36, x86_64).
- `local.properties` nunca é commitado (já no `.gitignore`).
- Não instalar nada no sistema (`pacman`, `sdkmanager`, `rustup`,
  `cargo install`, etc.) sem perguntar antes.

## Verificação obrigatória antes de dizer que terminou

```
./gradlew assembleDebug testDebugUnitTest lint
```

Se a tarefa mexeu em UI: instalar no emulador e tirar screenshots em retrato e
paisagem (`adb exec-out screencap`), listando os caminhos dos arquivos gerados.

Antes de rodar os testes instrumentados (`connectedDebugAndroidTest`
desinstala o app e apaga os dados dele): copiar os dados do app para
`~/ishell-backup/<data>/`. Depois, restaurar e conferir cada arquivo por hash.
Backups e arquivos temporários ficam sempre em `~/`, que sobrevive a um
reinício da máquina.

### Emulador

- Nunca iniciar o AVD com `-read-only`: ele devolve o disco do AVD ao último
  snapshot e apaga tudo o que veio depois. Usar `-no-snapshot`.
- Scripts de input (`adb shell input`) rodam em modo avião e checam, antes de
  **cada** input, se o ishell está em primeiro plano. Se não estiver, param.
- Nunca interagir com outros apps do emulador.

## Outras regras inferidas dos docs (`docs/android.md`, `docs/vision.md`, `docs/core.md`)

- `minSdk` 26 / `targetSdk` 37 (`compileSdk` 37.2) — não baixar sem motivo.
- ABIs: só `arm64-v8a` em build publicado; `x86_64` é só para
  debug/emulador, nunca publicado; `armeabi-v7a` fora.
- O ishell-core entra como git submodule em `third_party/ishell-core`,
  fixado num commit (nunca branch móvel), compilado com `cargo-ndk` por uma
  task do Gradle; para desenvolvimento local, `ishell.core.dir` no
  `local.properties` aponta para outro checkout.
- Sem telemetria; descoberta por proximidade desligada por padrão; tema
  padrão `ishell`; visualizador só processa PCM enquanto está visível na tela
  (bateria).
- `jam with me` sincroniza controle, nunca áudio; nenhum recurso social
  compartilha histórico bruto, só resumos agregados ou estado de sessão.
