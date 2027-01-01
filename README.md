# Guardião do Aparelho 🛡️

Auditor de privacidade **100% offline** para Android: mostra quem pode te
vigiar no seu próprio celular e te leva direto para desligar.
Sem internet, sem conta, sem coleta.

## O diferencial: sem permissão de internet

Este app **não declara a permissão `INTERNET`** — ele não consegue enviar
nada para fora do aparelho, nem se quisesse. É a prova, não a promessa.

A única permissão é `QUERY_ALL_PACKAGES` (normal, sem aviso ao usuário),
necessária só para enxergar a lista completa de apps instalados, que o
Android 11+ esconde por padrão. Nada de câmera, microfone, localização ou
contatos para o próprio app.

## O que ele audita (tudo lido de verdade do sistema)

- **Nota de Proteção** — começa em 100 e cada problema medido desconta um
  valor mostrado na tela. O que o aparelho não expõe fica **"Sem nota"** e
  não desconta nada. Nunca resultado simulado.
- **Quem tem acesso ao quê** — seus apps agrupados por permissão sensível
  concedida (câmera, microfone, localização, contatos, SMS, arquivos,
  telefone), com destaque para quem tem várias ao mesmo tempo. Toque num
  app abre direto as permissões dele nas configurações.
- **Portas abertas** — acessibilidade ativa, administradores do
  dispositivo, ouvintes de notificação (leem até código de banco), apps
  que aparecem sobre outros apps (overlay), apps que podem instalar
  outros apps, VPN ativa e DNS privado atual.
- **Apps fora da Play Store** (sideload) e instalados nos últimos 30 dias.
- **Saúde do aparelho** — bloqueio de tela, biometria, patch de segurança
  e há quantos meses ele está atrasado, depuração USB, opções de
  desenvolvedor e boot verificado quando o aparelho expõe. Cada item do
  checklist abre a tela certa das configurações.
- **Histórico local** da última auditoria e **relatório em texto** para
  compartilhar. Ao voltar das configurações, a auditoria é refeita.

## Limites honestos

- A VPN é detectada pela interface de túnel ativa (`tun`/`ppp`/`wg`);
  se o aparelho não expuser as interfaces, aparece "Sem nota".
- Boot verificado/bootloader dependem de o aparelho expor a informação;
  sem exposição, "Sem nota".
- A nota é um guia de conferência, não um antivírus: ela aponta poderes
  concedidos para você revisar, não detecta malware.

## Compilar

Sem Gradle: `javac + d8 + aapt2 + zipalign + apksigner`.

Pré-requisitos: JDK 17 e Android SDK (platform android-34 + build-tools 34).
Defina `JAVA_HOME` e `ANDROID_HOME`, ou coloque `tools/jdk` e `tools/sdk`
na raiz do projeto.

```bash
./build.sh
# saída: guardiao-aparelho-v<versionName>.apk (roda os testes antes; exige JDK 17, SDK 34 e zip)
```

Requer Android 8.0 (API 26) ou superior. APK pequeno, sem bibliotecas.

O GitHub Actions (`.github/workflows/build-release.yml`) compila o APK,
roda os testes e envia um artefato de **teste** em push para `main`, tag `v*`,
pull request e disparo manual padrão. Esses artefatos usam uma chave
temporária e não servem para atualizar a instalação oficial.

Uma publicação oficial exige disparo manual na branch `main` com
`publish: true` e o secret `SIGNING_KEYSTORE_B64` configurado com a chave
oficial original. O workflow confere pacote, versão, certificado e hash
do APK e só cria uma tag e uma release novas. Tags e releases preexistentes
não são sobrescritas. Nunca commite o keystore.

## Família de apps

