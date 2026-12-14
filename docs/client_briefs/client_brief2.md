# Product Spec

# Business
It seems the app is having trouble reconising the pieces

Given that you need to support physical boards, digital boards, photographs, live video and move tracking, I'd recommend a hybrid recognition system rather than relying on one YOLO model.

In fact, there's a particularly interesting architecture for this: use different recognition pipelines for physical and digital boards, but have both produce the same chess position representation.

1. Recommended architecture

Android chess recognition system

Android camera / image import / screenshot

Physical board - OpenCV (Board corners, perspective correction and piece detection)

Digital board - Image processing = Grid detection, square extraction and piece classification

Shared neural network recognition - 12 chess pieces + empty square ONNX Runtime Mobile 

Chess position reconstruction - FEN 64 squares translated into a chess position

Move tracking and chess rules Position comparison · legal moves · move history · PGN

2. The models I'd recommend

I would actually avoid making YOLO the main recognition model.

The MobileNetV3 architecture and its core components. | Download Scientific Diagram

MobileNetV3-Small

My first choice- Classifies individual chess squares.
- Very lightweight.
- Can be trained for 13 classes.
- Can be exported to ONNX.
- Suitable for on-device inference.

opencv - Find outer checkerboard corners - Stack Overflow

YOLOX-Nano or a small corner detector

- Optional for physical board corner detection.
- Helps locate boards photographed at angles.
- Not necessary for digital screenshots.
- Check the individual model and weight licence.

The important distinction is that MobileNet classifies the contents of each square, whereas a YOLO-style detector locates objects in the whole image.

For chess, knowing which of the 64 squares contains a piece is particularly useful.

3. Important: use two different classifiers

I would actually improve the architecture slightly for your requirements.

Physical chessboards

Desert Gold Staunton Series Wooden Chess Pieces in Sheesham & Boxwood- 4.0" King | eBay

ebay.com (https://www.ebay.com/itm/325158668524?utm_source=chatgpt.com)

Use:

- OpenCV for board geometry and perspective.
- A small board-corner detection model.
- A piece detector to find the physical pieces.
- MobileNetV3-Small to identify each detected piece.

Why? Physical pieces are three-dimensional and can overlap neighbouring squares. Detecting their locations in the original photograph before perspective correction is often more reliable.

Digital chessboards

Onde jogar xadrez online?

buscape.com.br (https://www.buscape.com.br/jogos-de-tabuleiro-board-games/conteudo/onde-jogar-xadrez-online?utm_source=chatgpt.com)

Use:

- OpenCV to locate the board grid.
- Extract all 64 squares.
- A 13-class CNN to classify each square.

Why? Digital boards are flat, so you don't need object detection. You just need to recognise the contents of each square.


There is an existing project that demonstrates almost exactly this architecture: Let It Chessify (https://github.com/shivanshbtr/Let-It-Chessify?utm_source=chatgpt.com).

It uses separate physical and digital pipelines, small ONNX classifiers, board detection and FEN reconstruction. Its repository declares MIT licensing, but it uses Ultralytics YOLOv8 for some detection tasks. You should not assume the repository's MIT licence overrides the licences of those dependencies or pretrained weights.

4. Android technology stack

This is what I'd choose for a proprietary Android application.

Component | Technology | Licence
Image processing | OpenCV 4.5+ | Apache 2.0
Neural network | Custom MobileNetV3-Small | Depends on implementation
Model runtime | ONNX Runtime | MIT
Model training | PyTorch / torchvision | BSD-style
Camera | Android CameraX | Apache 2.0
Chess recognition output | Custom FEN builder | Your code

Sources: OpenCV licence (https://opencv.org/license/?utm_source=chatgpt.com), ONNX Runtime licence (https://github.com/microsoft/onnxruntime?utm_source=chatgpt.com) and Torchvision licence (https://github.com/pytorch/vision/blob/main/LICENSE?utm_source=chatgpt.com).


# Technical
- Notes above


# Definition of Done
- The app running on a virtualised android phone.
- The ability to test the functionality
- An APK to install on the phone initially
