# ishell — visão de produto (identidade, social, privacidade)

Este documento vale para o ishell inteiro (desktop e Android), não só para o app
Android. Ele define os conceitos que orientam o núcleo compartilhado descrito em
[docs/core.md](./core.md) e a revisão de arquitetura em [docs/android.md](./android.md).

## 1. Glossário

- **ID de faixa**: identificador único e estável de uma gravação (música) ou episódio
  (podcast), independente de onde o arquivo foi obtido (YouTube, rip de CD, arquivo
  local solto, feed RSS). É o que permite contar execuções, montar estatísticas, fazer
  scrobbling entre usuários e "ouvir junto" sabendo que dois aparelhos estão tocando
  *a mesma coisa*, mesmo com arquivos binariamente diferentes (bitrate, tags, container).
- **Playlists como git**: uma playlist tem histórico, pode ser bifurcada (*fork*),
  combinada com outra (*merge*), comparada (*diff*) e obtida de outro usuário (*fetch*).
  Interação pela barra `:` (`:log`, `:diff`, `:merge`, `:fork`, `:fetch`), do mesmo jeito
  que a barra `:` já existe no TUI hoje.
- **fastdream**: compartilhamento pontual de "memória"/retrospecto com outro usuário
  (ex. data de criação da conta, faixas mais ouvidas no ano) — nome inspirado no
  *dreamfasting* do Dark Crystal. Sempre com aceite explícito do outro lado
  ("user X wants to fastdream with you y/n").
- **jam with me**: ouvir música em sincronia com outra(s) pessoa(s) — cada aparelho toca
  sua própria cópia local do arquivo, só o **controle** (o quê, em que posição, tocando
  ou pausado) é sincronizado entre os aparelhos. Convite: "user X wants to jam with you
  y/n".
- **scrobbling descentralizado**: histórico de execuções trocado entre usuários sem
  servidor central. Contas se encontram por proximidade (QR, rede local, Bluetooth) e
  entram **temporariamente** no círculo social de quem está por perto; só dentro desse
  círculo é que fastdream, jam e troca de scrobbles funcionam.
- **social circle**: a rede social interna do ishell (nome literal: "social circle").
  Permite **fixar** contas para não perdê-las quando saírem de alcance, compartilhar
  músicas e ouvir junto de forma persistente. Convite: "user X wants to make you part of
  his social circle y/n". É a **última** peça a ser implementada — tudo antes disso
  (fastdream, jam, scrobbling) funciona só com quem está *temporariamente* por perto,
  sem relação persistente.

## 2. Requisitos derivados de cada conceito

| Conceito | Requisito funcional | Depende de |
|---|---|---|
| ID de faixa | Toda gravação/episódio tocado tem um identificador estável, resolvido localmente quando possível, sem depender de um servidor do ishell | Nada além do próprio arquivo |
| Playlists como git | Toda edição de playlist é uma operação registrada, não uma sobrescrita; é possível ver histórico, comparar, bifurcar e mesclar sem perder trabalho de ninguém | ID de faixa (para referenciar itens de forma estável entre dispositivos) |
| fastdream | É possível gerar e enviar um resumo estatístico pontual para outro usuário, com aceite explícito dos dois lados, sem expor o histórico bruto | Conta (identidade do usuário), círculo (para saber quem está acessível) |
| jam with me | É possível sincronizar o estado de reprodução (faixa, posição, play/pause) entre aparelhos que já têm a mesma faixa localmente, com aceite explícito | Conta, círculo, ID de faixa (pra saber que é "a mesma música" nos dois lados) |
| scrobbling descentralizado | É possível trocar histórico de execuções com outro usuário do círculo sem nenhum servidor central armazenando isso | Conta, círculo, ID de faixa |
| social circle | É possível fixar uma conta encontrada por proximidade para virar uma relação persistente, e revogar isso depois | Conta, descoberta por proximidade, círculo temporário já funcionando |

## 3. Regras de consentimento e privacidade

Princípios, nesta ordem de prioridade:

