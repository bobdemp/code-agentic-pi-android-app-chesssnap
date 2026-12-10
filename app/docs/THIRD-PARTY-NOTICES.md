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
| jakarta.inject:jakarta.inject-api | 2.0.1 | Apache-2.0 | https://github.com/eclipse-ee4j/injection-api |
| javax.inject:javax.inject | 1 | Apache-2.0 | http://code.google.com/p/atinject/ |
| org.checkerframework:checker-qual | 3.43.0 | MIT | https://checkerframework.org/ |
| org.jetbrains.kotlin:kotlin-stdlib | 2.4.20 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlinx:atomicfu-jvm | 0.28.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.atomicfu |
| org.jetbrains.kotlinx:kotlinx-coroutines-android | 1.9.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | 1.9.0 | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-serialization-core-jvm | 1.7.3 | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization |
| org.jetbrains:annotations | 23.0.0 | Apache-2.0 | https://github.com/JetBrains/java-annotations |
| org.jspecify:jspecify | 1.0.0 | Apache-2.0 | http://jspecify.org/ |

## Model weights and training data

No model weights ship in this build. Until the real recogniser lands behind the
`BoardRecogniser` seam (ADR-0005), every Scan is answered by `FakeBoardRecogniser`, so the APK
contains code and not model files. This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md)
asks for, and it is kept for the build where weights do ship: what a weight file must satisfy
before it may be added, what has been audited, and what is ruled out. A weight file that is not
recorded here is not shippable, whatever its repository's top-level licence says.

### What a weight file must satisfy

ADR-0001 allows MIT, Apache-2.0, BSD and public domain — nothing else: every dependency, weight
file and training dataset must be usable commercially, free of charge, and without publishing our
source. Provenance counts as much as the weight: **the licence of the data a model was trained on
is part of its licence**, so non-commercial training data rules the weights out even when the
weight file itself is permissively licensed.

### Audited candidates, measured in the spike (`tools/recogniser-spike`)

Neither ships yet. The measurements and the full provenance notes are in
[`tools/recogniser-spike/README.md`](../../tools/recogniser-spike/README.md).

| Model | Weight licence | Training data | Verdict |
| --- | --- | --- | --- |
| zochess DINOv2-S piece classifier, `classifier/piece_classifier.onnx`, 25 MB int8, from `3v3r51nc3/zochess-piece-models` | MIT as the model card states; the repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL part is its detector | ChessRender360 (CC BY 4.0), Fenit (CC BY 4.0), Kaggle "Chess Piece Detection" (CC BY 4.0), Roboflow "chess-recognition" (CC BY 4.0), Roboflow "Chess Pieces" (public domain), and the author's own photographs and photographs shared in online chats, with no stated licence. Base model `facebook/dinov2-small` is Apache-2.0, trained on LVD-142M, an undocumented web corpus | Clears the non-commercial prohibition; four datasets are CC BY 4.0, which is attribution-only but is not in ADR-0001's enumerated set, and the chat photographs are undocumented. Needs the owner's ruling before it ships |
| chesscog piece and occupancy classifiers, `InceptionV3.pt` and `ResNet.pt` from release 0.1.0, from `georg-wolflein/chesscog` | MIT | Synthetic Blender renders, "Dataset of Rendered Chess Game State Images", CC BY 4.0, OSF DOI `10.17605/OSF.IO/XF3KA` | Same CC BY 4.0 question as zochess, with fully documented training data and none of the undocumented photographs |

Open item: the owner decides whether CC BY 4.0 training data is inside ADR-0001's envelope. Until
that is answered, no weight file from either candidate enters a build.

### Ruled out

- **Ultralytics YOLOv5, v8, v11 and v26 — AGPL-3.0, including a model trained from scratch on your
  own data.** Every YOLO-derived chess model is out: distributing AGPL code with the app would
  require publishing our source, and closed commercial use would require a paid Ultralytics
  Enterprise licence. This rules out the YOLO11n detector bundled with zochess's own models, so
  geometry stays OpenCV (Apache-2.0).
- **ChessReD — CC BY-NC-SA 4.0, non-commercial.** Weights trained on it are out whatever their
  repository says. The chesscog weights above are trained on synthetic renders; ChessReD is only
  that project's evaluation set, which is what keeps them clear of this rule.
- **Research-only, non-commercial, or unlicensed weights**, and any weight whose training data
  cannot be named.

### Before adding a weight file

1. Establish the weight file's licence and the licence of its training data, with a link to each.
2. Ask the owner when either falls outside ADR-0001's enumerated set. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit
   CC BY datasets the way that licence requires: dataset name, author, source link, licence link.
4. Only then add it to the build.
