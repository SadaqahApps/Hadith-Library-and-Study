# Hadith Library (Android)

Native Android application for Islamic Hadith research, reading, Arabic/English search, memorisation, and verified quiz study, built with Kotlin, Jetpack Compose, Material Design 3, and Room.

## Key Features
- **Collections, Books & Chapters**: Hierarchical Hadith library browser with full provenance metadata (collection, book, chapter, Arabic/English text, narrator, and scholarly grading).
- **Offline Dataset Import**: Import curated Hadith JSON datasets via the system file picker or direct JSON paste (`HadithDatasetImporter`).
- **Diacritic-Tolerant Search**: Search across Arabic (normalized via `ArabicTextNormalizer`), English translation, narrator, and reference number with grading and collection filters.
- **Study Tools**: Bookmarks, personal notes, nested study folders, word-masking memorisation mode, and strictly source-verified multiple-choice quizzes.
- **Typography & Appearance**: Bundled serif and Arabic typefaces (`Lora`, `Plus Jakarta Sans`, `Noto Naskh Arabic`, `Noto Sans Arabic`, `Amiri`) with adjustable reading sizes and light/dark/emerald themes.

## Build & Test
- Build debug APK: `./gradlew assembleDebug`
- Run JVM unit tests: `./gradlew :app:testDebugUnitTest`