- [Info do Dispositivo](https://github.com/elt7/info-do-dispositivo) — mostra o aparelho
- [DNS Rápido](https://github.com/elt7/dns-rapido) — testa a rede
- **Guardião do Aparelho** — audita quem tem poder no aparelho

## Licença

MIT — veja [LICENSE](LICENSE). Feito por Diego Silva Ricarte.

## Novidades da v2.0

- **⚠️ Alerta de espião sondando** — combinação de sinais (acessibilidade,
  ouvinte de notificação, administrador, overlay, ícone escondido,
  localização em segundo plano, fora da Play Store etc.) com o motivo de
  cada alerta. Sinal não é prova de malware: é motivo para conferir.
- **🕵️ Teste de trackers das grandes empresas** — varredura offline das
  assinaturas de SDKs embutidas nos apps (Google, Meta, TikTok/ByteDance,
  Amazon, Microsoft, AppsFlyer, Adjust, AppLovin, Unity Ads e outras),
  lida do manifesto de cada app, estilo Exodus. Mostra quantos apps têm
  rastreador, quais empresas e os apps com mais rastreadores.
  Limite honesto: rastreador próprio ou ofuscado pode não aparecer.
- **Mais precisão** — localização precisa (GPS) separada da de segundo
  plano, novos grupos (calendário, atividade/sensores, Bluetooth,
  notificações, ID de publicidade), apps padrão do aparelho
  (SMS/telefone/navegador/assistente/tela inicial) e histórico da nota
  das últimas 10 auditorias.
- Continua **sem permissão de internet**: o teste de trackers é leitura
  local, nenhum dado sai do aparelho.

## Novidades da v3.0

- **Redesign completo da interface** (Etapa 2, a partir da auditoria da
  Etapa 1): a tela única gigante virou **4 abas** com navegação inferior —
  **Início** (dashboard compacto com a nota e cartões-resumo clicáveis),
  **Ameaças** (sinais de espião + trackers), **Apps** (quem tem acesso ao
  quê, fora da loja, recentes, com busca) e **Aparelho** (portas abertas,
  apps padrão, saúde do aparelho).
- **Ficha do app**: tocar em qualquer app abre uma tela com tudo sobre ele
  (instalador, data, sinais de espião, rastreadores, permissões sensíveis,
  poderes especiais) e botões para permissões/detalhes nas configurações.
- Tema escuro azul-marinho, verde como destaque, vermelho/amarelo só para
  alertas. Botão voltar navega entre ficha/abas; rolagem e grupos abertos
  são preservados entre auditorias.
- **Nenhuma funcionalidade removida**: mesma auditoria, mesma nota e
  deduções, mesmo relatório, histórico preservado, continua **sem
  permissão INTERNET** (única permissão: `QUERY_ALL_PACKAGES`).

## Novidades da v4.0 — motor de auditoria contextual

- **Identidade por múltiplos critérios locais**: flags de sistema,
  instalador (`InstallSourceInfo`) e **assinatura digital** (SHA-256 do
  certificado) comparada a referências derivadas do próprio aparelho
  (assinante da plataforma, do Google Play Services/Play Store e o
  majoritário dos componentes Samsung de sistema). Pacote que alega ser
  Google/Samsung com assinatura divergente vira **identidade inconsistente**.
  Nome/pacote sozinho nunca autentica ninguém. App pré-instalado atualizado
  mantém a identidade; pré-instalado de terceiro tem peso reduzido, não zero.
- **Permissões contextuais**: acabou a regra "4+ grupos penaliza". A
  finalidade aparente (categoria do manifesto, papel padrão, pacote como
  sinal fraco) define o que é esperado — mensagens com câmera/microfone/
  contatos não penaliza; fontes com SMS/microfone, sim.
- **Risco em categorias**: Informativo (<10), Atenção (10–24), Suspeito
  (25–44), Alto risco (≥45), sempre com motivos e recomendação.
  "Evidência confirmada" **nunca** é afirmada: offline, sem análise de
  comportamento/rede, não há prova verificável suficiente. Sinal não é
  prova de malware; ausência de sinais não garante ausência de malware.
- **Três indicadores**: **Segurança** e **Privacidade** (100 − deduções
  com teto por item, sem penalizar duas vezes o mesmo comportamento;
  rastreador entra só em Privacidade) e **Confiabilidade** (% de
  verificações medidas). Cobertura <60% = "Sem nota"; 60–84% = nota
  provisória.
- **Sem falha silenciosa**: cada verificação tem estado explícito
  (SEGURO / ALERTA / RISCO / NÃO VERIFICADO). Falha de leitura aparece
  como NÃO VERIFICADO e reduz a confiabilidade — nunca vira "seguro".
- **Relatório completo**: indicadores, deduções, estado de cada
  verificação e, por app em risco, origem, classificação, finalidade,
  permissões, rastreadores, motivos e recomendação.
- Continua **100% offline, sem permissão INTERNET**, minSdk 26/targetSdk 34,
  zero dependências. Testes do motor em `tests/TestMotor.java` (12 cenários,
  JVM): Google/Samsung autenticados, mensagens, automação, desconhecido
  combinado, APK manual, falha de API, trackers, atualizado do sistema,
  offline, impostor e permissões incompatíveis.
- Limitações do Android: assinatura prova quem assinou, não que o app é
  bom; SDK sem componente no manifesto não é detectado; categoria do
  manifesto pode vir vazia/errada; sem rede não há detecção comportamental.

## Novidades da v4.1 — correção do motor + relatório .txt

Correção dos falsos positivos da auditoria de 25/12/2026 (apps Google
legítimos marcados "Identidade inconsistente", nota 42):

- **Assinaturas em conjunto**: referências Google/Samsung são conjuntos de
  hashes derivados dos componentes de sistema do aparelho (fabricantes
  assinam apps diferentes com chaves diferentes). Múltiplos assinantes e
  histórico completo de rotação são comparados por interseção. Assinatura
  própria via loja conhecida = "identidade não verificada pela referência",
  sem penalidade — diferente ≠ fraude. Inconsistência exige: alega
  fabricante + nenhum certificado no conjunto + não é sistema/atualizado +
  instalador não é loja conhecida + leitura do instalador não falhou.
- **Ícone contextual**: sem ícone só pontua (+12) app de usuário com
  interface, fora de sistema/atualizado, não autenticado e não componente
  de fabricante via loja conhecida (Carrier Services, SafetyCore etc. não
  pontuam). Mesmo critério na ficha do app.
- **Sem dupla penalização**: fórmula antiga deduzia identidade
  (min(16,8×n)), origem (min(6,2×n)) e portas diretamente E de novo via
  risco contextual (min(16,8×alto+4×suspeito)). Nova fórmula: Segurança =
  100 − portas do aparelho (bloqueio 25, biometria 10, patch 5/10/20,
  ADB 10, dev 5, acessibilidade min(12,6×n), admin min(10,10×n),
  notificações min(8,4×n), instalador min(10,5×n)) − risco contextual
  independente min(16, 8×altoIndep + 4×suspeitoIndep + 1×atençãoIndep),
  onde independente exclui os pontos das portas já deduzidas; identidade
  e origem entram só no risco. Piso 0.
- **Origem não verificada**: exceção ao ler o instalador vira estado
  NÃO VERIFICADO (reduz Confiabilidade), nunca "origem desconhecida".
- **Relatório completo .txt por auditoria**: gerado localmente a cada
  auditoria com indicadores, fórmulas, verificações, portas e TODOS os
  apps (classificação, origem/instalador, flags, certificados atuais e
  histórico, risco/independente, permissões, rastreadores, motivos).
  Botões "Compartilhar .txt" (provedor somente-leitura, sem permissão
  extra) e "Salvar relatório .txt" (seletor de arquivos do Android).
  Nada sai do aparelho sem o usuário tocar.
- Continua 100% offline, sem INTERNET, minSdk 26/targetSdk 34.
  Testes em `tests/TestMotor.java`: 19 cenários JVM simulados (não em
  aparelho real) — os 10 obrigatórios da v4.1 + regressões da v4.

## Novidades da v4.2 — precisão de rótulos, fontes e overlay

Ajustes finais a partir da validação da auditoria v4.1 de 25/12/2026
(nota 71 reproduzível, sem dupla penalização; problemas eram de rótulo
e de dois sinais):

- **Certificado compartilhado não prova fabricante**: os conjuntos de
  referência Google/Samsung agora excluem certificados presentes nos
  dois conjuntos e o da plataforma. Rótulos honestos: "Assinatura
  compatível com referência Google/Samsung" (compatibilidade ≠
  fabricante comprovado, sem âncora externa offline), "Componente de
  sistema — assinatura de plataforma" e "Componente de sistema —
  certificado compartilhado entre fabricantes". Rótulo de fabricante
  exige o pacote alegar esse fabricante.
- **Origem desconhecida contextual**: só pontua (+10) combinada com
  interface, permissão sensível ou poder especial. Componente sem
  atividades/permissões (ex.: fonte de tema instalada pelo serviço do
  fabricante, que não registra instalador) é informativo. Regra
  genérica, sem exceção por nome.
- **Overlay sem perda silenciosa**: overlay não tem dedução direta,
  então seus pontos saíram de `directDoorPoints` e entram no risco
  contextual independente. Antes o sinal sumia da nota; continua sem
  dupla penalização (portas diretas seguem fora do independente).
- **Relatório mais transparente**: escopo da leitura (perfil
  principal, sem desinstalados, pacotes ignorados por falha),
  composição sistema puro/atualizado/não-sistema-puro, e detalhe de
  cada dedução com apps contados × excluídos e o motivo, contribuintes
  do risco contextual e listas nominais de origem desconhecida × não
  verificada.
- Fórmula de Segurança inalterada na estrutura; muda só o que entra no
  independente (overlay entra, origem isolada sem sinais sai).
- Testes: 28 cenários JVM simulados (19 da v4.1 + 9 novos: certificado
  compartilhado, Samsung plataforma, fonte Monotype, origem isolada/
  combinada, overlay isolado/combinado, sem dupla, preservação).

## Novidades da v4.2.1 — auditoria independente (motor + build)

Correções comprovadas por testes (72 cenários JVM em `tests/TestMotor.java`):

- **Impostor com certificado de plataforma/compartilhado**: APK fora do
  sistema que alega Google/Samsung assinado com o certificado da
  plataforma ou com um certificado compartilhado agora é "Identidade
  inconsistente" (antes ficava Informativo). App fora do sistema assinado
  com o certificado de plataforma recebe sinal forte (+25).
- **Âncoras offline Google**: dois certificados Google reais (vistos no
  GMS/Play Store do aparelho auditado) ficam embutidos no app. Fora do
  sistema e fora de loja conhecida, só a âncora dá confiança — a
  referência derivada do próprio aparelho não basta (um pré-instalado com
  nome de fabricante poderia contaminá-la). Sem acesso à rede.
- **Portas com predicado único** (`countsAsDirectDoor`): porta deduzida
  direto sai do risco independente; porta não deduzida fica nele. App de
  sistema atualizado que não tem assinatura compatível passa a deduzir
  (antes zerava em silêncio).
- **Bônus de app recente (+8)** só quando a parte independente já é ≥25
  (antes portas já deduzidas disparavam o bônus: dupla contagem).
- **Privacidade**: "2+ permissões incompatíveis" ignora finalidade
  desconhecida e componentes de plataforma com assinatura compatível
  (GMS/Play Store); localização em 2º plano do GMS continua contando.
  SMS padrão alinhado com o motor.
- **Origem desconhecida**: componente só de serviços que enxerga todos os
  apps, pede isenção de bateria ou usa localização em 2º plano agora conta
  como combinado. Fontes Monotype (0 serviços, 0 permissões) continuam 0.
- **AppOps**: modo padrão usa a permissão concedida (overlay/uso); falha
  parcial não anula a dedução dos instaladores medidos.
- **Transparência**: versão única (`VERSION`) no cabeçalho, UI e apêndice;
  "X desconhecidas (Y pontuaram)"; rótulos "não-sistema-puro"; fórmula de
  Privacidade no relatório; botão do histórico não refaz a auditoria.
- **Fórmulas em `computeScores()`** (estático, testado na JVM).
- **build.sh**: exige JDK 17 e zip, roda os testes antes, falha se o
  classes.dex não entrar no APK, confere versão, minSdk/targetSdk e
  bloqueia qualquer permissão além de QUERY_ALL_PACKAGES.

## Novidades da v4.2.3

- Metadados da versão (manifesto, interface e teste de regressão) sincronizados em 4.2.3 (código 9).
- APKs de teste separados da publicação oficial, com verificação do certificado original, pacote, versão e hash antes de criar uma nova release.
- Sem mudança nas permissões, no funcionamento offline ou no motor de auditoria nesta atualização.
