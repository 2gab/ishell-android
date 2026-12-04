# ishell — núcleo compartilhado (identidade, playlists versionadas, protocolo social)

Complementa [docs/vision.md](./vision.md) (conceitos/produto/privacidade) e substitui,
onde conflitar, a seção 7 anterior de [docs/android.md](./android.md) (relação entre
repositórios) — ver nota no topo daquele documento.

## 0. Onde mora o núcleo compartilhado

**Decisão: um repositório novo, `ishell-core`**, não um crate dentro do `ishell`
existente e não um crate dentro do `ishell-android`. Motivo: o que esta tarefa descreve
(identidade de faixas, playlists como CRDT, contas/chaves, protocolo P2P) não é código
de TUI nem de app Android — é lógica de domínio que os dois consomem igualmente, e seu
ritmo de evolução (protocolo, modelo de dados) é independente do ritmo de UI de qualquer
um dos dois lados. Colocar dentro do `ishell` amarraria o CI/release desse núcleo ao
workspace do termusic fork; colocar dentro do `ishell-android` o deixaria preso ao
Gradle. Um repositório dedicado também deixa claro, sozinho, o que é GPLv3 "novo" (tudo
em `ishell-core`) vs o que continua MIT como já era (quase tudo em `lib`/`playback`/`tui`
do `ishell`, exceto o que já era GPLv3 antes, como `lib/src/podcast/mod.rs`).

Estrutura proposta do workspace `ishell-core`:

```
ishell-core/
├── core/            # lógica pura: identidade, modelo de dados, CRDT de playlist, protocolo — sem FFI
├── core-ffi/         # wrapper uniffi fino sobre core/, só para consumo via cargo-ndk no Android
├── config/            # dado declarativo puro compartilhado (ex. modos.toml — ver android.md §6), não lógica
├── Cargo.toml        # workspace
└── LICENSE           # GPL-3.0-or-later (ver seção 1)
```

