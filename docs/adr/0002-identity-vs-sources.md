<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# 0002 — Identidade de faixa vs. fontes

## Contexto

Uma gravação (música) ou episódio (podcast) pode ser obtido de fontes muito
diferentes (arquivo local, `yit`, feed RSS) e precisa ser reconhecido como "a
mesma coisa" entre dispositivos e entre contas diferentes, sem servidor
central. Detalhado em
[docs/core.md, seção 2](../core.md#2-estratégia-de-identidade-id-de-faixa) e
nos princípios de consentimento de
[docs/vision.md](../vision.md).

## Decisão

- **ULID local por gravação**: identificador interno, gerado no próprio
  aparelho na primeira vez que ele vê a gravação. Nunca trafega pela rede —
  cada aparelho (inclusive desktop e celular do mesmo usuário) gera o seu
  próprio, independentemente.
- **O que circula é a `RecordingRef`**: MBID quando existe; senão fingerprint
  Chromaprint comprimido + duração; senão metadados normalizados
  (artista+título+álbum). Cada aparelho resolve a `RecordingRef` recebida para
  seu próprio `Recording` local.
- **Podcasts**: identidade é `podcast:guid` (UUIDv5 da URL do feed, spec
  Podcasting 2.0) + `guid` do item — já é, por construção, uma referência
  portátil, sem precisar de algoritmo de resolução por similaridade.
- **Login é uma chave Ed25519 própria da conta** — nunca uma conta de
  YouTube ou de outro serviço de terceiros.
- **Fontes são separadas da identidade da faixa**: de onde o arquivo veio
  (arquivo local, `yit`, feed) não faz parte de como a faixa é identificada
  entre contas/dispositivos.

## Consequências

- Scrobbling, playlists compartilhadas e jam funcionam entre contas e entre
  dispositivos sem depender de um ID global único atribuído por um serviço
  central.
- Resolver uma `RecordingRef` sem MBID exige comparação de fingerprint por
  similaridade (sem prior art direto conhecido para esse padrão específico,
  conforme `docs/core.md`) — é lógica própria do projeto, não um padrão
  validado externamente.
- A conta nunca pode ser "a mesma" de uma conta de YouTube/Spotify/etc. —
  qualquer integração com esses serviços é só fonte de mídia, nunca de login.

## Alternativas descartadas

- **ID global atribuído por um servidor do ishell**: exigiria o servidor
  central que o projeto decidiu não ter.
- **Usar o ID da fonte (ex. YouTube video ID) como identidade primária**:
  quebraria a unificação entre a mesma gravação obtida de fontes diferentes
  (rip de CD vs. YouTube vs. arquivo solto).
- **Login via conta de terceiro (YouTube, Spotify, etc.)**: amarraria a
  identidade do usuário a um serviço externo, incompatível com a proposta de
  conta = par de chaves, sem servidor.
