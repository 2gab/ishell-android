<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Roteiro de versões

Mapeia o plano em etapas de [docs/android.md, seção 9](./android.md#9-plano-em-etapas)
para versões entregáveis. O "portão" é o critério que decide quando passar da
versão para a próxima — não uma data-limite.

| Versão | Escopo | Portão | Não entra nesta versão |
|---|---|---|---|
| **1.0** | Modos 1–8 (`ishell`, `player`, `playlist`, `library`, `podcast`, `lyrics`, `monitor`, `stats`), configuração (`C`), temas, visualizador, pastas de nuvem via SAF — [ADR 0006](./adr/0006-remote-sources.md) nível 1 | 4 semanas de uso real como player principal | Identidade de conta, backup de chave, sync celular↔desktop, qualquer recurso social (fastdream, jam, círculo, scrobbling), pareamento, downloader, WebDAV/S3/OpenSubsonic |
| **1.1** | Busca online de letras no [LRCLIB](https://lrclib.net) como quarta fonte do modo `lyrics`, depois das locais (§6.6 do design): opcional, desligada por padrão, enviando só artista/título/álbum/duração, com cache local — revisar contra [ADR 0006](./adr/0006-remote-sources.md) e a regra de sem telemetria antes de implementar | — | Qualquer outra fonte online de letra |
| **1.5** | Identidade (chave Ed25519 mestre + chave por dispositivo), backup (frase de recuperação de 24 palavras + export cifrado por senha), modo profile (`0`), sync e streaming celular↔desktop, WebDAV/S3 e OpenSubsonic — [ADR 0006](./adr/0006-remote-sources.md) | — | Pareamento com outras contas, fastdream, jam, círculo (temporário ou social), scrobbling descentralizado, BLE |
| **2.0** | Pareamento, fastdream, círculo (`9`) temporário, scrobbling descentralizado | 3 usuários reais usando entre si | jam, BLE, círculo social (persistente) por proximidade |
| **2.5** | jam (`J`), BLE, círculo social por proximidade (persistente) | — | — |
| *Fora de qualquer versão* | — | — | Downloader (ex. yt-dlp) no app principal — ver [docs/adr/0001-distribution.md](./adr/0001-distribution.md) |

## Andamento da 1.0

- **Modo `6` `lyrics`: feito** — letras locais (`.lrc` ao lado do áudio,
  `SYLT`/`USLT`/Vorbis/MP4 embutidas), offset por gravação, estilos
  `cursor`/`typewriter` ([docs/design.md, seção 6.6](./design.md#66-lyrics)).
  A busca online (LRCLIB) ficou para a 1.1.

## Notas de escopo

- A numeração de modos (1–8) e os tokens `C`/`0`/`9`/`J` seguem a convenção de
  barra `:` do TUI do `ishell` ([docs/android.md, seção 6](./android.md#modos-unidade-de-organização-da-ui)).
  **Gap resolvido**: `docs/android.md` detalhava só os modos `ishell`,
  `podcast`, `player`, `playlist`, `lyric` e `library` (mais `jam`, exclusivo do
  Android); não descrevia `monitor` nem `stats` como modos — eles apareciam só
  como conceito de "histórico/estatísticas locais" (etapa 5 do plano). O
  design aprovado de ambos como modos de primeira classe está em
  [docs/design.md, seções 6.7 e 6.8](./design.md#67-monitor).
- `social circle` (persistente) é deliberadamente a última peça do protocolo
  social — só entra depois de fastdream, scrobbling e jam já funcionando sobre
  o círculo temporário ([docs/vision.md, seção 4](./vision.md#4-o-que-não-faremos)).
- Áudio nunca é enviado para outra pessoa em nenhuma versão; entre
  dispositivos do próprio usuário, só a partir da 1.5 (sync/streaming). O
  jam sincroniza só controle
  ([docs/adr/0004-audio-sharing.md](./adr/0004-audio-sharing.md)).
- Antes de lançamento público amplo: revisão de LGPD e de propriedade
  intelectual ([docs/adr/0003-yit.md](./adr/0003-yit.md)).
