# Cucer Bank

See what a payment does to your next five months, before you make it.

The app simulates 2,000 ways your account could go. Red sky is money, dark ground is debt, and the horizon is zero. Pick an amount, drag the sun to a day, and watch which futures sink.

<img src="docs/desktop.png" alt="The app on desktop: hundreds of simulated balances against a red sky, some falling below a dark horizon" width="70%"> <img src="docs/phone.png" alt="The same screen on a phone" width="25%">

In the picture, paying €890 today sends 85 of 100 futures below zero. Waiting until 15 February brings that down to 4.

> A demo, not a bank. The accounts, the people and the money are invented, and so are the spending habits behind the simulation. It is not financial advice.

## The idea in the engine

A naive answer to "what if I pay this, on that day?" walks every day of every future again. That is too slow while a finger is moving.

A payment lowers every later balance by the same amount and changes nothing before it. So a future sinks if either is true:

- it was already below zero before that day, or
- its lowest balance from that day on is smaller than the payment.

Both lows are worked out once. After that, each question is one pass over the futures, and a test checks the shortcut against the slow definition. The same lows, sorted, give **Free to spend**: the largest payment today that keeps 95% of futures above zero.

Three more choices worth knowing:

- **Same futures, different decision.** Every option is judged on the same simulated futures, so a difference in risk comes from the decision, not from luck.
- **No false safety at the edge.** A payment can only be tried on days with a full pay cycle after them. Otherwise a late date would look safe only because its worst day was never simulated.
- **Money is whole cents, in a double-entry ledger.** A balance is never stored, only added up, and all balances always sum to zero.

## Run

| Target | Command |
| :-- | :-- |
| Desktop | `./gradlew :app:run` |
| Web | `./gradlew :app:wasmJsBrowserDevelopmentRun` |
| Android | `./gradlew :androidApp:installDebug` |
| iOS | Open `iosApp/iosApp.xcodeproj` in Xcode and run |
| Tests | `./gradlew :engine:jvmTest :app:jvmTest` |

## Layout

- `engine` is plain Kotlin: ledger, simulation and risk. No screen, no clock.
- `app` holds the screens, shared by Android, iOS, desktop and web through Compose Multiplatform.
- `androidApp` and `iosApp` are thin shells around them.

Fonts: Italiana and Instrument Sans, both under the SIL Open Font License (see `licenses`).
