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
├── Cargo.toml        # workspace
└── LICENSE           # GPL-3.0-or-later (ver seção 1)
```

`core-ffi` existe separado de `core` para que o desktop (`ishell`) dependa só de `core`
sem herdar `uniffi` como dependência — `uniffi` só importa pro lado Android.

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
distribuído hoje já ininclui `lib/src/podcast/mod.rs` (GPLv3) ao lado de código MIT sem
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

1. **ID interno estável**: ULID gerado na primeira vez que o ishell vê aquela gravação
   em qualquer forma (arquivo local, import de playlist, scrobble recebido). É a chave
   primária usada em todo o resto do modelo de dados — scrobbles, itens de playlist,
   jam — nunca o caminho de arquivo nem o MBID diretamente, porque ambos podem mudar ou
   nem existir ainda.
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
   Essa consulta **exige rede e uma `client key` de aplicação**; a partir de
   **1º de janeiro de 2027** também vai exigir uma `user key` em todo lookup (hoje
   opcional para lookup, sempre obrigatória para submissão); rate limit documentado de
   ~3 req/s por client key, e o serviço é **gratuito só para uso não-comercial**. **Não
   funciona offline** — não há dump público de fingerprints para base local. Isso é
   exatamente o que o [MusicBrainz Picard](https://musicbrainz.org/doc/AcoustID) e o
   beets já fazem (fingerprint → lookup AcoustID → combinar score de fingerprint com
   metadados para escolher o melhor MBID).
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

**Chromaprint no Android**: a biblioteca C oficial é [LGPL-2.1](https://github.com/acoustid/chromaprint/blob/master/LICENSE.md)
(compatível com GPLv3 por linkagem, seção 1), mas **não tem suporte oficial a
Android/NDK**. Existe um port **pure-Rust** —
[chromaprint-next](https://github.com/attilagyorffy/chromaprint-next) (MIT, exceto
módulo de resampling LGPL-2.1-or-later) — que evita FFI com C/NDK inteiramente e é
descrito pelo próprio projeto como ~2x mais rápido que a referência em C nos benchmarks
deles. **Recomendo esse port** especificamente por evitar FFI/toolchain C duplicado num
app que já é majoritariamente Kotlin+Rust puro — mas marco como **não confirmado em
produção** (é um projeto relativamente novo; precisa de validação própria, não vem com
o mesmo histórico de uso do Chromaprint oficial).

**Podcasts**: identidade de episódio = `podcast:guid` (feed) + `guid` (item), não ULID
próprio — o `podcast:guid` já é um
[UUIDv5 gerado a partir da URL do feed RSS (esquema/barras finais removidos) com um
namespace fixo (`ead4c236-bf58-58c6-a2c6-a6b28d128cb6`), conforme a spec oficial do
Podcasting 2.0](https://github.com/Podcastindex-org/podcast-namespace/blob/main/docs/tags/guid.md).
O `guid` de item RSS é estável só *dentro* daquele feed — por isso o par completo é
necessário para unicidade global.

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
- **Play/Scrobble**: entrada do **log assinado append-only** de uma conta —
  `{recording_id ou (podcast_guid, item_guid), started_at, duration_played, device_id,
  prev_hash, signature}`. `prev_hash` encadeia com a entrada anterior da mesma conta
  (formato inspirado no log Bamboo do p2panda — ver seção 5); agregação de estatísticas
  (ex. "mais ouvida no ano") é feita localmente, por conta, sobre o próprio log.
- **Playlist e versões**: documento CRDT (Loro, seção 4) contendo a lista ordenada de
  `recording_id`s + metadados (título); "versões" são os checkpoints/commits do próprio
  histórico do CRDT; "fork" cria um novo `playlist_id` com um ponteiro `forked_from`
  (playlist de origem + commit de origem), preservando proveniência para `:log`/`:diff`.
- **Circle (círculo)**: por conta, lista de `{peer_account_id, joined_at, expires_at (ou
  null se fixado), pinned: bool}` — `expires_at` null só quando `pinned = true`
  (vision.md, regra 3).
- **Jam session**: `{session_id, host_account_id, participants: [account_id],
  policy: host_controls | anyone_controls, state: {recording_id, position_ms, playing,
  updated_at}, clock_offsets: {account_id: offset_ms}}`.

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
| `:fetch <conta> <playlist>` | Busca a playlist de outro usuário do círculo | Pede ao peer (via transporte, seção 5) o log de operações daquela playlist; só funciona se o peer estiver no círculo (vision.md) |

**Camada de integridade por cima do CRDT**: cada operação do CRDT é serializada, tem seu
hash encadeado com a operação anterior do mesmo autor (formato de log assinado,
análogo ao [p2panda](https://github.com/p2panda/p2panda)/Bamboo — ver seção 5) e é
assinada com a chave Ed25519 da conta. Isso não conflita com o CRDT — são camadas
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

**Para o formato do log assinado (scrobbles, operações de playlist): avaliar
[p2panda-core](https://crates.io/crates/p2panda-core)** (Apache-2.0 OR MIT) em vez de
reinventar — seu modelo de dados já é literalmente "log assinado append-only por autor"
(operações assinadas Ed25519, encadeadas em hash-chain, formato Bamboo), o que é
exatamente o primitivo que scrobbles/operações de playlist precisam. **Decisão em
aberto**: usar `p2panda-core` como dependência direta, ou só usar seu formato como
referência e implementar um log mínimo próprio dentro do `ishell-core` (menos
dependências externas, mais controle, mas reinventando algo que já existe e é testado) —
ver seção 7.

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
ignoradas silenciosamente pelo lado que não entende, nunca travar a conexão.

Tipos de mensagem propostos (nomes provisórios, não é decisão final de wire format):

- `invite:fastdream`, `invite:jam`, `invite:circle` — convites; sempre respondidos com
  `accept` ou `decline`, nunca implícitos.
- `fastdream:summary` — payload só com os agregados já calculados, acompanhado do escopo
  declarado (o que está incluído), enviado só depois do `accept`.
- `jam:state` — broadcast do estado atual (`recording_id`, posição, play/pause),
  enviado no início da sessão e a cada mudança relevante (não um stream contínuo).
- `jam:clock_sync` — ping/pong com timestamps para estimar o offset de relógio entre
  pares (estilo NTP peer-to-peer — técnica genérica descrita em
  [Game Networking (2): Time, Tick, Clock Synchronisation](https://daposto.medium.com/game-networking-2-time-tick-clock-synchronisation-9a0e76101fe5);
  **não confirmado** um protocolo-padrão único e citável tipo RFC para o caso P2P puro
  sem servidor).
- `scrobble:append` — uma entrada nova do log de scrobbles de quem envia, para quem
  estiver no círculo e tiver aceitado trocar scrobbles.
- `playlist:ops` / `playlist:fetch` — troca de operações CRDT de uma playlist (resposta
  ao comando `:fetch`).
- `circle:ping` — presença/renovação de TTL enquanto dois peers estão em alcance.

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

**Decisões tomadas nesta tarefa:**
- Licença: `ishell-core` inteiro GPL-3.0-or-later; nada existente no `ishell` é
  relicenciado.
- Repositório dedicado `ishell-core`, consumido por `ishell` e `ishell-android` via git
  + rev fixo.
- CRDT de sequência (Loro) em vez de merge 3-way manual.
- Transporte P2P: iroh para conexão, inspiração/possível dependência direta em
  p2panda-core para o formato de log assinado.
- Identidade: ULID interno sempre presente; MBID/ISRC/AcoustID anexados quando
  resolvidos, nunca substituindo o ID interno.
- Jam sincroniza controle, nunca áudio.

**Perguntas em aberto:**
1. `p2panda-core` como dependência direta do log de scrobbles/playlist, ou só como
   referência para um formato próprio mais simples dentro do `ishell-core`?
2. Loro é novo (1.0 recente) — vale um spike dedicado de avaliação de maturidade antes de
   comprometer o modelo de playlist a ele, ou seguir direto?
3. Em `jam with me`, quem controla a fila: só o anfitrião, ou qualquer participante?
4. O que fazer quando um participante de uma sessão de jam não tem a faixa localmente —
   pular a pessoa, sugerir um download pela fonte que ela mesma configurou, ou outra
   opção?
5. Formato exato (schema/versionamento) do `protocol_version` 1 — este documento propõe
   os tipos de mensagem, não o schema binário/JSON definitivo.
6. Chromaprint via o port Rust (`chromaprint-next`) ou via FFI para a lib C oficial —
   depende de quão madura a alternativa Rust se mostrar num spike real.
