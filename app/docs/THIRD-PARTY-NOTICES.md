# Third-party notices

What third-party code and models does ChessSnap ship, and under what licence? This file is the
answer. The library table is generated from the dependency graph the build actually resolves,
so a library that is added, removed or upgraded cannot go unrecorded. Regenerate this file with
`./gradlew licenceNotice`; CI runs `./gradlew checkLicenceNotice` and fails when the committed
file no longer matches that graph.

The model section at the end is maintained by hand in `tools/licence-notice/model-notices.md`.
No dependency graph can state where a weight file came from, or which data trained it.

## Libraries shipped in the app

One row per component of the `:app` release runtime classpath: everything the release APK
contains, transitive dependencies included. *Source* is the component's own home page where its
metadata states one, and the place that artefact is published where it does not.

| Component | Version | Licence | Source |
| --- | --- | --- | --- |
| :chess-core | in-tree | Apache-2.0 | this repository |
| androidx.activity:activity | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.activity:activity-compose | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.activity:activity-ktx | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.annotation:annotation-experimental | 1.4.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/annotation#1.4.1 |
| androidx.annotation:annotation-jvm | 1.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/annotation#1.10.0 |
| androidx.appcompat:appcompat | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.appcompat:appcompat-resources | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.arch.core:core-common | 2.2.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| androidx.arch.core:core-runtime | 2.2.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| androidx.autofill:autofill | 1.0.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.camera.featurecombinationquery:featurecombinationquery | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera-featurecombinationquery#1.7.0 |
| androidx.camera.viewfinder:viewfinder-core | 1.5.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera-viewfinder#1.5.1 |
| androidx.camera:camera-camera2 | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-camera2-pipe | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-common | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-core | 1.7.0 | Apache-2.0 AND BSD-3-Clause | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-lifecycle | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-video | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-view | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.collection:collection-jvm | 1.6.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/collection#1.6.0 |
| androidx.collection:collection-ktx | 1.6.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/collection#1.6.0 |
| androidx.compose.animation:animation-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.13.0 |
| androidx.compose.animation:animation-core-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.13.0 |
| androidx.compose.foundation:foundation-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.13.0 |
| androidx.compose.foundation:foundation-layout-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.13.0 |
| androidx.compose.material3:material3-android | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0 |
| androidx.compose.material3:material3-ripple-android | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0 |
| androidx.compose.material:material-icons-core-android | 1.7.8 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.8 |
| androidx.compose.material:material-ripple-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material#1.13.0 |
| androidx.compose.runtime:runtime-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-annotation-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-retain-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-saveable-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.ui:ui-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-geometry-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-graphics-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-text-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-unit-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-util-android | 1.13.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.concurrent:concurrent-futures | 1.1.0 | Apache-2.0 | https://developer.android.com/topic/libraries/architecture/index.html |
| androidx.concurrent:concurrent-futures-ktx | 1.1.0 | Apache-2.0 | https://developer.android.com/topic/libraries/architecture/index.html |
| androidx.core:core | 1.19.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.19.0 |
| androidx.core:core-backported-fixes | 1.0.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.0.0 |
| androidx.core:core-ktx | 1.19.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.19.0 |
| androidx.core:core-viewtree | 1.0.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.0.0 |
| androidx.cursoradapter:cursoradapter | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.customview:customview | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.customview:customview-poolingcontainer | 1.0.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/customview#1.0.0 |
| androidx.drawerlayout:drawerlayout | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.emoji2:emoji2 | 1.7.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/emoji2#1.7.0 |
| androidx.exifinterface:exifinterface | 1.4.2 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/exifinterface#1.4.2 |
| androidx.fragment:fragment | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.graphics:graphics-path | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/graphics#1.1.0 |
| androidx.graphics:graphics-shapes-android | 1.0.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/graphics#1.0.1 |
| androidx.interpolator:interpolator | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.lifecycle:lifecycle-common-java8 | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-common-jvm | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata-core | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata-core-ktx | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-process | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-android | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-compose-android | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-ktx-android | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-android | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-ktx | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-savedstate-android | 2.10.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.loader:loader | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.media3:media3-common | 1.9.0 | Apache-2.0 | https://github.com/androidx/media |
| androidx.media3:media3-container | 1.9.0 | Apache-2.0 | https://github.com/androidx/media |
| androidx.media3:media3-muxer | 1.9.0 | Apache-2.0 | https://github.com/androidx/media |
| androidx.navigationevent:navigationevent-android | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/navigationevent#1.1.0 |
| androidx.navigationevent:navigationevent-compose-android | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/navigationevent#1.1.0 |
| androidx.profileinstaller:profileinstaller | 1.4.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/profileinstaller#1.4.0 |
| androidx.savedstate:savedstate-android | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.savedstate:savedstate-compose-android | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.savedstate:savedstate-ktx | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.startup:startup-runtime | 1.1.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/startup#1.1.1 |
| androidx.tracing:tracing-android | 1.3.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/tracing#1.3.0 |
| androidx.tracing:tracing-ktx | 1.3.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/tracing#1.3.0 |
| androidx.vectordrawable:vectordrawable | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.vectordrawable:vectordrawable-animated | 1.1.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.versionedparcelable:versionedparcelable | 1.1.1 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.viewpager:viewpager | 1.0.0 | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.window:window | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/window#1.5.0 |
| androidx.window:window-core-android | 1.5.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/window#1.5.0 |
| com.google.auto.value:auto-value-annotations | 1.6.3 | Apache-2.0 | https://github.com/google/auto |
| com.google.code.findbugs:jsr305 | 3.0.2 | Apache-2.0 | http://findbugs.sourceforge.net/ |
| com.google.dagger:dagger | 2.59 | Apache-2.0 | https://github.com/google/dagger |
| com.google.errorprone:error_prone_annotations | 2.28.0 | Apache-2.0 | https://repo1.maven.org/maven2/com/google/errorprone/error_prone_annotations/2.28.0/ |
| com.google.guava:failureaccess | 1.0.2 | Apache-2.0 | https://github.com/google/guava |
| com.google.guava:guava | 33.3.1-android | Apache-2.0 | https://github.com/google/guava |
| com.google.guava:listenablefuture | 9999.0-empty-to-avoid-conflict-with-guava | Apache-2.0 | https://github.com/google/guava |
| com.google.j2objc:j2objc-annotations | 3.0.0 | Apache-2.0 | https://github.com/google/j2objc/ |
| com.microsoft.onnxruntime:onnxruntime-android | 1.32.0 | MIT | https://microsoft.github.io/onnxruntime/ |
| jakarta.inject:jakarta.inject-api | 2.0.1 | Apache-2.0 | https://github.com/eclipse-ee4j/injection-api |
| javax.inject:javax.inject | 1 | Apache-2.0 | http://code.google.com/p/atinject/ |
| org.checkerframework:checker-qual | 3.43.0 | MIT | https://checkerframework.org/ |
| org.jetbrains.kotlin:kotlin-stdlib | 2.4.20 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlin:kotlin-stdlib-jdk7 | 1.8.0 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlin:kotlin-stdlib-jdk8 | 1.8.0 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlinx:atomicfu-jvm | 0.28.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.atomicfu |
| org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.9.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.9.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-serialization-core-jvm | 1.7.3 | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization |
| org.jetbrains:annotations | 23.0.0 | Apache-2.0 | https://github.com/JetBrains/java-annotations |
| org.jspecify:jspecify | 1.0.0 | Apache-2.0 | http://jspecify.org/ |
| org.opencv:opencv | 4.9.0 | Apache-2.0 | https://opencv.org/ |

