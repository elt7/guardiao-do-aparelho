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
# saída: guardiao-aparelho-v1.apk
```

Requer Android 8.0 (API 26) ou superior. APK pequeno, sem bibliotecas.

## Família de apps

- [Info do Dispositivo](https://github.com/elt7/info-do-dispositivo) — mostra o aparelho
- [DNS Rápido](https://github.com/elt7/dns-rapido) — testa a rede
- **Guardião do Aparelho** — audita quem tem poder no aparelho

## Licença

MIT — veja [LICENSE](LICENSE). Feito por Diego Silva Ricarte.
