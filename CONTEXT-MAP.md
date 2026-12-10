# Context Map

Two contexts share this repository. They do not share code.

## Contexts

- [Agentic Pi Loop](./CONTEXT.md): the shell tool that drives pi through one GitHub issue at a time, and archives what the session did.
- [ChessSnap](./app/CONTEXT.md): the Android app that reads a chess position from a photo, lets its owner correct it, and exports it.

## Relationships

- **No shared code, no shared vocabulary.** The Loop is the developer's tool for working this repository; ChessSnap is the product. A word such as "Session" or "Archive" means a Loop concept and never a ChessSnap one, and vice versa.
- **The Loop works ChessSnap's Issues.** That is the whole of the connection: ChessSnap is a Target repo, and nothing in the app calls or ships the Loop.
