<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Roteiro de versões

Mapeia o plano em etapas de [docs/android.md, seção 9](./android.md#9-plano-em-etapas)
para versões entregáveis. O "portão" é o critério que decide quando passar da
versão para a próxima — não uma data-limite.

| Versão | Escopo | Portão | Não entra nesta versão |
|---|---|---|---|
| **1.0** | Modos 1–8 (`ishell`, `player`, `playlist`, `library`, `podcast`, `lyrics`, `monitor`, `stats`), configuração (`C`), temas, visualizador | 4 semanas de uso real como player principal | Identidade de conta, backup de chave, sync celular↔desktop, qualquer recurso social (fastdream, jam, círculo, scrobbling), pareamento, downloader |
| **1.5** | Identidade (chave Ed25519 mestre + chave por dispositivo), backup (frase de recuperação de 24 palavras + export cifrado por senha), modo profile (`0`), sync e streaming celular↔desktop | — | Pareamento com outras contas, fastdream, jam, círculo (temporário ou social), scrobbling descentralizado, BLE |
| **2.0** | Pareamento, fastdream, círculo (`9`) temporário, scrobbling descentralizado | 3 usuários reais usando entre si | jam, BLE, círculo social (persistente) por proximidade |
| **2.5** | jam (`J`), BLE, círculo social por proximidade (persistente) | — | — |
| *Fora de qualquer versão* | — | — | Downloader (ex. yt-dlp) no app principal — ver [docs/adr/0001-distribution.md](./adr/0001-distribution.md) |

## Notas de escopo

- A numeração de modos (1–8) e os tokens `C`/`0`/`9`/`J` seguem a convenção de
  barra `:` do TUI do `ishell` ([docs/android.md, seção 6](./android.md#modos-unidade-de-organização-da-ui)).
  **Gap encontrado**: `docs/android.md` hoje só detalha os modos `ishell`,
  `podcast`, `player`, `playlist`, `lyric` e `library` (mais `jam`, exclusivo do
  Android); não descreve `monitor` nem `stats` como modos — eles aparecem só
  como conceito de "histórico/estatísticas locais" (etapa 5 do plano). Não
  decidi nada sobre isso aqui; ver corpo do PR.
- `social circle` (persistente) é deliberadamente a última peça do protocolo
  social — só entra depois de fastdream, scrobbling e jam já funcionando sobre
  o círculo temporário ([docs/vision.md, seção 4](./vision.md#4-o-que-não-faremos)).
- Áudio nunca é enviado para outra pessoa em nenhuma versão; entre
  dispositivos do próprio usuário, só a partir da 1.5 (sync/streaming). O
  jam sincroniza só controle
  ([docs/adr/0004-audio-sharing.md](./adr/0004-audio-sharing.md)).
- Antes de lançamento público amplo: revisão de LGPD e de propriedade
  intelectual ([docs/adr/0003-yit.md](./adr/0003-yit.md)).
