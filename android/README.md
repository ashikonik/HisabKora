# HisabKora — Android module

Slice 1. The minimum end-to-end loop: **manual entry → Room → dashboard list**.

## What's here

```
app/
├── src/main/java/com/hisabkora/app/
│   ├── HisabKoraApp.kt              # @HiltAndroidApp
│   ├── core/di/CoreModule.kt        # Clock injection
│   ├── data/
│   │   ├── db/{TransactionEntity,TransactionDao,HisabKoraDatabase}.kt
│   │   ├── mapper/TransactionMappers.kt
│   │   ├── repo/RoomTransactionRepository.kt
│   │   └── di/{DataModule,RepositoryModule}.kt
│   ├── domain/
│   │   ├── model/{Transaction,TransactionKind}.kt
│   │   └── repo/TransactionRepository.kt
│   └── presentation/
│       ├── MainActivity.kt
│       ├── navigation/HisabKoraNavHost.kt
│       ├── theme/Theme.kt
│       ├── util/Money.kt
│       ├── dashboard/{DashboardUiState,DashboardViewModel,DashboardScreen}.kt
│       └── entry/{EntryUiState,EntryViewModel,EntryScreen}.kt
├── src/main/res/...                 # strings, theme, icons, backup rules
├── src/test/java/...                # unit tests (JVM + Robolectric Room)
└── build.gradle.kts
```

## What's intentionally **not** here

- **No `READ_SMS` / `RECEIVE_SMS`** — those are added in Slice 4 (sideload-only build).
- **No `INTERNET` / network** — Sync arrives in Slice 3.
- **No `CAMERA`** — Receipt OCR is Slice 2.
- **No Release variant signing config** — `assembleDebug` is the only build target
  used in Slice 1.

## Architecture notes

- **Clean layering.** `domain` is pure Kotlin. `data` depends only on `domain` +
  Room. `presentation` depends on `domain` + Compose. `app` wires them via Hilt.
- **Money is signed minor units**, not doubles. Income → positive, expense →
  negative, so the balance is a plain SQL `SUM(amount_minor)`.
- **DAO returns `Flow`.** Compose reads it with `collectAsStateWithLifecycle`, so
  the dashboard updates without manual refresh.
- **`Clock` is injected.** Tests get a fixed clock; production gets `Clock.systemUTC()`.

## Build & run

Once the toolchain script in `scripts/install-android-toolchain.sh` has run and the
Gradle wrapper is in place (see top-level `README.md`):

```sh
# In this directory, with ANDROID_HOME exported:
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

To install on the running emulator:

```sh
./gradlew :app:installDebug
adb shell am start -n com.hisabkora.app.debug/com.hisabkora.app.presentation.MainActivity
```

To open it manually: launch *"HisabKora"* from the emulator's app drawer, or:

```sh
adb shell monkey -p com.hisabkora.app.debug -c android.intent.category.LAUNCHER 1
```

## What's next (Slice 2)

CameraX + ML Kit text recognition → regex for merchant / date / total →
confirm-dialog → Room. The data layer doesn't change; a new `EntryViewModel`
variant writes OCR-extracted rows.