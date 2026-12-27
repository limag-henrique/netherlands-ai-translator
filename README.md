# Tradutor offline para Android

APK para o Galaxy A35 5G (Android 14 ou superior, ARM64). O primeiro uso pode ocorrer em modo avião. O aparelho processa o microfone, o texto da foto, a tradução e o áudio localmente.

1. Instale `TradutorOffline.apk` no telefone.
2. Escolha **Holandês**, **Inglês**, **Francês** ou **Alemão**. Use **⇄** para alternar entre traduzir para português e responder em outro idioma.
3. Toque em **Falar** e depois em **Parar**, ou use **Áudio** para importar um arquivo do aparelho. O processamento em trechos limita o consumo de memória sem impor um teto de duração no aplicativo.
4. Abra **Foto** e aponte para uma placa ou menu. A tradução aparece abaixo da câmera. **Capturar** congela o quadro para revisão, com o resultado em um cartão separado.
5. Toque em **Ouvir tradução** para reproduzir o resultado.

## Compilação e testes

Use JDK 17, Gradle 8.9, Python 3.12+ e Android SDK 35 com Build Tools 35.0.0. A etapa de preparação baixa os modelos somente no computador. Por padrão, usa `%LOCALAPPDATA%/TradutorBuild` no Windows.

```powershell
python -m pip install onnxruntime==1.22.0
python prepare_models.py
gradle :app:assembleRelease :app:testDebugUnitTest
```

Para outro diretório, passe `--root` ao script e `-PmodelDir=…` ao Gradle. O APK inclui Whisper Base e Small multilíngues em int8. O app usa Base de início e escolhe Small para áudios com trechos de pelo menos 12 segundos. Para instalar a versão `release` compilada, assine-a com sua chave Android. Preserve a mesma chave para atualizações.

O teste de JVM roda os modelos ONNX de tradução nos oito sentidos. Para testar os modelos no Android, use `gradle :app:connectedDebugAndroidTest` com um aparelho conectado ou `-PandroidAbi=x86_64` com um emulador x86_64. Ative o modo avião antes de abrir o app. Para avaliar a qualidade no A35, cronometre frases curtas com barulho de estação, experimente fotos de placas com reflexos e confira números, negações, horários e destinos.

## Modelos e créditos

- Transcrição com Whisper multilíngue via sherpa-onnx. [Whisper](https://github.com/openai/whisper) · [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx/tree/v1.12.23)
- OCR com o modelo latino integrado do Google ML Kit. [Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android)
- Tradução com SMaLL-100 em int8 via ONNX Runtime. O tradutor combina frases próximas dentro do mesmo trecho. [Artigo do modelo](https://aclanthology.org/2022.emnlp-main.571/) · [Exportação ONNX](https://huggingface.co/casawolice/small100-onnx/tree/5c2c73ac70bee9c58f5a7ac5e84a36bee25db8ee)
- Síntese com Piper, usando as vozes Faber, Ronnie, Lessac, Siwis e Thorsten. As fichas `MODEL_CARD` estão no APK. [Vozes Piper](https://huggingface.co/rhasspy/piper-voices) · [eSpeak NG](https://github.com/espeak-ng/espeak-ng)
