<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# 0001 — Distribuição

## Contexto

O app precisa de um canal de distribuição e de uma política de downloads.
`docs/android.md` já discute `youtubedl-android` (wrapper de `yt-dlp`) como
dependência usada por outros players (seção 5) e observa que isso resolveria
um problema diferente do que o ishell tem hoje (downloads de enclosure de
podcast, não extração de mídia de sites arbitrários).

## Decisão

- Distribuição via **F-Droid** e **GitHub Releases**. Sem Google Play Store
  por ora.
- Build reprodutível é um objetivo do projeto.
- Nenhum downloader (ex. `yt-dlp`) entra no app principal.
- Se um downloader for necessário no futuro, fica numa variante/build separado
  do app, ou é resolvido fora do app (no PC, via `yit` — ver
  [0003-yit.md](./0003-yit.md)).
- A chave de assinatura do APK tem backup (fora deste repositório).

## Consequências

- Sem revisão de loja, releases saem no ritmo do projeto, mas também sem a
  distribuição/alcance automático da Play Store.
- F-Droid favorece builds reprodutíveis e sem dependências não-livres —
  alinhado com a decisão de não embutir um downloader de mídia de terceiros.
- Perder a chave de assinatura sem backup quebraria upgrades para quem já
  instalou o app; o backup existe para evitar isso.

## Alternativas descartadas

- **Google Play Store**: exigiria revisão de loja e políticas que não se
  encaixam bem com um downloader eventual nem com o ritmo de releases
  desejado; não descartada para sempre, só não é o canal inicial.
- **Downloader embutido no app principal**: rejeitado por ampliar a
  superfície legal/de manutenção do app principal com um caso de uso (baixar
  de sites arbitrários) diferente do que o ishell resolve hoje (enclosures de
  podcast via HTTP GET simples).
