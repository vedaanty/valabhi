# Building and running Valabhi yourself
You need a JDK (17 or newer), the Android SDK, Node.js and a Sarvam API key.

1. In `server/`, run `npm install`, put `SARVAM_API_KEY=your_key` in a file called `.dev.vars`, and run `npx wrangler dev`.
2. In the project folder, run `./gradlew :app:installDebug` with an emulator open. It finds the server on your computer.

To publish your own copy, run `npx wrangler deploy` and `npx wrangler secret put SARVAM_API_KEY` in `server/`, then set `valabhi.server` in `gradle.properties`.

Tests: `./gradlew :core:test`, and `npm test` in `server/`.
