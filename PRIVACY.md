# Política de Privacidade — Corcer

**Última atualização:** 25 de dezembro de 2026  
**Versão coberta:** Corcer v2.1+

Esta Política de Privacidade descreve como o aplicativo **Corcer** (`br.com.corridaboa`) trata informações no dispositivo do usuário, em conformidade com a **Lei Geral de Proteção de Dados (LGPD — Lei nº 13.709/2018)**.

## 1. Princípio fundamental: 100% offline

- O Corcer **não solicita e remove explicitamente** as permissões `INTERNET` e `ACCESS_NETWORK_STATE` no `AndroidManifest.xml`.
- O aplicativo **não envia, não sincroniza e não compartilha** dados pessoais, imagens de tela, valores financeiros ou métricas de uso com servidores externos ou desenvolvedores.
- Não há cadastro, login, cookies, anúncios nem SDKs de rastreamento/analytics.

## 2. Quais dados são processados e como

| Recurso | Finalidade | Onde fica | Retenção |
| :--- | :--- | :--- | :--- |
| Captura de tela (`MediaProjection`) | Ler ofertas de corrida localmente via Google ML Kit OCR (`16.0.1`) | Apenas memória **RAM** durante a análise | Descartada imediatamente após cada quadro (não é salva em disco) |
| Registros financeiros manuais e CSV importado | Exibir ganhos, gastos com combustível, lucro líquido e metas | Banco SQLite local (`corcer_finances.db`) | Até o usuário editar, apagar ou desinstalar o app |
| Preferências do app | Guardar metas (R$/km), altura do cartão e aceite dos termos | `SharedPreferences` local | Até o usuário apagar os dados ou desinstalar o app |
| Log de depuração (`debug.txt`) | Auxiliar diagnóstico local **somente se o usuário ativar** o switch | Pasta privada externa do app (padrão: **desativado**) | Até o usuário apagar os dados, desinstalar ou ultrapassar 500 KB |

## 3. Permissões do Android utilizadas

- **`SYSTEM_ALERT_WINDOW`:** exibir o cartão flutuante informativo sobre outros aplicativos.
- **`FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PROJECTION`:** manter a captura visual ativa somente quando iniciada manualmente pelo usuário (com notificação persistente e botão **Parar**).
- **`POST_NOTIFICATIONS`:** exibir a notificação de controle enquanto o OCR estiver ativo (Android 13+).
- **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`:** evitar que o sistema encerre o serviço OCR em segundo plano (opcional).

O Corcer **não utiliza `AccessibilityService`**.

## 4. Exclusão de dados (direito do titular — LGPD)

O usuário pode apagar **todos** os dados locais a qualquer momento diretamente no aplicativo:

1. Abra a aba **Copiloto**.
2. Role até o cartão **Privacidade & Legal**.
3. Toque em **Apagar Todos os Dados** e confirme.

A ação interrompe o OCR (se ativo), exclui todos os registros de `corcer_finances.db`, remove `debug.txt` (se existir) e zera as preferências salvas. A desinstalação do aplicativo também remove todos os dados locais.

## 5. Compartilhamento manual

O botão **Compartilhar Log de Depuração** só atua quando o próprio usuário toca nele e escolhe o destino através do menu nativo de compartilhamento do Android.

## 6. Contato

Dúvidas, sugestões ou relatos relacionados à privacidade podem ser registrados via Issues no repositório público [github.com/yuriviit/corcer](https://github.com/yuriviit/corcer/issues).
