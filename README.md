# Spam Call Filter

App Android (Kotlin + Jetpack Compose) que filtra chamadas de telemarketing/robôs: números fora da agenda
são bloqueados ou silenciados. Código aberto, sob licença [MIT](LICENSE).

**Privacidade:** o app não declara permissão de internet, não tem analytics nem telemetria. Contatos e histórico
de chamadas são lidos e guardados apenas no aparelho.

## Como rodar

1. Clone o repositório e abra a pasta no Android Studio (**File → Open**). Ele usa o Gradle Wrapper (8.14) e o JDK embutido.
2. No celular: **Configurações → Sobre o telefone → Informações do software → toque 7× em "Número de compilação"** para liberar as Opções do desenvolvedor, depois ative **Depuração USB**.
3. Conecte o celular via USB e clique em **Run ▶**. Ou gere o APK em **Build → Build APK(s)** (`app/build/outputs/apk/debug/app-debug.apk`).

Linha de comando (Windows): `gradlew.bat assembleDebug` com `JAVA_HOME` apontando para um JDK 17 ou 21.

## Primeiro uso

Na aba **Início**:
1. **Permissões → Conceder** (contatos, telefone, notificações).
2. **Triagem de chamadas → Ativar** — torna o app o "filtro de chamadas/spam" do sistema. Suficiente para os modos *Bloquear* e *Silenciar*.
3. **Telefone padrão → Definir** — *opcional*. O app passa a ser o discador/tela de chamada do aparelho.

## Modos (aba Ajustes)

| Modo | Precisa de | O que acontece com número fora da agenda |
|---|---|---|
| Bloquear (padrão) | Triagem | Rejeitado antes de tocar |
| Silenciar | Triagem | Chega sem tocar/vibrar; aparece no histórico |

Regras sempre aplicadas, nesta ordem: filtro desligado → libera · lista de bloqueio → bloqueia · número oculto → conforme ajuste ·
na agenda → libera · lista "sempre permitir" → libera · ligou de novo em 5 min após ser barrado → libera (opcional) · senão aplica o modo.
Se o app não conseguir ler a agenda, a chamada é **liberada** (nunca bloqueia por erro).

## Estrutura

```
app/src/main/java/com/spamcallfilter/
├── data/       Settings, registro (JSON local), lookup de contatos, normalização de números
├── telecom/    CallScreeningService, InCallService, regras (CallDecider), toque
└── ui/         Telas Compose: Início, Registro, Ajustes, chamada em andamento, discador
```

## Contribuindo

Issues e pull requests são bem-vindos. Antes de abrir um PR, confirme que `gradlew.bat assembleDebug`
(ou `./gradlew assembleDebug`) compila. Não inclua dados pessoais (números reais, keystores) em commits.

## Aviso

Software fornecido "como está", sem garantia. Bloquear chamadas pode impedir ligações legítimas de
números desconhecidos (ex.: entregas, bancos, emergências). Use por sua conta e risco.
O app não é afiliado ao WhatsApp/Meta; o atalho de ligação apenas aciona o app instalado, se existir.

## Licença

[MIT](LICENSE)
