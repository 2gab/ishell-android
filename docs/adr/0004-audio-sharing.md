<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# 0004 — Compartilhamento de áudio

## Contexto

`jam with me` permite ouvir em sincronia com outra pessoa. É preciso decidir
se o áudio em si é retransmitido entre dispositivos. Analisado em
[docs/core.md, seção 6](../core.md#6-esboço-de-protocolo) (latência real de
Bluetooth A2DP, ausência de garantia de sincronismo fino) e em
[docs/vision.md, regra 6](../vision.md#3-regras-de-consentimento-e-privacidade).

## Decisão

- Áudio só circula entre dispositivos do próprio usuário (ex. biblioteca
  sincronizada entre desktop e celular).
- Com outras pessoas, compartilha-se só **playlists como metadados**
  (referências de gravação, `RecordingRef` — ver
  [0002-identity-vs-sources.md](./0002-identity-vs-sources.md)); cada um toca
  da própria fonte.
- `jam` sincroniza **controle** (o quê, posição, play/pause), nunca o sinal de
  áudio.

## Jam

- **Transmite só controle e metadados mínimos**: `RecordingRef`, título,
  artista, posição, play/pause/seek, estado da fila — nunca áudio, letra ou
  capa.
- **Quem não tem a faixa localmente** vê "você não tem essa faixa" e pode
  procurá-la nas próprias fontes configuradas, ou pular — o app nunca envia
  o arquivo de outro participante para resolver isso, nem como fallback.
- **Letras e capas**: cada participante busca na própria fonte (nunca
  recebidas de outro participante do jam).
- **Execução pública** (ex. jam tocando num estabelecimento comercial) é
  responsabilidade de quem executa a obra perante o ECAD — mencionar isso
  nos termos de uso do app.
- **Fastdream e scrobbling seguem a mesma regra**: só metadados e
  `RecordingRef` trafegam, nunca áudio.

## Consequências

- Evita a zona cinzenta de direitos autorais de retransmitir o sinal de áudio
  de uma faixa de terceiro para o aparelho de outra pessoa — cada aparelho
  toca sua própria cópia local, sempre.
- Um participante de jam sem a faixa localmente fica em estado `waiting` até
  obtê-la pela fonte que ele mesmo configurou — jam não resolve isso
  transmitindo áudio.
- Sincronismo fino entre aparelhos reais (especialmente com fones Bluetooth
  A2DP) tem limite de latência que o protocolo não pode eliminar, só estimar
  (`jam:clock_sync`).

## Alternativas descartadas

- **Retransmitir o stream de áudio entre participantes do jam**: rejeitado
  pelo risco de direitos autorais de retransmissão e por não ser necessário —
  cada participante já pode ter a própria cópia local.
- **Exigir que todos os participantes já tenham a faixa antes de iniciar o
  jam**: rejeitado como obrigatório; em vez disso, quem não tem fica em
  `waiting` e recebe uma oferta de obter pela própria fonte configurada.