1. **Nada sai do aparelho sem um convite aceito explicitamente.** Todo recurso social
   (fastdream, jam, círculo) segue o padrão "user X wants to Y with you — y/n". Não existe
   compartilhamento automático, silencioso ou "por padrão ligado".
2. **Descoberta de presença (BLE/mDNS/QR) não é a mesma coisa que compartilhamento de
   dados.** Um aparelho pode aparecer como "por perto" sem que nenhum dado pessoal tenha
   sido trocado — a troca só começa depois do convite aceito.
3. **O círculo temporário expira por padrão (TTL).** Uma conta encontrada por proximidade
   sai do círculo quando o TTL vence, a menos que o usuário a fixe deliberadamente
   (ação explícita, não implícita por "já aceitei uma vez"). **Decisão (tarefa 3): TTL
   padrão de 24h, renovado a cada novo encontro (cada vez que os dois aparelhos se veem
   de novo dentro do alcance), e configurável pelo usuário.**
4. **fastdream nunca expõe histórico bruto.** Só resumos/estatísticas agregadas,
   calculadas no aparelho de quem compartilha. O escopo exato do que será compartilhado é
   mostrado **antes** do aceite, não depois.
5. **Transparência sobre o que é verificável.** Algumas informações de um "retrospecto"
   (ex. data de criação da conta) são autodeclaradas por quem compartilha, não verificadas
   por nenhuma autoridade central (não existe uma). A UI precisa deixar isso claro —
   nunca apresentar dado autodeclarado como se fosse verificado.
6. **jam with me sincroniza controle, não áudio.** Nenhum stream de áudio de uma faixa de
   terceiro é retransmitido para outro usuário — isso evitaria uma zona cinzenta de
   direitos autorais (comunicação pública/retransmissão) que simplesmente não existe
   quando cada aparelho toca sua própria cópia local (ver discussão em
   [docs/core.md](./core.md), seção de protocolo de jam). Isto não é parecer jurídico.
7. **Revogação sempre disponível.** Qualquer convite aceito (fastdream pontual não se
   aplica, já que é instantâneo; jam e círculo sim) pode ser revogado/encerrado pelo
   usuário a qualquer momento, do lado dele, sem depender do outro lado concordar.
8. **Dados recebidos de uma conexão encerrada não são apagados automaticamente**
   (decisão, tarefa 3): se você remove alguém do círculo, os scrobbles/playlists que
   você já tinha recebido dessa conta **ficam**, marcados como "de uma conexão
   encerrada", e você pode apagá-los manualmente quando quiser — a remoção do círculo
   não é, ela mesma, uma exclusão de dados. A UI do convite avisa **antes do aceite**
   que cópias já enviadas não podem ser apagadas remotamente por quem as enviou
   (mesmo princípio do Art. 18 da LGPD aplicado abaixo).
9. **A conta é a chave — sem backup, ela é perdida para sempre, sem recurso.**
   (decisão, tarefa 4): no Android, as chaves do Keystore são removidas quando o app é
   desinstalado e nunca entram em nenhum backup automático do sistema (ver
   [docs/android.md, etapa 5](./android.md), com citações oficiais). Como a identidade
   do usuário no ishell **é** o par de chaves Ed25519 (não um nome de usuário/senha
   recuperável por e-mail, porque não há servidor para isso), perder a chave sem um
   backup próprio significa perder, de forma **irrecuperável**: o acesso à própria
   conta (um reinstall sem backup cria uma conta nova, irreconhecível pelos antigos
   contatos); todo o círculo social e as relações de confiança nele (quem fixou/foi
   fixado por você deixa de reconhecer a conta nova); a autoria das playlists e do log
   de scrobbles já assinados por aquela chave (o histórico local pode ser reexportado
   manualmente, mas a *assinatura*/autoria ligada à identidade antiga não é
   recuperável); qualquer sessão de jam ou convite pendente. **Decisão (tarefa 4)**: o
   app oferece, na criação da conta, uma frase de recuperação (mnemônico de 24
   palavras derivado da seed da chave) como mecanismo primário, mais exportação de um
   arquivo encriptado por senha como opção secundária — ver
   [docs/android.md, etapa 7](./android.md) para a justificativa técnica e o precedente
   (Session Messenger). Nenhum recurso social é liberado antes desse mecanismo existir.

