<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# 0006 — Fontes remotas

## Contexto

Ouvir a própria música guardada na nuvem, sem precisar manter um computador
ligado servindo arquivos. Pela [ADR 0002](0002-identity-vs-sources.md), fonte
é separada da identidade da faixa; nuvem é mais um tipo de fonte, ao lado de
arquivo local e `yit` ([ADR 0003](0003-yit.md)).

## Decisão

Três níveis, entregues em versões diferentes:

- **Nível 1** (1.0, junto do modo `library`): `MediaStore` como fonte padrão
  + pastas de qualquer `DocumentsProvider` via SAF (`ACTION_OPEN_DOCUMENT_TREE`
  + `takePersistableUriPermission`) — cobre Drive, Dropbox, OneDrive,
  Nextcloud etc. quando o app do serviço está instalado, sem SDK proprietário
  nem OAuth próprio.
- **Nível 2** (1.5): WebDAV e armazenamento compatível com S3, configurados
  pelo usuário.
- **Nível 3** (1.5): cliente da API OpenSubsonic (ex. Navidrome hospedado
  pelo próprio usuário num VPS).

## Regras

- Arquivos do próprio usuário, na conta dele, para uso dele; o ishell nunca
  compartilha credenciais, links ou conteúdo de fonte remota com outra
  pessoa — `circle`/`jam`/fastdream seguem só com metadados e `RecordingRef`
  ([ADR 0004](0004-audio-sharing.md)).
- Faixas remotas resolvem para `RecordingRef` como as locais; o ULID local
  nunca sai do aparelho ([ADR 0002](0002-identity-vs-sources.md)).
- Credenciais (níveis 2 e 3) cifradas com chave do Android Keystore; nunca em
  texto puro, logs ou backups não cifrados.
- TLS obrigatório; HTTP sem TLS só para endereço de rede local, com opção
  explícita e aviso.
- Cache offline em armazenamento privado do app, limite configurável, remoção
  LRU; limpar cache nunca apaga nada na fonte.
- Nenhum SDK proprietário ([ADR 0001](0001-distribution.md), distribuição
  F-Droid): serviços comerciais só via SAF.
- O ishell não opera servidor ou nuvem própria.

## Consequências

- O nível 1 cobre nuvem comercial sem nenhum código específico de serviço no
  app — o custo de manutenção fica no app do serviço (instalado pelo
  usuário) e no `DocumentsProvider` dele, não no ishell.
- Níveis 2 e 3 exigem guardar credencial e abrem superfície de ataque extra
  (Keystore, TLS) que o nível 1 não tem — por isso ficam para a 1.5, depois
  do nível 1 provado em uso real.
- Biblioteca e fila tratam faixa remota e local da mesma forma a partir da
  identidade (`RecordingRef`); só a resolução de origem (arquivo vs. rede)
  muda.

## Alternativas descartadas

- **Nuvem/servidor do projeto**: contra a decisão de não ter servidor central
  ([ADR 0002](0002-identity-vs-sources.md)).
- **APIs diretas do Google Drive/Dropbox**: exigem SDK e OAuth proprietários,
  incompatível com distribuição F-Droid ([ADR 0001](0001-distribution.md)) —
  o SAF já cobre o mesmo caso de uso sem essa dependência.
- **Ouvir a nuvem de outra pessoa**: é distribuição de áudio para terceiro,
  fora do escopo definido em [ADR 0004](0004-audio-sharing.md).
- **Depender só do `yit serve` rodando no PC**: exige computador ligado;
  continua existindo como opção para os próprios aparelhos na mesma rede
  local, mas não substitui nuvem de verdade.