## Model weights and training data

No model weights are committed to this repository. The real recogniser reads a photo with two ONNX
files (ADR-0010), and a build supplies them: `tools/recogniser-spike/fetch_models.sh` downloads the
published piece classifier and `export_occupancy_onnx.py` writes the occupancy export, both into
`tools/recogniser-spike/models/`; `syncRecogniserModels` copies them into the APK's `assets/models/`,
and `-Pchesssnap.models.dir=` points a build at them from anywhere else. A build without them answers
every Scan with `FakeBoardRecogniser`, which is what this repository builds unchanged, and
`assembleRelease` refuses to be built at all without them.

This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md) asks for:
what the app reads with, what trained it, and what is ruled out. A weight file that is not recorded
here is not shippable, whatever its repository's top-level licence says. The files themselves are
pinned by SHA-256 in [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), and the build refuses a file that does not
match its pin.

### What a weight file must satisfy

ADR-0001 allows MIT, Apache-2.0, BSD and public domain — nothing else: every dependency, weight file
and training dataset must be usable commercially, free of charge, and without publishing our source.
Provenance counts as much as the weight: **the licence of the data a model was trained on is part of
its licence**, so non-commercial training data rules the weights out even when the weight file itself
is permissively licensed.

### The adopted models

Measured in the spike (`tools/recogniser-spike`, #6); the composition and why it is these two is
recorded in [ADR-0010](../../app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md).

| Model | File, and its pin | Weight licence | Training data | Verdict |
| Occupancy: chesscog's `ResNet.pt`, release 0.1.0 of `georg-wolflein/chesscog` | `occupancy-classifier-int8.onnx`, SHA-256 `f9af3cc11829e4723cbb194b6ddd58abcaa8aadb7804c5755e596506930b635b`, exported by `tools/recogniser-spike/export_occupancy_onnx.py` (dynamic int8; its labels agree with the checkpoint on random tensors and on crops of the fixture photographs, as the script reports) | MIT | "Dataset of Rendered Chess Game State Images", synthetic Blender renders, OSF DOI [`10.17605/OSF.IO/XF3KA`](https://doi.org/10.17605/OSF.IO/XF3KA), **CC BY 4.0** | Clears the non-commercial prohibition. CC BY 4.0 is attribution-only, but it is not in ADR-0001's enumerated set: needs the owner's ruling |
| Piece: zochess's DINOv2-S classifier from `3v3r51nc3/zochess-piece-models` | `zochess-piece-classifier.onnx`, 25 MB int8, SHA-256 `1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e`, from [`classifier/piece_classifier.onnx`](https://huggingface.co/3v3r51nc3/zochess-piece-models/resolve/main/classifier/piece_classifier.onnx) | MIT as the model card states. The repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL-3.0 part is its YOLO11 detector — that file is **not** used and does not ship | Five datasets (credited below) plus the author's own photographs and photographs shared in online chats, which state no licence; base model [`facebook/dinov2-small`](https://huggingface.co/facebook/dinov2-small), Apache-2.0, trained on LVD-142M, an undocumented web corpus | Clears the non-commercial prohibition. Four datasets are CC BY 4.0, outside ADR-0001's enumerated set, and the author's own and chat photographs are undocumented: needs the owner's ruling |

**Open item: the owner decides whether CC BY 4.0 training data is inside ADR-0001's envelope.** This
is the same question the spike raised and it is still unanswered, and no build can answer it: it is a
question for a person. What the build does enforce is that a release never ships a stand-in or a file
nobody pinned — `assembleRelease` refuses without both weights at their pinned hashes — and what this
notice records is what those weights are, what trained them and what is unresolved. Until the ruling
lands, arming a debug build for measurement is the only use the weights have. Do not decide that "CC BY
is close enough".

#### Attribution the training-data licences require

CC BY 4.0 is attribution-only, so shipping the zochess weights means crediting each dataset by name,
creator and source. The occupancy classifier's single dataset is credited in the table above.

| Dataset | Creator, as its page names it | Source | Licence |
| ChessRender360 | mmkoya | https://www.kaggle.com/datasets/mmkoya/chessrender360 | CC BY 4.0 |
| Fenit: Annotated Image Dataset for Fenit | Theo Harjanto, Vincent Oei, Dicky Susanto | https://data.mendeley.com/datasets/wpp9xnbcp6/1 | CC BY 4.0 |
| Chess Piece Detection | tannergi | https://www.kaggle.com/tannergi/chess-piece-detection | CC BY 4.0 |
| chess-recognition | robot-se5uj (a Roboflow workspace, no individual creator named) | https://universe.roboflow.com/robot-se5uj/chess-recognition-onsot | CC BY 4.0 |
| Chess Pieces | Joseph Nelson | https://universe.roboflow.com/joseph-nelson/chess-pieces-new | Public Domain |

The licence text each credit has to link is <https://creativecommons.org/licenses/by/4.0/>. Two gaps
are recorded rather than papered over, and both are part of the open item above: the model card names
no individual creator for the `chess-recognition` dataset, and the author's own photographs and the
photographs shared in online chats have no licence at all, so no attribution can be given for them.

### Ruled out

- **Ultralytics YOLOv5, v8, v11 and v26 — AGPL-3.0, including a model trained from scratch on your own
  data.** Every YOLO-derived chess model is out: distributing AGPL code with the app would require
  publishing our source, and closed commercial use would require a paid Ultralytics Enterprise licence.
  This rules out the YOLO11n detector shipped alongside the zochess classifier, so the Recogniser crops
  the board's squares itself and geometry stays OpenCV (Apache-2.0).
- **ChessReD — CC BY-NC-SA 4.0, non-commercial.** Weights trained on it are out whatever their
  repository says. chesscog's occupancy weights are trained on synthetic renders; ChessReD is only that
  project's evaluation set, which is what keeps them clear of this rule.
- **Research-only, non-commercial, or unlicensed weights**, and any weight whose training data cannot be
  named.

### Before adding a weight file

1. Establish the weight file's licence and the licence of its training data, with a link to each.
2. Ask the owner when either falls outside ADR-0001's enumerated set. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit CC BY
   datasets the way that licence requires: dataset name, creator, source link, licence link.
4. Add its SHA-256 to [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), which is what the build checks it against.
