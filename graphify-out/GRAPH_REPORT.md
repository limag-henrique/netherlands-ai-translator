# Graph Report - tradutor  (2026-12-26)

## Corpus Check
- 21 files · ~15,614 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 387 nodes · 950 edges · 14 communities (13 shown, 1 thin omitted)
- Extraction: 90% EXTRACTED · 10% INFERRED · 0% AMBIGUOUS · INFERRED: 93 edges (avg confidence: 0.8)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- AudioChunks
- TravelView
- LocalTranslator
- OfflineModels
- prepare_models.py
- OfflineModelsTest.java
- PhotoSelectionView
- Tradutor offline para Android
- MainActivity
- HeroBackground
- InlineCamera
- Microphone
- ImageEnhancer

## God Nodes (most connected - your core abstractions)
1. `MainActivity` - 64 edges
2. `TravelView` - 57 edges
3. `LocalTranslator` - 29 edges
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
- `LiveCameraTranslation` --references--> `TravelView`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/LiveCameraTranslation.java → app/src/main/java/br/com/tradutor/TravelView.java
- `MainActivity` --references--> `LiveCameraTranslation`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/MainActivity.java → app/src/main/java/br/com/tradutor/LiveCameraTranslation.java
- `OfflineModels` --references--> `LocalTranslator`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/OfflineModels.java → app/src/main/java/br/com/tradutor/LocalTranslator.java
- `MainActivity` --references--> `Microphone`  [EXTRACTED]
  app/src/main/java/br/com/tradutor/MainActivity.java → app/src/main/java/br/com/tradutor/Microphone.java

## Import Cycles
- None detected.

## Communities (14 total, 1 thin omitted)

### Community 0 - "AudioChunks"
Cohesion: 0.12
Nodes (13): AudioChunks, Decoder, Pattern, AudioFiles, ByteBuffer, Context, Pcm, AudioChunksTest (+5 more)

### Community 1 - "TravelView"
Cohesion: 0.07
Nodes (22): Activity, Actions, View, Language, DUTCH, ENGLISH, FRENCH, GERMAN (+14 more)

### Community 2 - "LocalTranslator"
Cohesion: 0.09
Nodes (14): BooleanSupplier, ByteBuffer, Pattern, LocalTranslator, TranslationTokenizer, ByteBuffer, Test, TranslationTest (+6 more)

### Community 3 - "OfflineModels"
Cohesion: 0.09
Nodes (17): Handler, InputImage, OptIn, OutputTransform, Override, PreviewView, TextRecognizer, LiveCameraTranslation (+9 more)

### Community 4 - "prepare_models.py"
Cohesion: 0.46
Nodes (7): copy_entry(), download(), main(), prepare_piper(), prepare_translation(), prepare_whisper(), Prepare the local Android build inputs. The installed app uses APK assets.

### Community 5 - "OfflineModelsTest.java"
Cohesion: 0.35
Nodes (5): Bitmap, Test, View, OfflineModelsTest, RunWith

### Community 6 - "PhotoSelectionView"
Cohesion: 0.12
Nodes (11): Bitmap, Canvas, Context, Override, Paint, RectF, Listener, PhotoSelectionView (+3 more)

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
Cohesion: 0.18
Nodes (14): InlineCamera, ComponentActivity, InputImage, OptIn, OutputTransform, Override, PreviewView, LiveFrameHandler (+6 more)

### Community 14 - "Microphone"
Cohesion: 0.43
Nodes (3): Microphone, Progress, SuppressLint

## Knowledge Gaps
- **6 isolated node(s):** `DUTCH`, `ENGLISH`, `FRENCH`, `GERMAN`, `Compilação e testes` (+1 more)
  These have ≤1 connection - possible missing edges or undocumented components.
- **1 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `MainActivity` connect `MainActivity` to `TravelView`, `OfflineModels`, `InlineCamera`, `Microphone`?**
  _High betweenness centrality (0.497) - this node is a cross-community bridge._
- **Why does `TravelView` connect `TravelView` to `HeroBackground`, `MainActivity`, `OfflineModels`, `PhotoSelectionView`?**
  _High betweenness centrality (0.342) - this node is a cross-community bridge._
- **Why does `OfflineModels` connect `OfflineModels` to `MainActivity`, `LocalTranslator`, `TravelView`?**
  _High betweenness centrality (0.281) - this node is a cross-community bridge._
- **What connects `DUTCH`, `ENGLISH`, `FRENCH` to the rest of the system?**
  _6 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AudioChunks` be split into smaller, more focused modules?**
  _Cohesion score 0.12183908045977011 - nodes in this community are weakly interconnected._
- **Should `TravelView` be split into smaller, more focused modules?**
  _Cohesion score 0.0712280701754386 - nodes in this community are weakly interconnected._
- **Should `LocalTranslator` be split into smaller, more focused modules?**
  _Cohesion score 0.08571428571428572 - nodes in this community are weakly interconnected._