# Cucer Bank

See what a payment does to your next five months, before you make it.

The app simulates 2,000 ways an account could go. Red sky is money, dark ground is debt, and the horizon is zero. Pick an account, an amount and a day, and watch which futures sink.

<img src="docs/desktop.png" alt="The app on desktop: hundreds of simulated balances against a red sky, some falling below a dark horizon" width="70%"> <img src="docs/phone.png" alt="The same screen on a phone" width="25%">

In the picture, paying €890 today sends 85 of 100 futures below zero. Waiting until 15 February brings that down to 4.

> A demo, not a bank. It connects to no real account and moves no real money. The demo customer is invented, and so are the spending habits behind the simulation. It is not financial advice.

## What you can do

- **Simulate** a payment on any account: today or later, by slider, by typing, or by dragging the sun. A payment that puts more than 5 of 100 futures below zero asks for a second press.
- **Ask what if** income stops, bills go up or you spend less. The answer stands next to your plan as it is now, and changes nothing in it.
- **Weigh a month** on the Balance tab: what comes in against what goes out. Add, change and remove income and bills, and set your usual daily spending.
- **Use your own figures**: open accounts, set their balances and move money between them. They live next to the demo, and neither touches the other.
- **Come back later.** Everything is saved on the device and sent nowhere. What fell due in the meantime is booked on its own day.

<img src="docs/balance.png" alt="The Balance tab: a scale with income on one side and spending on the other, next to the list of monthly items" width="70%">

## The idea in the engine

A naive answer to "what if I pay this, on that day?" walks every day of every future again. That is too slow while a finger is moving.

A payment lowers every later balance by the same amount and changes nothing before it. So a future sinks if either is true:

- it was already below zero before that day, or
- its lowest balance from that day on is smaller than the payment.

Both lows are worked out once. After that, each question is one pass over the futures, and a test checks the shortcut against the slow definition. The same lows, sorted, give **Free to spend**: the largest payment today that keeps 95% of futures above zero.

More choices worth knowing:

- **Same luck, different decision.** The random part is drawn once and knows nothing about salaries or rent. Every payment, plan and what-if is judged under the same luck, so a difference in risk comes from the decision. It also means a slider needs no new random numbers.
- **No false safety at the edge.** A payment can only be tried on days with a full pay cycle after them. Otherwise a late date would look safe only because its worst day was never simulated.
- **Money is whole cents, in a double-entry ledger.** A balance is never stored, only added up, and all balances always sum to zero. Setting a balance by hand adds a visible correction and never edits the history.
- **Nothing is guessed when reading money.** `1.234,56` and `1,234.56` are both understood. `12.3456` is refused.
- **Saved figures are never thrown away.** If a file cannot be read, it is set aside and the app says so.

## Run

| Target | Command |
| :-- | :-- |
| Desktop | `./gradlew :app:run` |
| Web | `./gradlew :app:wasmJsBrowserDevelopmentRun` |
| Mac app | `./gradlew :app:createDistributable` |
| Android | `./gradlew :androidApp:installDebug` |
| iOS | Open `iosApp/iosApp.xcodeproj` in Xcode and run |
| Tests | `./gradlew :engine:jvmTest :app:jvmTest` |

## Layout

- `engine` is plain Kotlin: accounts, ledger, simulation and risk. No screen, no clock.
- `app` holds the screens, shared by Android, iOS, desktop and web through Compose Multiplatform.
- `androidApp` and `iosApp` are thin shells around them.

Fonts: Italiana and Instrument Sans, both under the SIL Open Font License (see `licenses`).
