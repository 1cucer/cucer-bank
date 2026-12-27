# Cucer Bank

See what a payment does to your next five months, before you make it.

The app simulates 2,000 ways an account could go. Red sky is money, dark ground is debt, and the horizon is zero. Pick an account, an amount and a day, and watch which futures sink.

<img src="docs/desktop.png" alt="The app on desktop: hundreds of simulated balances against a red sky, some falling below a dark horizon" width="70%"> <img src="docs/phone.png" alt="The same screen on a phone" width="25%">

In the picture, paying €890 today sends 85 of 100 futures below zero. Waiting until 15 February brings that down to 4.

> A demo, not a bank. It connects to no real account and moves no real money. The demo customer is invented, and so are its spending habits. It is not financial advice.

## What you can do

- **Today** says what you can spend until money comes in, warns when more than 5 of 100 futures fall below zero, and puts a remedy next to the warning, with the risk that would remain.
- **Ask** two robots. One explains your figures and tries payments in the simulation. The other answers questions about the app and writes down what you want from its makers. Such a request stays on the device, because the demo has no inbox yet.
- **Goals** have an amount and a day. The app says how many of 100 futures get there, and what to set aside each month if too few do.
- **Simulate** a payment on any account: today or later, at once or in parts. A payment that puts more than 5 of 100 futures below zero asks for a second press. "What if" tries a lost income or higher bills and changes nothing in your plan.
- **Month** weighs what comes in against what goes out.
- **Habits** reads a CSV file from your bank (amounts in euros), finds the bills that come every month, every 3 or 6 months or every year, and learns how you really spend. It asks about large payments it saw only once. Then it grades itself: it goes back in time, forecasts with what was known then, and compares that with what happened.
- **Accounts** holds the invented demo next to your own figures, which never mix. Move money once or every month, and lock the app with Face ID, a fingerprint or the device code on iPhone and on Android 11 or later.
- **Activity** lists the ledger and saves it as a CSV file.

Everything is saved on the device and sent nowhere. What fell due while the app was closed is booked on its own day.

<img src="docs/today.png" alt="The Today tab: a warning with a remedy beside it, and a goal with its odds" width="49%"> <img src="docs/habits.png" alt="The Habits tab: what a statement teaches, and a past forecast drawn against the real balance" width="49%">

## The idea in the engine

A naive answer to "what if I pay this, on that day?" walks every day of every future again. That is too slow while a finger is moving.

A payment lowers every later balance by the same amount and changes nothing before it. So a future sinks if either is true:

- it was already below zero before that day, or
- its lowest balance from that day on is smaller than the payment.

Both lows are worked out once. After that, each question is one pass over the futures, and a test checks the shortcut against the slow definition. The same lows, sorted, give **Free to spend**: the largest payment today that keeps 95% of futures above zero.

More choices worth knowing:

- **Forecasts are graded, not just made.** A 30-day forecast claims to hold 9 times out of 10. On 40 invented people with tidy lives it held 96 times out of 100. On 60 with messier ones (a yearly insurance, a quarterly fee, a week away, an expensive December) it held 91 times. No real person's data has been tested yet, so the app shows each person their own score.
- **A robot that may talk but not calculate.** The language model only understands the question and words the answer. The app works out every payment and says whether it is fine. An answer with a number that the app did not supply is not shown. In one run of 30 questions in English and Romanian, 28 went to the right robot with the right payment and in the right language. The model can still use a true number wrongly, so the app's own sentence stands beside every payment it tried.
- **A living sky.** Lights travel along the simulated futures, and a payment sends a wave across them. It follows the device's reduced-motion setting and rests after 30 seconds without a touch.
- **Rare bills are not forgotten.** A bill paid once a year cannot be recognised before it was seen twice. Until the statements cover a full year, the forecast leaves room for bills it has not met.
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

## The language model

On a computer, the robots use [Ollama](https://ollama.com) with a Qwen 3 model, such as `ollama pull qwen3:14b` (9 GB). They were tried with that one. The app speaks only to Ollama on the same computer and never uses its cloud models. It downloads nothing by itself. On phones, on the web and on computers without such a model, the robots give prepared answers without AI.

To put the 30 questions to your own model: `CUCER_BANK_ASK=1 ./gradlew :app:jvmTest --tests '*RealModel*' -i`

## Layout

- `engine` is plain Kotlin: accounts, ledger, simulation and risk. No screen, no clock.
- `app` holds the screens, shared by Android, iOS, desktop and web through Compose Multiplatform.
- `androidApp` and `iosApp` are thin shells around them.

Fonts: Italiana and Instrument Sans, both under the SIL Open Font License (see `licenses`).
