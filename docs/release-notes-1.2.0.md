## Release 1.2.0
PCL 1.2.0 makes voice recognition work on every phone, adds Roman Urdu, Roman Hindi and Spanish commands, and adds a first-run setup and update prompts.

### Highlights
- **Offline voice on every phone.** PCL's own recogniser now works on phones with no Google speech service (custom ROMs such as crDroid, some Vivo and Xiaomi builds) and downloads itself when needed
- **Multi-language.** Install English (US), English (India / Pakistan accent), Hindi / Urdu or Spanish, and run two at once
- **Roman Urdu, Roman Hindi and Spanish commands**, for example "time batao", "torch jalao", "gaana chalao", "enciende la linterna" (Hindi and Urdu script too)
- **New setup wizard**: microphone, voice install, Display over other apps (skippable) and background running
- **Update prompt and notification** when a newer version is on GitHub: tap UPDATE (or the notification) to open the release, or SKIP

### Improvements
- Better recognition on quiet microphones: automatic mic boost, mic source choice, and Google language / accent selection
- Mode 1 and Mode 2 are first in the widget list; default Home widgets are Mode 1, Mode 2, Whisper and Chatbot
- If Google's speech service keeps failing, PCL switches to its offline voice automatically
