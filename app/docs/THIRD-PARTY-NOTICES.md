# Third-party notices

What third-party code and models does ChessSnap ship, and under what licence? This file is the
answer. The library table is generated from the dependency graph the build actually resolves,
so a library that is added or removed cannot go unrecorded, and a licence that changes is
never silent. Regenerate this file with `./gradlew licenceNotice`; CI runs `./gradlew checkLicenceNotice` and fails when the
committed file no longer matches that graph.

The model section at the end is maintained by hand in `tools/licence-notice/model-notices.md`.
No dependency graph can state where a weight file came from, or which data trained it.

## Libraries shipped in the app

One row per component of the `:app` release runtime classpath: everything the release APK
contains, transitive dependencies included. A row names the package and the licence it ships
under, and not the version it resolved at: the version is the build's business, the licence is
this notice's. *Source* is the component's own home page where its metadata states one, and
the place that artefact is published where it does not.

| Component | Licence | Source |
| --- | --- | --- |
| :chess-core | Apache-2.0 | this repository |
| androidx.activity:activity | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.activity:activity-compose | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.activity:activity-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/activity#1.13.0 |
| androidx.annotation:annotation-experimental | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/annotation#1.4.1 |
| androidx.annotation:annotation-jvm | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/annotation#1.10.0 |
| androidx.appcompat:appcompat | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.appcompat:appcompat-resources | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.arch.core:core-common | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| androidx.arch.core:core-runtime | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| androidx.autofill:autofill | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.camera.featurecombinationquery:featurecombinationquery | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera-featurecombinationquery#1.7.0 |
| androidx.camera.viewfinder:viewfinder-core | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera-viewfinder#1.5.1 |
| androidx.camera:camera-camera2 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-camera2-pipe | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-common | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-core | Apache-2.0 AND BSD-3-Clause | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-lifecycle | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-video | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.camera:camera-view | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/camera#1.7.0 |
| androidx.collection:collection-jvm | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/collection#1.6.0 |
| androidx.collection:collection-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/collection#1.6.0 |
| androidx.compose.animation:animation-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.13.0 |
| androidx.compose.animation:animation-core-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.13.0 |
| androidx.compose.foundation:foundation-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.13.0 |
| androidx.compose.foundation:foundation-layout-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.13.0 |
| androidx.compose.material3:material3-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0 |
| androidx.compose.material3:material3-ripple-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material3#1.5.0 |
| androidx.compose.material:material-icons-core-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.8 |
| androidx.compose.material:material-ripple-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-material#1.13.0 |
| androidx.compose.runtime:runtime-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-annotation-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-retain-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.runtime:runtime-saveable-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.13.0 |
| androidx.compose.ui:ui-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-geometry-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-graphics-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-text-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-unit-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.compose.ui:ui-util-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.13.0 |
| androidx.concurrent:concurrent-futures | Apache-2.0 | https://developer.android.com/topic/libraries/architecture/index.html |
| androidx.concurrent:concurrent-futures-ktx | Apache-2.0 | https://developer.android.com/topic/libraries/architecture/index.html |
| androidx.core:core | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.19.0 |
| androidx.core:core-backported-fixes | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.0.0 |
| androidx.core:core-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.19.0 |
| androidx.core:core-viewtree | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/core#1.0.0 |
| androidx.cursoradapter:cursoradapter | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.customview:customview | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.customview:customview-poolingcontainer | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/customview#1.0.0 |
| androidx.drawerlayout:drawerlayout | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.emoji2:emoji2 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/emoji2#1.7.0 |
| androidx.exifinterface:exifinterface | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/exifinterface#1.4.2 |
| androidx.fragment:fragment | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.graphics:graphics-path | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/graphics#1.1.0 |
| androidx.graphics:graphics-shapes-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/graphics#1.0.1 |
| androidx.interpolator:interpolator | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.lifecycle:lifecycle-common-java8 | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-common-jvm | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata-core | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-livedata-core-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-process | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-compose-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-runtime-ktx-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.lifecycle:lifecycle-viewmodel-savedstate-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.10.0 |
| androidx.loader:loader | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.media3:media3-common | Apache-2.0 | https://github.com/androidx/media |
| androidx.media3:media3-container | Apache-2.0 | https://github.com/androidx/media |
| androidx.media3:media3-muxer | Apache-2.0 | https://github.com/androidx/media |
| androidx.navigationevent:navigationevent-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/navigationevent#1.1.0 |
| androidx.navigationevent:navigationevent-compose-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/navigationevent#1.1.0 |
| androidx.profileinstaller:profileinstaller | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/profileinstaller#1.4.0 |
| androidx.savedstate:savedstate-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.savedstate:savedstate-compose-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.savedstate:savedstate-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/savedstate#1.5.0 |
| androidx.startup:startup-runtime | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/startup#1.1.1 |
| androidx.tracing:tracing-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/tracing#1.3.0 |
| androidx.tracing:tracing-ktx | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/tracing#1.3.0 |
| androidx.vectordrawable:vectordrawable | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.vectordrawable:vectordrawable-animated | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| androidx.versionedparcelable:versionedparcelable | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.viewpager:viewpager | Apache-2.0 | http://developer.android.com/tools/extras/support-library.html |
| androidx.window:window | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/window#1.5.0 |
| androidx.window:window-core-android | Apache-2.0 | https://developer.android.com/jetpack/androidx/releases/window#1.5.0 |
| com.google.auto.value:auto-value-annotations | Apache-2.0 | https://github.com/google/auto |
| com.google.code.findbugs:jsr305 | Apache-2.0 | http://findbugs.sourceforge.net/ |
| com.google.dagger:dagger | Apache-2.0 | https://github.com/google/dagger |
| com.google.errorprone:error_prone_annotations | Apache-2.0 | https://repo1.maven.org/maven2/com/google/errorprone/error_prone_annotations/2.28.0/ |
| com.google.guava:failureaccess | Apache-2.0 | https://github.com/google/guava |
| com.google.guava:guava | Apache-2.0 | https://github.com/google/guava |
| com.google.guava:listenablefuture | Apache-2.0 | https://github.com/google/guava |
| com.google.j2objc:j2objc-annotations | Apache-2.0 | https://github.com/google/j2objc/ |
| com.microsoft.onnxruntime:onnxruntime-android | MIT | https://microsoft.github.io/onnxruntime/ |
| jakarta.inject:jakarta.inject-api | Apache-2.0 | https://github.com/eclipse-ee4j/injection-api |
| javax.inject:javax.inject | Apache-2.0 | http://code.google.com/p/atinject/ |
| org.checkerframework:checker-qual | MIT | https://checkerframework.org/ |
| org.jetbrains.kotlin:kotlin-stdlib | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlin:kotlin-stdlib-jdk7 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlin:kotlin-stdlib-jdk8 | Apache-2.0 | https://kotlinlang.org/ |
| org.jetbrains.kotlinx:atomicfu-jvm | Apache-2.0 | https://github.com/Kotlin/kotlinx.atomicfu |
| org.jetbrains.kotlinx:kotlinx-coroutines-android | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| org.jetbrains.kotlinx:kotlinx-serialization-core-jvm | Apache-2.0 | https://github.com/Kotlin/kotlinx.serialization |
| org.jetbrains:annotations | Apache-2.0 | https://github.com/JetBrains/java-annotations |
| org.jspecify:jspecify | Apache-2.0 | http://jspecify.org/ |
| org.opencv:opencv | Apache-2.0 | https://opencv.org/ |