`core-ffi` existe separado de `core` para que o desktop (`ishell`) dependa só de `core`
sem herdar `uniffi` como dependência — `uniffi` só importa pro lado Android. `config/`
guarda dado puro (sem lógica, sem FFI) consumido por ambos os lados via parser próprio
— é onde mora, por exemplo, a definição de modos (`ishell`/`player`/`podcast`/`jam`/...)
proposta em [docs/android.md, seção 6](./android.md#modos-unidade-de-organização-da-ui):
painéis+prioridade por modo, lida tanto pelo TUI (Rust, via `serde`+`toml`) quanto pelo
app Android (Kotlin, parser TOML próprio), do mesmo jeito que os temas YAML já são
copiados do `ishell` para o Android hoje — nenhum dos dois precisa de `uniffi` pra ler
configuração estática.

**Migração vs relicenciamento (resposta à regra "não relicencie nada que já existe"):**
mover um arquivo GPLv3 existente do `ishell` (ex. `lib/src/podcast/mod.rs`) para dentro
de `ishell-core` **não é relicenciar** — o arquivo continua GPLv3, só muda de
repositório, e `ishell-core` como um todo já é GPLv3-or-later por decisão explícita desta
tarefa. Já incluir código MIT existente (ex. `lib/src/new_database`) dentro do crate
`core` do `ishell-core` também não precisa relicenciar o arquivo original — ele continua
dizendo MIT no próprio cabeçalho (qualquer um pode extrair só aquele arquivo e usá-lo sob
MIT), mas o **binário combinado** que o `ishell-core` produz, por conter código GPLv3 ao
lado dele, só pode ser distribuído como um todo sob GPLv3 — isso é a mecânica normal de
"licença permissiva dentro de projeto copyleft" (ver seção 1), não uma relicensing do
arquivo. Isso, de qualquer forma, já é a situação atual do `ishell`: o binário `tui`
distribuído hoje já inclui `lib/src/podcast/mod.rs` (GPLv3) ao lado de código MIT sem
nenhuma separação de processo — o binário distribuído já está, na prática, sob os termos
do GPLv3 como um todo, mesmo com o `Cargo.toml` raiz dizendo `license = "MIT"`. Isso é
uma tensão pré-existente do projeto, não algo que este documento está introduzindo ou que
é necessário corrigir aqui — só é importante registrar que a decisão desta tarefa (app
Android GPLv3-or-later) é consistente com o que já acontece no desktop, não uma mudança
de postura.

**Como desktop e Android consomem:** dependência Cargo por git com tag/commit fixo (igual
recomendado no PR #1 para o caso mais simples) — tanto `ishell` (`tui`/`server`) quanto
`ishell-android` (`core-domain-rs`, renomeado conceitualmente para "o que fala com
`ishell-core` via `core-ffi`") apontam para `ishell-core` com
`git = "https://github.com/2gab/ishell-core", rev = "<commit fixo>"`. Nenhum submodule,
nenhuma cópia.

## 1. Compatibilidade de licenças com GPLv3-or-later

Checado via [FSF — license list](https://www.gnu.org/licenses/license-list.html) e
[FSF — GPL FAQ](https://www.gnu.org/licenses/gpl-faq.html) (fontes oficiais da própria
licença, não parecer jurídico):

| Dependência | Função no `ishell-core` | Licença | Compatível com GPL-3.0-or-later? |
|---|---|---|---|
| `ed25519-dalek` | Assinatura de contas/log | BSD-3-Clause | Sim — permissiva, FSF trata como "compatível com a GPL" de forma genérica |
| Loro | CRDT de sequência para playlists | MIT | Sim |
| Automerge (Rust) — alternativa avaliada | CRDT de sequência | MIT | Sim |
| `p2panda-core` | Log assinado append-only + primitivos de transporte | Apache-2.0 OR MIT | Sim — Apache-2.0 é **compatível com GPLv3** segundo a FSF ("This is a free software license, compatible with version 3 of the GNU GPL"), mas **não** com GPLv2 ("not compatible with GPL version 2... patent termination and indemnification provisions") — não é um problema aqui porque a decisão é GPLv3-or-later, nunca GPLv2 |
| `iroh` | Transporte P2P (QUIC, NAT traversal, descoberta por chave) | Apache-2.0 OR MIT | Sim, mesma razão acima |
| `rust-libp2p` (avaliado, não escolhido) | — | MIT | Sim, mas não escolhido por escopo (ver seção 5) |
| Chromaprint (C, via FFI) | Fingerprint de áudio | LGPL-2.1 | Sim — a FSF confirma explicitamente que uma biblioteca LGPL pode ser linkada num programa GPL, com o resultado podendo continuar GPL (LGPL foi desenhada para isso) |
| `chromaprint-next` (port Rust, alternativa) | Fingerprint de áudio sem FFI/NDK | MIT (módulo de resampling: LGPL-2.1-or-later) | Sim, pelos dois motivos acima combinados |
| `uniffi-rs` (só em `core-ffi`) | Bindings Kotlin | MPL-2.0 | Sim, de forma condicional: a FSF confirma que MPL-2.0 permite formar um "Larger Work" com código GPL (seção 3.3 da própria MPL) **a menos que** o autor tenha marcado o código como "Incompatible With Secondary Licenses" — `uniffi-rs` não traz essa marcação, então a combinação é permitida |
| `cargo-ndk` | Ferramenta de build, não entra no binário distribuído | Apache-2.0 OR MIT | N/A — não é uma dependência linkada, é uma ferramenta de build |
| `rusqlite` (já usado no `ishell`) | Acesso SQLite | MIT | Sim |

**Nenhuma dependência avaliada é incompatível com GPL-3.0-or-later.** O único cuidado
real é não usar nenhuma dessas sob GPLv2 isoladamente (por causa do Apache-2.0), o que
não é o caso aqui.

## 2. Estratégia de identidade (ID de faixa)

Camadas, da mais interna para a mais externa:

1. **ID interno estável, e LOCAL (correção importante da tarefa 3)**: ULID gerado na
   primeira vez que **aquele aparelho específico** vê a gravação em qualquer forma
   (arquivo local, import de playlist, scrobble recebido). É a chave primária usada
   *dentro daquele aparelho* — mas **nunca trafega em mensagem nenhuma do protocolo**
   (`scrobble:append`, `jam:state`, `playlist:ops`, ou qualquer outra — seção 6): o
   mesmo ULID não existe no outro lado, porque cada aparelho gera o seu
   independentemente para a mesma gravação — inclusive **entre o desktop e o celular do
   mesmo usuário**, que não compartilham banco local nenhum. O que trafega é a
   **referência de gravação portátil** (ponto 5 abaixo); o ULID é só o resultado local
   de resolver essa referência no próprio aparelho.
2. **Identificadores externos, quando existem**: MusicBrainz Recording ID (MBID) —
   [UUID estável por design, inclusive após merges de entidades](https://musicbrainz.org/doc/MusicBrainz_Identifier);
   ISRC (código da *gravação*, não da composição, obtido de metadados/distribuidora, não
   do MusicBrainz — [MusicBrainz guarda ISRC como atributo, não como identidade primária](https://musicbrainz.org/doc/ISRC));
   AcoustID (não é identidade em si, é o *mecanismo de resolução* para achar o MBID, veja
   abaixo); IDs de origem (ex. YouTube video ID) quando a faixa vem de lá; hash do
   arquivo (dedup de cópias binárias idênticas).
3. **Resolução**: calcular o fingerprint Chromaprint do arquivo localmente (CPU, sem
   rede — viável offline), consultar o endpoint `/v2/lookup` da
   [API pública do AcoustID](https://acoustid.org/webservice) para tentar achar um MBID.
   Essa consulta **exige rede e uma `client key` de aplicação**; a página oficial do
   [webservice do AcoustID](https://acoustid.org/webservice) confirma, na própria
   seção de lookup: "Lookups may include one, and from 1 January 2027 they require
   one. A lookup without one is then refused with error code 21,
   `user_key_required`" — ou seja, a partir de **1º de janeiro de 2027** uma
   `user key` (hoje opcional em lookup) passa a ser obrigatória também em lookup, não
   só em submissão (a [FAQ](https://acoustid.org/faq) menciona a `user key` só para o
   endpoint `submit`, mas é a página do webservice, mais específica e mais recente,
   que documenta essa extensão futura — tratar a doc do webservice como a fonte
   primária aqui, não a FAQ). Rate limit documentado de ~3 req/s por client key, e o
   serviço é **gratuito só para uso não-comercial**. **Não funciona offline** — não há
   dump público de fingerprints para base local. Isso é
   exatamente o que o [MusicBrainz Picard](https://musicbrainz.org/doc/AcoustID) e o
   beets já fazem (fingerprint → lookup AcoustID → combinar score de fingerprint com
   metadados para escolher o melhor MBID). **Requisito de produto (tarefa 4)**: como a
   `user key` passa a ser obrigatória em lookup a partir de 2027 e o rate limit é por
   chave, o app **deve permitir que cada usuário configure sua própria `user key`** do
   AcoustID nas configurações (em vez de embutir uma única chave compartilhada por
   todos os usuários do app, que esgotaria o rate limit rapidinho e colocaria todo
   mundo sob a mesma conta para fins de limite/bloqueio) — a tela de configuração deve
   explicar que isso exige o usuário ter (ou criar) uma conta gratuita no acoustid.org.
4. **Sem match (sem rede, ou sem resultado no AcoustID)**: o ID interno (ULID) já
   resolvido no passo 1 continua sendo a identidade usada — não é "provisório" no sentido
   de precisar ser substituído depois, é a identidade real sempre; o MBID, quando/se
   aparecer depois, é só um identificador externo **anexado** ao registro existente, sem
   trocar o ID interno em nada que já referencia essa gravação (scrobbles antigos, itens
   de playlist antigos continuam válidos). **Nota importante**: pesquisei projetos que já
   fazem "fingerprint → MBID" (Picard, beets) e nenhum formaliza essa estratégia de "ID
   provisório promovido depois" como um padrão próprio — é o fingerprint tratado só como
   *consulta*, nunca como identidade primária. A estratégia de ID interno + MBID anexado
   proposta aqui parece ser original deste projeto, não um padrão estabelecido — tratar
   como decisão de design nossa, não como algo "validado por prior art".

5. **Referência de gravação portátil (o que de fato trafega no protocolo)**: toda
   mensagem que referencia uma gravação — item de playlist no CRDT, scrobble
   compartilhado, estado de jam — carrega uma `RecordingRef`, nunca o `recording_id`
   (ULID) local de quem enviou. `RecordingRef` é, em ordem de preferência: (a) o MBID,
   quando existir (já é globalmente estável — ponto 2); (b) senão, o fingerprint
   Chromaprint comprimido + duração (não o fingerprint "crudo" inteiro, por tamanho de
   mensagem); (c) senão (sem fingerprint possível), metadados normalizados
   (artista+título+álbum, normalizados — minúsculas, sem acentos/pontuação).
   **Algoritmo de resolução de quem recebe** (executado localmente, em cada aparelho,
   de forma independente):
   1. Se a `RecordingRef` tem MBID: procurar um `Recording` local já com esse MBID
      anexado → usar seu `recording_id` local; senão criar um `Recording` novo local
      (novo ULID) com esse MBID anexado — e, se por acaso esse aparelho já tinha um
      `Recording` para o mesmo arquivo sem MBID ainda (resolvido antes só por hash/
      fingerprint locais), é aqui que esse registro existente ganha o MBID anexado
      (mesma lógica de "anexar, nunca substituir" do ponto 4).
   2. Senão, se a `RecordingRef` tem fingerprint+duração: comparar contra os
      fingerprints de todos os `Recording`s locais por **distância de Hamming**
      normalizada num score de similaridade 0..1 (o mesmo algoritmo que o Chromaprint/
      AcoustID usam para decidir se dois fingerprints são "a mesma música" mesmo vindos
      de fontes diferentes — confirmado em implementações de terceiros como
      [Chromaprint::Fingerprint#compare](https://www.rubydoc.info/gems/chromaprint/0.0.2/Chromaprint/Fingerprint:compare);
      **não confirmado** como spec oficial do próprio acoustid.org, que não documenta
      o algoritmo de comparação publicamente — tratar como o melhor dado disponível,
      não como garantia), com duração dentro de uma pequena tolerância (ex. ±2s, a
      calibrar). Acima de um limiar de similaridade, usar o `Recording` local
      encontrado; senão, criar um `Recording` novo local (fingerprint+duração anexados,
      sem arquivo local ainda — um registro "fantasma", útil até o usuário eventualmente
      possuir um arquivo que bata com ele).
   3. Senão (só metadados normalizados): comparar por igualdade/similaridade textual
      contra `Recording`s locais existentes (confiança mais baixa); senão criar um
      `Recording` novo local só com esses metadados.
   Isso funciona igual entre dois usuários diferentes (scrobbling descentralizado, jam)
   e entre dois aparelhos do mesmo usuário (ex. sincronizar uma playlist do desktop pro
   celular) — não existe um caminho especial "mesma conta, então pode usar o ULID
   direto"; a resolução por `RecordingRef` é sempre a mesma, em todo lugar.

**Chromaprint no Android**: a biblioteca C oficial é [LGPL-2.1](https://github.com/acoustid/chromaprint/blob/master/LICENSE.md)
(compatível com GPLv3 por linkagem, seção 1), mas **não tem suporte oficial a
Android/NDK**. Existe um port **pure-Rust** —
[chromaprint-next](https://github.com/attilagyorffy/chromaprint-next) (MIT, exceto
módulo de resampling LGPL-2.1-or-later) — que evita FFI com C/NDK inteiramente.
**Correção da tarefa 4 — duas medições, versões diferentes, sem escolher uma**: a
versão **0.1.0** publicada no crates.io
([docs.rs/crate/chromaprint-next/0.1.0](https://docs.rs/crate/chromaprint-next/0.1.0))
traz o README daquele momento, que diz textualmente: "Faster than C — outperforms the
C reference library by ~4% (269 vs 258 Melem/s at 120s), even though the C version
uses Apple's hardware-optimised Accelerate/vDSP for FFT." O README **atual do
repositório** (`main`, mais novo que a 0.1.0 publicada, portanto não necessariamente já
refletido em nenhuma versão publicada ainda —
[raw.githubusercontent.com/attilagyorffy/chromaprint-next/main/README.md](https://raw.githubusercontent.com/attilagyorffy/chromaprint-next/main/README.md))
diz "About 2x faster than C" como resumo, com uma tabela de *speedup* contra a lib C de
referência v1.6.2 que varia com a duração do áudio: 4.1x em 2s, 2.9x em 10s, 2.1x em
30s, 2.0x em 60s, **1.9x em 120s** (120s de áudio em 9,0ms contra 17,4ms da lib C, 589
vs 304 Melem/s). As duas afirmações são reais, cada uma correta para a versão/momento
em que foi publicada — não é uma inconsistência a resolver escolhendo uma, é o projeto
tendo melhorado o desempenho entre a 0.1.0 e o `main` atual (note também que os
Melem/s absolutos mudaram — 269/258 na 0.1.0 vs 589/304 no `main` —, sugerindo mudança
de metodologia de benchmark ou hardware entre as duas medições, não só otimização de
código). Isso reforça, mais do que resolve, a necessidade do spike da seção 7: medir
a versão que o `ishell-core` vai realmente fixar, não confiar em nenhum README. Destaco,
de qualquer forma, o ponto que o próprio projeto trata como mais importante em ambas as
versões: ele declara e testa **saída bit-idêntica** à implementação C de referência
"across all five algorithm variants" — é essa garantia, não a velocidade, que mais
importa aqui (interoperabilidade com qualquer sistema, incluindo o próprio AcoustID,
que usa a lib C original). **Recomendo esse port** por evitar FFI/toolchain C
duplicado — mas marco como **não confirmado em produção** (projeto novo; precisa de
validação própria via o spike descrito na seção 7).

**Podcasts**: identidade de episódio = `podcast:guid` (feed) + `guid` (item), não ULID
próprio — o `podcast:guid` já é um
[UUIDv5 gerado a partir da URL do feed RSS (esquema/barras finais removidos) com um
namespace fixo (`ead4c236-bf58-58c6-a2c6-a6b28d128cb6`), conforme a spec oficial do
Podcasting 2.0](https://github.com/Podcastindex-org/podcast-namespace/blob/main/docs/tags/guid.md).
O `guid` de item RSS é estável só *dentro* daquele feed — por isso o par completo é
necessário para unicidade global. Diferente de gravações musicais, o par
`podcast:guid`+`guid` **já é, por construção, uma referência portátil** — qualquer
aparelho que o calcule a partir da mesma URL de feed chega ao mesmo valor
determinístico, sem precisar de nenhum algoritmo de resolução por similaridade.

**Compatibilidade com ListenBrainz**: o
[formato de "listen" documentado](https://listenbrainz.readthedocs.io/en/latest/users/json.html)
usa `track_metadata` (artista/faixa/álbum) + bloco `additional_info` aceitando
`recording_mbid` e outros MBIDs, com `listened_at` (timestamp Unix). O modelo de scrobble
do ishell (seção 3) é compatível por construção — qualquer scrobble que tenha um MBID
resolvido pode ser traduzido para esse formato sem perda, útil se algum dia quisermos
export/import com o ListenBrainz, mesmo não sendo esse o transporte do scrobbling
descentralizado do ishell (que é P2P, não contra o servidor do ListenBrainz).

## 3. Modelo de dados

- **Account (conta)**: par de chaves Ed25519; `account_id` = chave pública; nome de
  exibição e "criado em" são **autodeclarados**, nunca verificados por ninguém (não há
  autoridade central) — a UI precisa deixar isso visível (vision.md, regra 5).
- **Recording (gravação)**: `id` (ULID interno), `fingerprint` (opcional),
  `acoustid`/`mbid`/`isrc` (opcionais, anexados quando resolvidos), `external_ids`
  (ex. YouTube video ID), metadados em cache (título/artista/álbum) para exibição.
- **File (arquivo local)**: `path`, `recording_id` (FK), `hash` (dedup), formato/codec,
  duração — isto já existe hoje na forma de `Track`/banco local do ishell; o ponto novo
  é a referência obrigatória a um `Recording.id` em vez de o arquivo ser a identidade.
- **Feed/Episode (podcast)**: `podcast_guid` (UUIDv5, acima), `feed_url`, `item_guid`,
  `enclosure_url`, `published_at`.
- **Play/Scrobble**: duas representações, não uma — **local**: `{recording_id (ULID),
  started_at, duration_played, device_id}`, usada para consultas/agregação no próprio
  aparelho; **de rede** (o que é de fato assinado, encadeado e trocado com outros
  aparelhos/contas): `{recording_ref (RecordingRef, seção 2, ponto 5) ou (podcast_guid,
  item_guid), started_at, duration_played, header: {seq_num, backlink, timestamp,
  public_key, signature}}` — `header` segue o formato de operação do `p2panda-core`
  (seção 5): `seq_num` é o número de sequência da entrada na conta, `backlink` referencia
  o hash da entrada anterior da mesma conta (não "Bamboo", como eu tinha escrito antes —
  Bamboo era do antigo `p2panda-rs`; o `p2panda-core` atual usa essa struct `Header`
  diretamente). Quem recebe uma entrada de rede resolve o `recording_ref` para o próprio
  `recording_id` local (algoritmo da seção 2) antes de guardar a representação local;
  agregação de estatísticas (ex. "mais ouvida no ano") é sempre feita sobre a
  representação local, por conta.
- **Playlist e versões**: documento CRDT (Loro, seção 4) contendo a lista ordenada de
  **`RecordingRef`s** (seção 2, ponto 5) — não `recording_id`s locais, pela mesma razão
  do scrobble: o item precisa fazer sentido pra quem recebe a playlist, que tem seu
  próprio ULID local, diferente do de quem criou o item. Cada aparelho resolve cada
  `RecordingRef` da playlist para seu `Recording` local só na hora de exibir/tocar, sem
  nunca escrever esse ULID de volta no documento CRDT compartilhado. Metadados do
  documento (título); "versões" são os checkpoints/commits do próprio histórico do
  CRDT; "fork" cria um novo `playlist_id` com um ponteiro `forked_from` (playlist de
  origem + commit de origem), preservando proveniência para `:log`/`:diff`.
- **Circle (círculo)**: por conta, lista de `{peer_account_id, joined_at, expires_at (ou
  null se fixado), pinned: bool}` — `expires_at` null só quando `pinned = true`
  (vision.md, regra 3).
- **Jam session**: `{session_id, host_account_id, participants: [account_id],
  policy: host_controls | suggest | anyone_controls (seção 7 — decisão da tarefa 3),
  state: {recording_ref (RecordingRef, não recording_id — é transmitido em
  `jam:state`), position_ms, playing, updated_at}, clock_offsets:
  {account_id: offset_ms}}`. Cada participante resolve `recording_ref` para seu
  `Recording` local antes de tocar; um participante sem correspondência local fica em
  estado `waiting` (seção 6/7).

## 4. Playlists como git: CRDT de sequência

**Decisão recomendada: [Loro](https://loro.dev/)** (MIT,
[github.com/loro-dev](https://github.com/loro-dev/loro)), não Automerge. Motivo: Loro
tem um tipo de dado dedicado **`MovableList`** (lista ordenada com suporte nativo a
*mover* itens, não só inserir/remover — relevante para reordenar uma playlist) e já
nasce com a metáfora que este projeto quer: suporte explícito a
["Git-like history"](https://loro.dev/), "time travel" entre versões antigas, e
undo/redo local por autor — inclusive uma demo oficial importando um repositório git
real preservando o DAG de commits. [Automerge](https://github.com/automerge/automerge-rs)
(também MIT, também com implementação Rust nativa via o crate `automerge`) é mais maduro
como CRDT JSON genérico, mas não tem esse foco em histórico/branching — ficaria por nossa
conta reconstruir a metáfora de git por cima. **Risco a registrar**: Loro atingiu 1.0
"recentemente" segundo o próprio projeto — maturidade real em produção é menor que a do
Automerge; tratar como decisão reversível até um spike confirmar que o `MovableList` e o
histórico se comportam bem no caso de uso de playlist.

**CRDT vs merge 3-way "com conflito":** um CRDT de sequência resolve merges
*automaticamente* (comutativo/associativo/idempotente — o resultado não depende da ordem
de chegada das operações), sem nunca mostrar um "conflito" ao usuário — ao custo de que
duas inserções concorrentes na mesma posição intercalam numa ordem determinística, não
necessariamente a que qualquer um dos dois esperava. Merge 3-way estilo git localiza o
ancestral comum e **sinaliza** conflito quando as duas pontas tocam o mesmo trecho,
exigindo decisão manual. Não existe prior art de "git para playlist" usando CRDT — o que
existe hoje reaproveita git/GitHub literal como motor (ex.
[Setlist](https://github.com/ulysses822/setlist),
["My Spotify playlist takes pull requests"](https://dev.to/keito118/my-spotify-playlist-takes-pull-requests-324h),
[playlist-versioning](https://github.com/dbeley/playlist-versioning)) — nenhum é P2P nem
usa CRDT de fato. Isso significa que a abordagem do ishell (CRDT de sequência) é
tecnicamente nova neste nicho específico, não um padrão validado por terceiros.

**Comandos `:` propostos:**

| Comando | Significado | Mapeamento técnico |
|---|---|---|
| `:log [playlist]` | Histórico de operações da playlist | Percorre o log de commits/checkpoints do documento Loro |
| `:diff <a> <b>` | Diferença entre duas versões/forks | Diff estrutural entre dois estados do `MovableList` |
| `:merge <playlist>` | Traz e aplica as operações de outra cópia/fork | Merge CRDT automático (sempre convergente); se o resultado produzir uma intercalação "surpreendente" na mesma posição, mostrar um resumo pós-merge (não um prompt de conflito, que o CRDT não produz) |
| `:fork <playlist> [nome]` | Cria uma cópia independente com histórico próprio a partir de um ponto | Novo `playlist_id` + novo `actor_id` Loro, com `forked_from` apontando para o snapshot de origem |
| `:fetch <conta> <playlist>` | Busca a playlist de outro usuário do círculo | Pede ao peer (via transporte, seção 5) o log de operações daquela playlist; cada item vem como `RecordingRef` (seção 2, ponto 5) e é resolvido para o `Recording` local na recepção; só funciona se o peer estiver no círculo (vision.md) |

**Camada de integridade por cima do CRDT**: cada operação do CRDT é serializada, tem seu
hash encadeado com a operação anterior do mesmo autor (formato de operação do
`p2panda-core` — `Header` com `seq_num`/`backlink`, não "Bamboo" como eu tinha escrito
antes; ver correção na seção 5) e é assinada com a chave Ed25519 da conta. Isso não
conflita com o CRDT — são camadas
complementares: **o log garante integridade e autoria** (não é possível reescrever ou
reordenar sem quebrar a cadeia/assinatura), **o CRDT resolve como combinar** entradas de
autores diferentes num estado final consistente. Prior art direto dessa combinação:
[@localfirst/crdx](https://www.npmjs.com/package/@localfirst/crdx) já implementa
"cada link assinado/encriptado pelo autor, incluindo hash dos links-pai" sobre um
container de estado CRDT; o princípio estrutural de log público verificável por
hash-chain também tem precedente consolidado em
[Certificate Transparency](https://cacm.acm.org/practice/certificate-transparency/)
(árvore de Merkle com provas de inclusão/consistência).

## 5. Transporte e descoberta P2P

**Decisão recomendada: [iroh](https://github.com/n0-computer/iroh)** (Apache-2.0 OR MIT,
ativamente mantido) para a conexão ponto-a-ponto propriamente dita — conecta por chave
pública em vez de endereço IP, com NAT traversal via extensão QUIC que o próprio projeto
diz cobrir ~90% dos ambientes de rede, caindo para um relay (`iroh-relay`) quando o
caminho direto não é viável. É Rust puro, então viável via `cargo-ndk` como qualquer
outro crate — **não confirmado** um exemplo oficial de app Android usando iroh
especificamente; tratar como parte do spike de etapa.

**Para o formato do log assinado (scrobbles, operações de playlist):
[p2panda-core](https://crates.io/crates/p2panda-core)** (Apache-2.0 OR MIT), confirmado
via [docs.rs/p2panda-core](https://docs.rs/p2panda-core/latest/p2panda_core/) — **correção
da tarefa 3**: o formato atual **não** é "Bamboo" (isso era do antigo `p2panda-rs`); o
`p2panda-core` de hoje usa uma struct `Header` com `seq_num` (número de sequência, começa
em 0), `backlink` (hash da entrada anterior do mesmo autor, `None` na primeira), `timestamp`
(Unix), `public_key` (do autor) e `signature` (Ed25519 sobre header+body, `None` antes de
assinar) — `Operation` combina `Header`+`Body`. O hash usado internamente é BLAKE3. O
crate também expõe um módulo `cbor` para codificar/decodificar nesse formato — por isso a
recomendação de schema do protocolo v1 (seção 6/7) é CBOR, alinhado a essa escolha, em vez
de inventar outro encoding.

**Decisão (tarefa 3): `p2panda-core` como dependência direta**, mas **escondida atrás de
um trait/interface próprio do `ishell-core`** (ex. um trait `SignedLog` com métodos
`append`/`verify`/`backlink_of`, implementado hoje chamando `p2panda-core` por baixo) e
com a **versão do `p2panda-core` fixada** no `Cargo.toml` (não uma faixa de versão
aberta) — isso significa que trocar a implementação por outra no futuro (ou por um log
próprio) fica contido na implementação do trait, sem vazar `p2panda_core::Header` para o
resto do `ishell-core`/`ishell-android`.

**Rejeitado**: [rust-libp2p](https://github.com/libp2p/rust-libp2p) (MIT, maduro,
usado por IPFS/Ethereum) — tem mDNS próprio e é tecnicamente viável, mas é um stack
desenhado para DHTs públicas massivas, com muito mais superfície (vários transportes,
protocolos de roteamento) do que o necessário aqui, que é conexão direta entre poucos
pares já convidados/conhecidos.

**Descoberta, em camadas (conforme já proposto no PR #1):**

1. **QR code**: pareamento inicial explícito, sem nenhuma dependência de rede/rádio —
   cada conta expõe sua chave pública (+ endereço de conexão iroh) num QR; a outra
   escaneia. Não tem restrição de plataforma relevante.
2. **mDNS (rede local)**: no Android, a API é `NsdManager`
   ([referência oficial](https://developer.android.com/reference/android/net/nsd/NsdManager)),
   historicamente exigindo a permissão `CHANGE_WIFI_MULTICAST_STATE`. **Achado crítico**:
   a partir do **Android 17 (API 37)**, uma nova permissão de runtime
   `ACCESS_LOCAL_NETWORK` passa a ser **obrigatória** para qualquer acesso à rede local
   (incluindo mDNS/`NsdManager`) para apps que visam essa API —
   [doc oficial](https://developer.android.com/privacy-and-security/local-network-permission).
   Isso precisa entrar no plano de plataforma do `ishell-android` como constraint, não só
   como detalhe de implementação.
3. **BLE**: por último, por ser o mais caro em bateria e mais delicado em privacidade.
   No Android 12+ (API 31+), exige as permissões de runtime `BLUETOOTH_SCAN` (procurar) e
   `BLUETOOTH_ADVERTISE` (ficar descobrível); para não acoplar `BLUETOOTH_SCAN` à
   permissão de localização, usar `android:usesPermissionFlags="neverForLocation"` quando
   o app não deriva localização física do resultado do scan — com a ressalva oficial de
   que isso filtra alguns beacons do resultado
   ([doc oficial](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)).
   Identificadores MAC rotativos em BLE advertising são responsabilidade do stack
   Bluetooth do SO/chipset, não do app — **não confirmado** nenhuma orientação oficial
   adicional além do comportamento padrão da pilha.

## 6. Esboço de protocolo

Mensagens como envelopes assinados:
`{type, protocol_version, sender_account_id, payload, timestamp, signature}`.
`protocol_version` permite evolução — mensagens de tipo/versão desconhecida devem ser
ignoradas silenciosamente pelo lado que não entende, nunca travar a conexão. **Encoding
decidido (tarefa 3, etapa 7 do plano): CBOR**, alinhado ao módulo `cbor` que o próprio
`p2panda-core` já expõe (seção 5) — em vez de inventar/adotar um encoding diferente
(ex. JSON ou protobuf) para a parte que não vem de lá.

Tipos de mensagem propostos (nomes provisórios, não é decisão final de wire format):

- `invite:fastdream`, `invite:jam`, `invite:circle` — convites; sempre respondidos com
  `accept` ou `decline`, nunca implícitos.
- `fastdream:summary` — payload só com os agregados já calculados, acompanhado do escopo
  declarado (o que está incluído), enviado só depois do `accept`.
- `jam:state` — broadcast do estado atual (`recording_ref` — seção 2, ponto 5, nunca o
  `recording_id` local de quem envia —, posição, play/pause), enviado no início da
  sessão e a cada mudança relevante (não um stream contínuo).
- `jam:clock_sync` — ping/pong com timestamps para estimar o offset de relógio entre
  pares (estilo NTP peer-to-peer — técnica genérica descrita em
  [Game Networking (2): Time, Tick, Clock Synchronisation](https://daposto.medium.com/game-networking-2-time-tick-clock-synchronisation-9a0e76101fe5);
  **não confirmado** um protocolo-padrão único e citável tipo RFC para o caso P2P puro
  sem servidor).
- `jam:suggest` — um participante não-anfitrião sugere a próxima faixa (política padrão,
  seção 7 — decisão da tarefa 3); `jam:policy_change` — o anfitrião libera o controle da
  fila para todos os participantes (ou reassume).
- `jam:participant_state` — um participante reporta seu próprio estado em relação à
  faixa atual: `playing`, ou `waiting` quando não tem a faixa localmente — nesse caso o
  payload inclui uma oferta de origem (de onde ele configurou baixar), e a fila mostra
  quem está em `waiting`; só o anfitrião pode decidir pular a faixa para todo mundo
  (decisão da tarefa 3 — nunca transmitir o áudio em si, mesmo para "resolver" um
  participante em `waiting`).
- `scrobble:append` — uma entrada nova do log de scrobbles de quem envia (seção 3,
  representação "de rede", com `recording_ref` e `header` do `p2panda-core`), para quem
  estiver no círculo e tiver aceitado trocar scrobbles.
- `playlist:ops` / `playlist:fetch` — troca de operações CRDT de uma playlist (resposta
  ao comando `:fetch`), itens como `RecordingRef`.
- `circle:ping` — presença/renovação de TTL enquanto dois peers estão em alcance; cada
  `circle:ping` recebido de um peer já no círculo renova o TTL daquela entrada para
  **24h a partir do momento do ping** (decisão da tarefa 3, seção 3 — TTL padrão de 24h,
  renovado a cada novo encontro, configurável pelo usuário).

**Por que jam sincroniza controle, não áudio** (reafirmando vision.md): a
[documentação oficial do Android sobre latência de áudio](https://developer.android.com/ndk/guides/audio/audio-latency)
só garante um piso (round-trip ≤20ms para `audio.pro`, saída contínua ≤45ms para
`audio.low_latency`) e deixa explícito que a latência real varia muito por aparelho/build
e não é descobrível em runtime — ou seja, não há garantia de sincronismo fino de verdade
entre dois Androids quaisquer, ainda mais com fones **Bluetooth A2DP**, cuja latência
típica fica em torno de ~150-200ms com o codec padrão SBC, caindo para ~40ms só com
aptX Low Latency ou LE Audio (fontes técnicas, não a especificação oficial da Bluetooth
SIG —
[TREBLAB](https://treblab.com/blogs/news/what-is-bluetooth-audio-delay),
[Silicon Labs](https://community.silabs.com/s/article/audio-latency-with-bluetooth-technology);
**não confirmado** o número canônico da SIG). Sincronizar só o *controle* (o quê, onde,
tocando/pausado) e deixar cada aparelho tocar localmente é o padrão real do único
projeto comparável encontrado,
[listentogether-app](https://github.com/jofr/listentogether-app) ("only the playback
state is synchronized between clients and not the actual audio file itself") — e evita
de raiz a questão de direitos autorais de retransmitir o sinal de áudio de uma faixa de
terceiro para o aparelho de outra pessoa (análise geral, não parecer jurídico — a
distinção técnica costuma aparecer em discussões de "format/space shifting" da sua
própria cópia vs. comunicação para terceiros, mas nenhuma fonte encontrada trata
especificamente do cenário "dois amigos, Bluetooth, mesma faixa que ambos já possuem" —
ver [Format Shifting](https://clearance-guide.com/blog/format-shifting/)).

## 7. Decisões vs perguntas em aberto

**Decisões tomadas na tarefa 2:**
- Licença: `ishell-core` inteiro GPL-3.0-or-later; nada existente no `ishell` é
  relicenciado.
- Repositório dedicado `ishell-core`, consumido por `ishell` e `ishell-android` via git
  + rev fixo.
- CRDT de sequência (Loro) em vez de merge 3-way manual; Automerge como plano B.
- Transporte P2P: iroh para conexão.
- Identidade: ULID interno sempre presente (e, correção da tarefa 3, sempre **local** —
  seção 2); MBID/ISRC/AcoustID anexados quando resolvidos, nunca substituindo o ID
  interno.
- Jam sincroniza controle, nunca áudio.

**Decisões tomadas na tarefa 3 (respondem as perguntas em aberto da tarefa 2):**
1. **`p2panda-core` como dependência direta** do log de scrobbles/operações de playlist,
   escondida atrás de um trait próprio do `ishell-core` (ex. `SignedLog`), com a versão
   do `p2panda-core` fixada — ver seção 5.
2. **Spike de maturidade do Loro é obrigatório**, imediatamente antes da etapa de
   playlists versionadas do plano (android.md, etapa 6): avaliar bindings uniffi/Android,
   impacto no tamanho do `.so`, e estabilidade do formato salvo entre versões da lib
   (dado que isso persiste dados reais do usuário). Automerge continua como plano B se
   reprovar.
3. **Em `jam with me`, o anfitrião controla a fila por padrão**; participantes
   não-anfitriões podem **sugerir** a próxima faixa (`:jam suggest`, mensagem
   `jam:suggest` — seção 6); o anfitrião pode **liberar o controle para todos**
   (`jam:policy_change`) e reassumir depois.
4. **Participante sem a faixa localmente**: fica em estado `waiting` nessa faixa
   (mensagem `jam:participant_state`), a fila mostra quem está em `waiting`, e esse
   participante recebe a oferta de baixar pela fonte que ele mesmo configurou. Pular a
   faixa para todo mundo é uma opção exclusiva do anfitrião. **Nunca transmitir o áudio
   em si** para "resolver" isso — mesmo princípio da seção 6.
5. **Schema do protocolo v1: CBOR**, alinhado ao módulo `cbor` que o `p2panda-core` já
   expõe (seção 5) — decidido na etapa de chaves + pareamento por QR do plano
   (android.md, etapa 7), não antes (só ali o schema completo dos envelopes de mensagem
   passa a ser necessário de verdade).
6. **Chromaprint**: usar o port Rust `chromaprint-next`, mas com um **spike obrigatório
   na etapa de identidade do plano** (android.md, etapa 4) comparando a saída dele com a
   do `fpcalc` oficial (lib C) nos mesmos arquivos de teste, validando a promessa de
   saída bit-idêntica antes de depender dele de verdade.

**Correções estruturais aplicadas na tarefa 3** (não eram perguntas em aberto, eram
erros a corrigir — ver seções 2, 3, 5 e 6 revisadas): o ULID é sempre local e nunca
trafega; toda mensagem/CRDT usa a `RecordingRef` portátil; o formato de log do
`p2panda-core` é `Header`/`seq_num`/`backlink`, não "Bamboo"; eventos assíncronos
Rust→Kotlin (convites, estado de jam, presença no círculo) usam *callback
interfaces*/*foreign traits* do uniffi, não polling nem só request/response — ver seção
8 (nova) para a verificação dessa última correção.

**Perguntas em aberto remanescentes:**
1. A estratégia exata de guarda da chave Ed25519 no Android (software + wrap por AES do
   Keystore, dado que Ed25519 nativo do Keystore só chega no Android 13 — seção 8) está
   descrita como abordagem recomendada, mas ainda não validada num spike real; fica como
   critério de pronto da etapa 5 do plano (android.md), não uma decisão encerrada.
2. Se o crypto provider de TLS (seção 9) acabar sendo `ring` em vez do padrão
   `aws-lc-rs`, isso exige configurar manualmente o `ClientConfig` do `rustls` por baixo
   do `reqwest` (via `rustls-no-provider` + `use_preconfigured_tls`) — não é um simples
   flag de feature; o esforço exato disso só fica claro no spike da etapa 1b.

## 8. Verificação das correções estruturais (tarefa 3)

**Eventos Rust→Kotlin via callback interfaces/foreign traits do uniffi**: confirmado na
própria doc oficial — [Foreign traits — The UniFFI user guide](https://mozilla.github.io/uniffi-rs/latest/foreign_traits.html):
"UniFFI traits can be implemented by foreign code. This means traits implemented in
Python/Swift/Kotlin/Ruby, etc. can provide Rust code with capabilities not easily
implemented in Rust". Na prática: uma trait Rust (ex. `SocialEventSink` com métodos
`on_invite_received`/`on_jam_state_changed`/`on_circle_ping`) é implementada em Kotlin e
passada para o `ishell-core` uma vez, na inicialização; o Rust guarda essa implementação
(como um `Arc<dyn SocialEventSink>`) e chama seus métodos **a qualquer momento**,
inclusive de dentro de uma task assíncrona reagindo a uma mensagem de rede recebida pelo
`iroh` — não é preciso o Kotlin ter originado a chamada antes, e não é polling. É
diferente de um stream/`Flow` nativo (que o uniffi de fato não tem, confirmado na
tarefa 2) — o lado Kotlin recebe uma chamada de método por evento, não um fluxo
contínuo — mas resolve exatamente o problema de "como notificar o Kotlin de algo que
aconteceu dentro do Rust sem ele perguntar primeiro". Limitação documentada: referências
em parâmetros de métodos de foreign trait não são suportadas (tudo por valor) e métodos
devem retornar `Result` com um tipo de erro compatível, para lidar com falhas do lado
estrangeiro — relevante para o desenho da interface, não um bloqueio.

**Android Keystore e Ed25519**: confirmado via fonte oficial AOSP —
[Hardware-backed Keystore | Android Open Source Project](https://source.android.com/docs/security/features/keystore):
"Android 13 added v2 of the KeyMint HAL, which adds support for Curve25519 for both
signing and key agreement" — ou seja, só a partir da API 33 o Android Keystore passa a
suportar Ed25519/X25519 nativamente (gerado e usado dentro do hardware/TEE). A própria
página de referência de
[`KeyProperties`](https://developer.android.com/reference/android/security/keystore/KeyProperties)
não lista nenhuma constante `KEY_ALGORITHM_ED25519`/`KEY_ALGORITHM_XDH` até a versão
atual da doc — **não confirmado** exatamente como a API Java expõe esse algoritmo (pode
ser via nome de algoritmo JCA direto em vez de uma constante dedicada); o fato
confirmado com certeza, pela doc oficial da AOSP, é a adição de suporte a Curve25519 no
HAL a partir do Android 13.

Como o `minSdk` proposto é **26** (seção 9 do android.md), a conta Ed25519 (seção 3)
precisa funcionar também nas versões 26-32, onde o Keystore não guarda esse tipo de
chave. **Estratégia recomendada** (padrão geral de proteção de segredos no Android, não
uma receita oficial específica para Ed25519 — marcar como "não confirmado" como
orientação dedicada do Google para este algoritmo): gerar o par de chaves Ed25519 em
software, do lado Rust (`ed25519-dalek`), e guardar a chave privada **encriptada** por
uma chave AES-GCM gerada e nunca exportada do Android Keystore (`KeyProperties.KEY_ALGORITHM_AES`,
suportado desde a API 23 — bem abaixo do `minSdk` proposto); o blob encriptado fica em
armazenamento privado do app (não no Keystore, que só guarda a chave AES de embrulho).
Em API 33+, uma evolução futura (não obrigatória para o MVP) seria migrar para uma
chave Ed25519 nativa do Keystore, ganhando proteção de hardware/TEE direta — tratado
como melhoria posterior, não como requisito da etapa 5 do plano. Esta estratégia
continua sendo uma pergunta em aberto (item 1 acima) até validada num spike real.

## 9. TLS: crypto provider do `rustls`

Confirmado: a partir do **reqwest 0.13.0**, a feature `rustls` passa a selecionar o
provider **`aws-lc-rs`** por padrão — não `ring` como em versões anteriores (ex.
["reqwest v0.13.0-rc.1" — discussão oficial do projeto](https://github.com/seanmonstar/reqwest/discussions/2906):
"In reqwest 0.13, the rustls feature selects the aws-lc-rs crypto provider"). Esse é
exatamente o par que falhou no Termux: o comentário do próprio ishell em
`lib/Cargo.toml:65-67` explica que "reqwest's default TLS backend (rustls + aws-lc-rs)
needs to compile aws-lc-sys's C/assembly, whose build script auto-detects an
Android-NDK-style layout that Termux's own (non-NDK) clang doesn't follow" — ou seja, o
problema não é "Android" em geral, é especificamente o clang **não-NDK** do Termux não
seguir o layout que o script de build do `aws-lc-sys` espera. Isso é uma pista forte
(não uma garantia) de que, compilando para o NDK real via `cargo-ndk` — que *é* um
toolchain no layout que esse script procura — `aws-lc-rs` pode simplesmente funcionar
sem precisar trocar de provider.

**Decisão/critério de pronto (etapa 1b do plano, android.md)**: provar uma das duas
alternativas compilando limpo contra o NDK real antes de escolher por padrão:
1. **Preferência inicial**: `aws-lc-rs` (o padrão do `reqwest` 0.13+) compilando direto
   contra o NDK via `cargo-ndk`, sem workaround. Se funcionar, não há motivo pra trocar
   de provider — mantém o caminho padrão do ecossistema.
2. **Alternativa, se (1) falhar**: usar o feature `rustls-no-provider` do `reqwest` +
   depender diretamente do `rustls` com o provider `ring` (build em C puro via `cc`, sem
   CMake, sem a detecção de layout NDK que quebra no Termux), instalando esse
   `CryptoProvider` manualmente como padrão do processo antes de qualquer chamada HTTP.
   Isso não é um simples flag de feature — exige código de inicialização explícito (ver
   pergunta em aberto 2 acima).

Fontes: [reqwest v0.13.0-rc.1 — discussão oficial](https://github.com/seanmonstar/reqwest/discussions/2906);
[reqwest#3068 — feat: add rustls Ring provider feature](https://github.com/seanmonstar/reqwest/pull/3068);
comentário do próprio `ishell` em `lib/Cargo.toml:65-67`, `playback/Cargo.toml:57-62`,
`tui/Cargo.toml:71-73`.
