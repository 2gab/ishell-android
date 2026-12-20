<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# 0005 — Padrões (defaults)

## Contexto

Vários comportamentos do app precisam de um valor padrão explícito desde o
início, por afetarem privacidade, acessibilidade e navegação. Ver
[docs/vision.md, seção 3](../vision.md#3-regras-de-consentimento-e-privacidade)
(privacidade/consentimento) e
[docs/android.md, seção 6](../android.md#modos-unidade-de-organização-da-ui)
(modos/navegação) e seção 8 (visualizador/bateria).

## Decisão

- **Descoberta por proximidade desligada por padrão.**
- **Sem telemetria.**
- **Densidade "comfortable"** (texto 13sp, linhas ≥44dp) como padrão, com
  opção **"compact"**.
- **Tema padrão: `ishell`.**
- **Wallpaper padrão: `cava`**, o visualizador atrás do `player`; nos outros
  modos, fundo `bg` sólido, estilo terminal. Era `none` até o player
  centralizado. O de montanhas (`mountains`) é opção, não padrão — ver
  [docs/design.md §2](../design.md) e §11.
- **Visualizador só processa PCM enquanto está visível na tela** (economia de
  bateria).
- **"Voltar" sempre leva ao modo 1** (`ishell`); a partir dele, "voltar" sai
  do app.
- **Sem backup automático do Android** (`allowBackup="false"`, mais
  `dataExtractionRules` no API 31+ e `fullBackupContent` nas versões
  anteriores, ambos excluindo tudo de cloud-backup e de transferência entre
  aparelhos). Backup é o export cifrado por senha da
  própria conta (1.5, chave Ed25519 — ver `docs/vision.md`), não o mecanismo
  genérico do Android; nenhum ADR próprio ainda, fica para quando a conta
  existir.

## Consequências

- Nenhum recurso social expõe presença ou dado nenhum até o usuário ligar a
  descoberta explicitamente.
- Sem coleta de telemetria, diagnóstico de bugs em campo depende de relatos
  do usuário, não de dados agregados automáticos.
- A densidade "comfortable" como padrão prioriza legibilidade sobre a
  estética "terminal densa" pura; quem quiser mais densidade tem a opção
  "compact".
- Um único ponto de "home" (modo `ishell`) simplifica a navegação por voltar,
  consistente com o `BackHandler` descrito em `docs/android.md`.
- Reinstalar o app ou trocar de aparelho não restaura nada sozinho — sem
  backup automático, o usuário perde o índice da biblioteca (refaz com
  `:rescan`) até a 1.5 trazer o export cifrado próprio.

## Alternativas descartadas

- **Descoberta por proximidade ligada por padrão**: rejeitada por violar o
  princípio de "nada sai do aparelho sem convite aceito explicitamente" já
  decidido em `docs/vision.md` — descoberta não é compartilhamento de dados,
  mas ligá-la por padrão tira do usuário a decisão inicial.
- **Telemetria opt-out (ligada por padrão, usuário desliga)**: rejeitada em
  favor de opt-in nenhum, por ora — o projeto não quer telemetria.
- **Densidade "terminal autêntica" (compacta) como padrão único**: rejeitada
  por prejudicar legibilidade em telas pequenas antes de o usuário escolher
  isso deliberadamente.
