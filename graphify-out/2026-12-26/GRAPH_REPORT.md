# Graph Report - tradutor  (2026-12-26)

## Corpus Check
- 21 files · ~15,429 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 384 nodes · 938 edges · 15 communities (14 shown, 1 thin omitted)
- Extraction: 90% EXTRACTED · 10% INFERRED · 0% AMBIGUOUS · INFERRED: 90 edges (avg confidence: 0.8)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- AudioChunks
- TravelView
- LocalTranslator
- OfflineModels
- prepare_models.py
- OfflineModelsTest.java
- PhotoSelectionView
- LiveCameraTranslation
- Tradutor offline para Android
- MainActivity
- HeroBackground
- InlineCamera
- Microphone
- ImageEnhancer

## God Nodes (most connected - your core abstractions)
1. `MainActivity` - 64 edges
2. `TravelView` - 57 edges
3. `LocalTranslator` - 26 edges
4. `OfflineModels` - 26 edges
5. `PhotoSelectionView` - 26 edges
6. `Actions` - 20 edges
7. `InlineCamera` - 19 edges
8. `LiveCameraTranslation` - 17 edges
9. `AudioChunks` - 14 edges
10. `TranslationTokenizer` - 10 edges

## Surprising Connections (you probably didn't know these)
- `MainActivity` --references--> `InlineCamera`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/MainActivity.java → app/src/main/java/br/com/tradutor/InlineCamera.java
- `LiveCameraTranslation` --references--> `OfflineModels`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/LiveCameraTranslation.java → app/src/main/java/br/com/tradutor/OfflineModels.java
- `LiveCameraTranslation` --references--> `TravelView`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/LiveCameraTranslation.java → app/src/main/java/br/com/tradutor/TravelView.java
- `MainActivity` --references--> `LiveCameraTranslation`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/MainActivity.java → app/src/main/java/br/com/tradutor/LiveCameraTranslation.java
- `OfflineModels` --references--> `LocalTranslator`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/OfflineModels.java → app/src/main/java/br/com/tradutor/LocalTranslator.java

## Import Cycles
- None detected.

## Communities (15 total, 1 thin omitted)

### Community 0 - "AudioChunks"
Cohesion: 0.13
Nodes (12): AudioChunks, Decoder, Pattern, AudioFiles, ByteBuffer, Context, Pcm, AudioChunksTest (+4 more)

### Community 1 - "TravelView"
Cohesion: 0.07
Nodes (23): Activity, Actions, Bitmap, View, Language, DUTCH, ENGLISH, FRENCH (+15 more)

### Community 2 - "LocalTranslator"
Cohesion: 0.09
Nodes (14): BooleanSupplier, ByteBuffer, Pattern, LocalTranslator, TranslationTokenizer, ByteBuffer, Test, TranslationTest (+6 more)

### Community 3 - "OfflineModels"
Cohesion: 0.12
Nodes (9): Override, BooleanSupplier, ByteBuffer, Override, OfflineModels, AssetManager, GeneratedAudio, OfflineRecognizer (+1 more)

### Community 4 - "prepare_models.py"
Cohesion: 0.46
Nodes (7): copy_entry(), download(), main(), prepare_piper(), prepare_translation(), prepare_whisper(), Prepare the local Android build inputs. The installed app uses APK assets.

### Community 5 - "OfflineModelsTest.java"
Cohesion: 0.30
Nodes (6): AccessibilityNodeInfo, Bitmap, Test, OfflineModelsTest, RunWith, Uri

### Community 6 - "PhotoSelectionView"
Cohesion: 0.14
Nodes (10): Bitmap, Canvas, Context, Override, Paint, RectF, Listener, PhotoSelectionView (+2 more)

### Community 7 - "LiveCameraTranslation"
Cohesion: 0.16
Nodes (9): Override, Handler, InputImage, OptIn, OutputTransform, Override, PreviewView, TextRecognizer (+1 more)

### Community 8 - "Tradutor offline para Android"
Cohesion: 0.50
Nodes (3): Compilação e testes, Modelos e créditos, Tradutor offline para Android

### Community 9 - "MainActivity"
Cohesion: 0.08
Nodes (18): AudioPlayer, AudioReader, BitmapLoader, Bitmap, Handler, Override, RectF, TextRecognizer (+10 more)

### Community 11 - "HeroBackground"
Cohesion: 0.13
Nodes (11): HeroBackground, Canvas, Override, Paint, Context, Drawable, View, UiIcons (+3 more)

### Community 12 - "InlineCamera"
Cohesion: 0.23
Nodes (13): InlineCamera, ComponentActivity, InputImage, OptIn, OutputTransform, PreviewView, LiveFrameHandler, ImageAnalysis (+5 more)

### Community 14 - "Microphone"
Cohesion: 0.43
Nodes (3): Microphone, Progress, SuppressLint

## Knowledge Gaps
- **6 isolated node(s):** `DUTCH`, `ENGLISH`, `FRENCH`, `GERMAN`, `Compilação e testes` (+1 more)
  These have ≤1 connection - possible missing edges or undocumented components.
- **1 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `MainActivity` connect `MainActivity` to `TravelView`, `OfflineModels`, `LiveCameraTranslation`, `InlineCamera`, `Microphone`?**
  _High betweenness centrality (0.520) - this node is a cross-community bridge._
- **Why does `TravelView` connect `TravelView` to `MainActivity`, `HeroBackground`, `PhotoSelectionView`, `LiveCameraTranslation`?**
  _High betweenness centrality (0.344) - this node is a cross-community bridge._
- **Why does `OfflineModels` connect `OfflineModels` to `MainActivity`, `LocalTranslator`, `TravelView`, `LiveCameraTranslation`?**
  _High betweenness centrality (0.273) - this node is a cross-community bridge._
- **What connects `DUTCH`, `ENGLISH`, `FRENCH` to the rest of the system?**
  _6 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AudioChunks` be split into smaller, more focused modules?**
  _Cohesion score 0.12561576354679804 - nodes in this community are weakly interconnected._
- **Should `TravelView` be split into smaller, more focused modules?**
  _Cohesion score 0.06783511846802986 - nodes in this community are weakly interconnected._
- **Should `LocalTranslator` be split into smaller, more focused modules?**
  _Cohesion score 0.0919661733615222 - nodes in this community are weakly interconnected._