## Model weights and training data

The real recogniser reads a photo with three ONNX models (ADR-0010, ADR-0019), and **all are committed** at
`tools/recogniser-spike/models/`. `syncRecogniserModels` checks each against its SHA-256 pin in
[`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv) and copies all of them into every variant's
`assets/models/`, so a fresh clone's debug build and the release the owner installs are armed by
construction: `requireArmedDebugApk` reads the packaged debug APK and fails a build that does not carry
them, `assembleRelease` refuses to be made without them, and `-Pchesssnap.models.dir=` points a
build at a directory of the same pinned files from anywhere else.

A build that carries no weights — a checkout whose committed files were lost, or one pointed at a
directory that has none — still answers every Scan, with `FakeBoardRecogniser`'s scripted board, and
Confirm now says on screen that the board is a stand-in rather than a read. A mis-provisioned APK is
therefore visible to whoever installs it, and cannot be mistaken for a recogniser that reads nothing.

This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md) asks for:
what the app reads with, what trained it, and what is ruled out. A weight file that is not recorded
here is not shippable, whatever its repository's top-level licence says. The files themselves are
pinned by SHA-256 in [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), and the build
refuses a file that does not match its pin.

### What a weight file must satisfy

ADR-0001, as amended by [ADR-0015](../../app/docs/adr/0015-cc-by-training-data-and-training-our-own-models.md),
allows MIT, Apache-2.0, BSD, public domain and CC BY 4.0 training data — nothing else: every
dependency, weight file and training dataset must be usable commercially, free of charge, and without
publishing our source. Provenance counts as much as the weight: **the licence of the data a model was
trained on is part of its licence**, so non-commercial training data rules the weights out even when
the weight file itself is permissively licensed, and CC BY 4.0 is admissible only with the attribution
its training data requires.

### The models the Recogniser ships

The two classifiers were measured in the spike (`tools/recogniser-spike`, #6), and why they are these two
is recorded in [ADR-0010](../../app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md). The
corner model is ours, and why it is trained rather than tuned is
[ADR-0019](../../app/docs/adr/0019-corner-finding-is-trained-with-a-classical-fallback.md).

| Model | File, and its pin | Weight licence | Training data | Verdict |
| Occupancy: chesscog's `ResNet.pt`, release 0.1.0 of `georg-wolflein/chesscog` | `occupancy-classifier-int8.onnx`, SHA-256 `f9af3cc11829e4723cbb194b6ddd58abcaa8aadb7804c5755e596506930b635b`, exported by `tools/recogniser-spike/export_occupancy_onnx.py` from [`occupancy_classifier.zip`](https://github.com/georg-wolflein/chesscog/releases/download/0.1.0/occupancy_classifier.zip) (dynamic int8; its labels agree with the checkpoint on random tensors and on crops of the fixture photographs, as the script reports) | MIT | "Dataset of Rendered Chess Game State Images", synthetic Blender renders, OSF DOI [`10.17605/OSF.IO/XF3KA`](https://doi.org/10.17605/OSF.IO/XF3KA), **CC BY 4.0** | Ships: MIT weights, and the owner's ruling admits CC BY 4.0 training data with the attribution below |
| Piece: zochess's DINOv2-S classifier from `3v3r51nc3/zochess-piece-models` | `zochess-piece-classifier.onnx`, 25 MB int8, SHA-256 `1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e`, from [`classifier/piece_classifier.onnx`](https://huggingface.co/3v3r51nc3/zochess-piece-models/resolve/main/classifier/piece_classifier.onnx) | MIT as the model card states. The repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL-3.0 part is its YOLO11 detector — that file is **not** used and does not ship | Five datasets (credited below) plus the author's own photographs and photographs shared in online chats, which state no licence; base model [`facebook/dinov2-small`](https://huggingface.co/facebook/dinov2-small), Apache-2.0, trained on LVD-142M, an undocumented web corpus | Ships: MIT weights, four CC BY 4.0 datasets and one public-domain set carry the attribution below; the author's own and chat photographs stay an undocumented caveat, recorded rather than papered over |
| Corner: our own four-corner model, trained by [`tools/corner-model/train.py`](../../tools/corner-model/train.py) | `corner-model.onnx`, 2.3 MB, SHA-256 `1c8074d1fca822dcdd728a930a673f78733109cfacffe838df0779f3dfe5da09`, exported to ONNX opset 17 from a PyTorch/torchvision model (128×128 RGB input; four corners and a confidence) | Our own weights, shipped under this repository's Apache-2.0 licence. Trained from scratch with PyTorch/torchvision only: no Ultralytics, no YOLO weights, no third-party chess artwork | 10,000 synthetic perspective warps generated from the six spike fixture photographs, which are all Wikimedia Commons images by Wilfredo Rodríguez (Wilfredor) under **CC0 1.0**; the warps are ours. The owner's photograph is not used: it is measurement-only (ADR-0018) | Ships: our own weights, trained only on public-domain photographs and our own synthesis |

**The ruling: CC BY 4.0 training data is inside ADR-0001's envelope**
([ADR-0015](../../app/docs/adr/0015-cc-by-training-data-and-training-our-own-models.md)). What ADR-0001
actually prohibited was non-commercial data, and CC BY 4.0 has no non-commercial clause: it asks for
attribution, which this notice gives, dataset by dataset, below. That ruling is what makes the two
classifier files shippable and lets them ship in every build rather than only in a debug build armed by hand.

**The caveat that remains** is not a licence problem ADR-0015 can settle. The piece classifier's model
card names the author's own photographs and photographs shared in online chats, with no per-image
licence, so no attribution can be given for that part of its training data. It is recorded here rather
than resolved: replacing that classifier with weights whose data is fully documented — including ones
we train ourselves, which ADR-0015 puts in scope — is the way to close it.

#### The corner model

The corner model is **our own**, not adopted from anyone. It is a small convolutional network that
regresses the board's four corners and a confidence from a photo; the Recogniser consults it first and
falls back to the classical detector when it is unsure (ADR-0019). It was trained by
[`tools/corner-model/train.py`](../../tools/corner-model/train.py) with PyTorch/torchvision and exported
to ONNX; the training tool has no Ultralytics dependency, so no YOLO weights and no AGPL-3.0 code are
involved, and no third-party chess artwork was used.

Its training data is **synthetic perspective warps of the six committed fixture photographs**: each epoch
samples a random homography onto a plausible board outline, labels the corners the warp moved the board's
own corners to, and adds colour, blur, noise and JPEG variation. The photographs are the spike's fixtures
(`tools/recogniser-spike/fixtures/`), all published by Wilfredo Rodríguez (Wilfredor) on Wikimedia
Commons under **CC0 1.0**, which asks for no attribution; they are credited here anyway, with the
fixture's recorded source, because provenance is part of what makes a weight file shippable:

| Fixture | Author | Source | Licence |
| `01-top-view.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Chess_game_Staunton_No._6_top_view.jpg | CC0 1.0 |
| `02-perfil-view-5-empty.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Chess_game_Staunton_No._6_perfil_view_5.jpg | CC0 1.0 |
| `03-perfil-view-6.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Chess_game_Staunton_No._6_perfil_view_6.jpg | CC0 1.0 |
| `04-perfil-view-8.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Chess_game_Staunton_No._6_perfil_view_8.jpg | CC0 1.0 |
| `05-perfil-view-9-e4.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Chess_game_Staunton_No._6_perfil_view_9.jpg | CC0 1.0 |
| `06-fianchetto.jpg` | Wilfredo Rodríguez (Wilfredor) | https://commons.wikimedia.org/wiki/File:Modern_Fianchetto_Setup._Chess_game_Staunton_No._6.jpg | CC0 1.0 |

Every photograph above is licensed under the [CC0 1.0 Universal public-domain dedication](https://creativecommons.org/publicdomain/zero/1.0/).
The model's only change to the photographs is the synthetic perspective warp used to make a training
example; the fixtures themselves are not modified in the repository. The owner's photograph is **not** in
the training data: its provenance is `measurement-only`, and only a fixture in
`OwnerFixtures.trainable` may train a model (ADR-0018).

#### Attribution the training-data licences require

CC BY 4.0 is attribution-only, so shipping the zochess weights means crediting each dataset by name,
creator and source. The occupancy classifier's single dataset is credited in the table above.

| Dataset | Creator, as its page names it | Source | Licence |
| ChessRender360 | mmkoya | https://www.kaggle.com/datasets/mmkoya/chessrender360 | CC BY 4.0 |
| Fenit: Annotated Image Dataset for Fenit | Theo Harjanto, Vincent Oei, Dicky Susanto | https://data.mendeley.com/datasets/wpp9xnbcp6/1 | CC BY 4.0 |
| Chess Piece Detection | tannergi | https://www.kaggle.com/datasets/tannergi/chess-piece-detection | CC BY 4.0 |
| chess-recognition | robot-se5uj (a Roboflow workspace, no individual creator named) | https://universe.roboflow.com/robot-se5uj/chess-recognition-onsot | CC BY 4.0 |
| Chess Pieces | Joseph Nelson | https://universe.roboflow.com/joseph-nelson/chess-pieces-new | Public Domain |

Every CC BY 4.0 item above is licensed under the [Creative Commons Attribution 4.0 International
licence](https://creativecommons.org/licenses/by/4.0/), and that link is the licence text each credit
gives. One gap is recorded rather than filled: the model card names no individual creator for the
`chess-recognition` dataset, so it is credited by the workspace its page names.

CC BY 4.0 also asks that a change to the licensed material be indicated. The piece classifier ships as
its publisher's own int8 ONNX file, unmodified; the occupancy file is chesscog's `ResNet.pt` checkpoint
exported to ONNX and dynamically quantised to int8 by
`tools/recogniser-spike/export_occupancy_onnx.py`, and its labels were checked against the checkpoint.
That export is the one change either file has been through.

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
2. Ask the owner when either falls outside the envelope this notice states. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit CC BY
   datasets the way that licence requires: dataset name, creator, source link, licence link.
4. Add its SHA-256 to [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), which is what the
   build checks it against, and commit the file itself: a pin without the file ships nothing.