**LGPD (Lei nº 13.709/2018) — princípios aplicáveis, análise geral, não parecer
jurídico:** como o ishell não tem servidor central, cada usuário é, na prática, quem
decide tratar e compartilhar os próprios dados e os dados que recebe de outros — um
desenho que não se encaixa perfeitamente no modelo controlador/operador pensado pela lei
para serviços centralizados. Os princípios do Art. 6º da LGPD (finalidade, adequação,
necessidade, transparência, segurança, prevenção, não discriminação) orientam o desenho:
coletar só o que o recurso precisa (necessidade — ex. fastdream não precisa do histórico
bruto para gerar um resumo), deixar claro pra que serve cada dado antes de pedir
consentimento (finalidade/transparência), e dar ao usuário os direitos do Art. 18
(acesso, correção, exclusão, portabilidade, revogação do consentimento) sobre os
próprios dados — o que, num design P2P, significa: o usuário sempre pode exportar/apagar
seu próprio histórico local, e revogar o compartilhamento futuro, mas **não** pode
apagar remotamente uma cópia que outro usuário já recebeu antes da revogação (regra 8
acima).

**Decisões (tarefa 3):**
- **Revisão jurídica real antes do lançamento público** — este documento não substitui
  isso, é só a análise de engenharia que orienta o desenho até lá.
- **Tela curta de consentimento na primeira vez que qualquer recurso social é usado**
  (fastdream, círculo, jam, scrobbling descentralizado), explicando o que sai do
  aparelho e para quem, em linguagem direta — não um termo de uso genérico lido uma vez
  só no onboarding. Essa tela **não bloqueia** o uso do player/podcasts/playlists
  locais — só aparece quando o usuário de fato tenta usar algo que envolve outro
  usuário.

## 4. O que NÃO faremos

- **Não transmitiremos/retransmitiremos o áudio em si entre aparelhos.** `jam with me`
  sincroniza só o estado de reprodução; cada aparelho toca sua própria cópia local.
- **Não haverá servidor central** armazenando contas, scrobbles, playlists ou dados
  sociais de qualquer usuário. Toda troca é ponto-a-ponto, por convite.
- **Não haverá descoberta ou pareamento silencioso.** Todo recurso social exige um
  convite visível e um aceite explícito do outro lado.
- **Não compartilharemos histórico bruto de audição** em nenhum recurso — só resumos
  agregados (fastdream) ou o estado atual de reprodução enquanto durar uma sessão de jam.
- **O círculo social não será permanente por padrão.** Expira por TTL, a menos que
  fixado deliberadamente.
- **Não faremos geolocalização.** A descoberta por proximidade (BLE/mDNS/QR) serve só
  para presença local ("por perto agora"), não para registrar ou inferir onde o usuário
  esteve.
- **Não venderemos ou monetizaremos dados de usuários** — coerente com não haver nem
  onde esses dados ficariam centralizados para isso.
- **Social circle é a última peça**, implementada só depois de fastdream, scrobbling
  descentralizado e jam já estarem funcionando sobre o círculo temporário.

## 5. Perguntas em aberto

Ver [docs/core.md](./core.md), seção de perguntas em aberto, para as decisões técnicas
pendentes (protocolo, CRDT, transporte). As perguntas de produto/privacidade da tarefa 2
(LGPD/UI, TTL, dados de conexão encerrada) foram decididas na tarefa 3 — ver regras 3 e 8
e a subseção de decisões acima. Não há novas perguntas de produto/privacidade em aberto
neste momento; a revisão jurídica real da LGPD antes do lançamento continua sendo um
passo necessário, não uma pergunta que este documento resolve.
