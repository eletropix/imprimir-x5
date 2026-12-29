# Imprimir X5

**Aplicação gratuita e de código aberto para imprimir na impressora térmica portátil X5** (papel de 58 mm, cabeça de 48 mm), para **Android**.
Sem contas nem registos. Em qualquer aplicação, toque em **Partilhar → «Imprimir na X5»** e o documento sai na impressora.

> 🇬🇧 [English below](#english)

## Transferir

Na página [**Releases**](../../releases/latest):

| Sistema | Ficheiro | Instalação |
|---|---|---|
| Android 8+ | `ImprimirX5.apk` | Abrir o ficheiro no telemóvel e permitir a instalação de "fontes desconhecidas". |

## O que faz

**Imprimir o que for partilhado**
- Aceita **PDF**, **imagens** (uma ou várias) e **texto** partilhados de qualquer aplicação (faturas e talões, bilhetes, comprovativos, fotos, notas, moradas…). Também aparece em "Abrir com" para PDFs.
- Corta as margens brancas, ajusta à largura do papel (384 pontos) e converte para preto e branco nítido, para que o texto e os códigos QR fiquem legíveis.
- Mostra a **pré-visualização** e imprime logo (ou espera que toque em «Imprimir», se preferir).
- **Opções na pré-visualização**: número de **cópias**, **claro/escuro**, **rodar 90°** (imprimir ao comprido) e **páginas** a imprimir. A pré-visualização atualiza-se ao mudar.
- Antes de imprimir verifica se há papel, se a tampa está fechada, se a cabeça está quente e se a bateria está fraca.

**Definições**
- Procurar e escolher a impressora por **Bluetooth LE**. A X5 aparece primeiro na lista.
- **Densidade** (1–7) e **avanço do papel** no fim, para cortar na serrilha.
- Predefinições de **cópias** e **claro/escuro**.
- **Imprimir logo ao partilhar** (ligado/desligado).
- **Imprimir teste** e **Verificar impressora** (papel, tampa, temperatura, bateria).

## Impressora compatível

Foi feita para a **X5** (aparece por Bluetooth com nome do tipo `X5-XXXX`). Deve funcionar com outras impressoras portáteis do mesmo tipo que usem o mesmo protocolo (pacotes `51 78 …`).

## Compilar

Não é preciso Android Studio. Precisa de **JDK 17**, **Android SDK 34** e do **Gradle 8.7** (já incluído pelo wrapper).

```powershell
# aponte o SDK em local.properties:  sdk.dir=C:\\caminho\\android-sdk
.\gradlew.bat :app:assembleRelease        # -> app\build\outputs\apk\release\app-release.apk
```

A APK sai assinada com a chave de *debug* da máquina, o que chega para instalar à mão.
Para correr os testes: `.\gradlew.bat :app:testReleaseUnitTest`.

## Estrutura

| Ficheiro | Conteúdo |
|---|---|
| `app/src/main/java/.../X5.kt` | Protocolo da impressora (pacotes, CRC, sequência de impressão) |
| `LigacaoX5.kt` | Ligação Bluetooth LE, controlo de fluxo e estado da impressora |
| `Talao.kt` | Leitura do PDF ou da imagem, corte, escala e conversão para preto e branco |
| `MainActivity.kt` | Ecrã principal: impressora, densidade, avanço, teste |
| `PartilhaActivity.kt` | Recebe o ficheiro partilhado, mostra e imprime |
| `Comum.kt`, `Rodape.kt` | Preferências, permissões e rodapé |

## Aviso

Projeto independente, **sem qualquer ligação ao fabricante da impressora**. Os nomes de produtos são marcas dos respetivos donos e são usados aqui apenas para indicar com que impressora a aplicação é compatível. O protocolo de comunicação foi estudado para permitir a compatibilidade com a máquina. Este repositório não contém código nem ficheiros das aplicações oficiais.

Use por sua conta e risco: veja a [licença](LICENSE).

## Licença

[MIT](LICENSE) © 2026 [EletroPix](https://eletropix.pt)

## Apoiar

A aplicação é gratuita. Se lhe é útil e quiser apoiar o desenvolvimento:

[![Apoiar no Ko-fi](https://img.shields.io/badge/Apoiar%20no-Ko--fi-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/eletropix)

https://ko-fi.com/eletropix

---

## English

**Imprimir X5** is a free, open-source **Android** app for the **X5** portable thermal printer (58 mm paper). No accounts, no sign-in: in any app, tap **Share → "Imprimir na X5"** and it prints.

- **Prints anything shared:** PDFs, images (one or several) and text from any app (invoices, receipts, tickets, photos, notes…). Trims white margins, scales to the 384-dot printhead and converts to crisp black and white so text and QR codes stay readable. Multi-page documents print one after another.
- **Checks the printer** before printing: paper, cover, overheating, low battery.
- **Options on the preview:** copies, lighter/darker, rotate 90°, pages to print. Prints right away, or waits for "Imprimir" if you turn off "Imprimir logo ao partilhar".
- **Settings:** pick the printer over Bluetooth LE, density (1–7), paper feed, default copies and lighter/darker, test print, printer check (paper, cover, temperature, battery).

**Download:** see [Releases](../../releases/latest): `ImprimirX5.apk` (Android 8+).

**Build:** JDK 17, Android SDK 34, Gradle 8.7 (wrapper included). Run `.\gradlew.bat :app:assembleRelease`.

**Note:** independent project, not affiliated with the printer's manufacturer. Product names are trademarks of their owners, used only to state compatibility. This repository contains no code or files from the official apps.
