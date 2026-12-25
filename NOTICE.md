# Avisos de Terceiros e Ativos (`NOTICE.md`)

Este documento registra as bibliotecas de terceiros utilizadas pelo **Corcer** (`br.com.corridaboa`) e os direitos dos ativos visuais incluídos no repositório.

## Dependências de produção (empacotadas no APK)

| Biblioteca | Versão | Licença / Termos | Uso no Corcer |
| :--- | :--- | :--- | :--- |
| `androidx.core:core-ktx` | `1.13.1` | Apache License 2.0 | Utilitários Android (`ContextCompat`, `FileProvider`) |
| `com.google.mlkit:text-recognition` | `16.0.1` | [Google ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) | OCR latino offline embarcado no APK (sem permissão `INTERNET` / `ACCESS_NETWORK_STATE`) |

> Observação: o Google ML Kit não é open-source (é um SDK proprietário gratuito do Google). As permissões de rede herdadas pelo SDK são explicitamente removidas via `tools:node="remove"` no `app/src/main/AndroidManifest.xml`, garantindo execução 100% offline.

## Dependências de teste (não incluídas no APK final)

| Biblioteca | Versão | Licença |
| :--- | :--- | :--- |
| `junit:junit` | `4.13.2` | Eclipse Public License 1.0 (EPL-1.0) |
| `androidx.test.ext:junit` | `1.2.1` | Apache License 2.0 |
| `androidx.test:runner` | `1.6.2` | Apache License 2.0 |

## Ativos visuais

- `app/src/main/res/drawable/ic_corcer_logo.png` e ícones derivados em `app/src/main/res/mipmap-*/ic_launcher*.png`: ativos de **uso livre** mantidos pelo autor para identificação visual do aplicativo.
