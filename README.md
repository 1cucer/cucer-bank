# Cucer Bank

See what a payment does to your next five months, before you make it.

The app simulates 2,000 ways an account could go. Red sky is money, dark ground is debt, and the horizon is zero. Pick an account, an amount and a day, and watch which futures sink.

<img src="docs/desktop.png" alt="The app on desktop: hundreds of simulated balances against a red sky, some falling below a dark horizon" width="70%"> <img src="docs/phone.png" alt="The same screen on a phone" width="25%">

In the picture, paying €890 today sends 66 of 100 futures below zero. Waiting until 15 March brings that down to 1.

> A demo, not a bank. It connects to no real account and moves no real money. The demo customer is invented, and so are its spending habits. It is not financial advice.

## What you can do

The first screen asks one question: **Can I pay for it?** Type a price and it answers. Four sections are in sight, and the rest is one step away under More.

- **Today** answers that question, says what you can spend until money comes in, warns when an account may run low, and puts a remedy next to the warning, with the risk that would remain. Your own figures start with five fields. Once a week it asks whether your balance is still right.
- **Simulate** a payment on any account: today or later, at once or in parts. A risky payment asks for a second press. "What if" tries a lost income or higher bills and changes nothing in your plan.
- **Ask** two robots. One explains your figures and tries payments in the simulation. The other answers questions about the app and writes down what you want from its makers. Such a request stays on the device, because the demo has no inbox yet.
- **Goals** have an amount and a day. The app says how many of 100 futures get there, and what to set aside each month if too few do.
- **Month** weighs what comes in against what goes out.
- **Habits** reads a CSV file from your bank (amounts in euros), finds the bills that come every month, every 3 or 6 months or every year, and learns how you really spend. It sorts payments into categories you can correct, and counts money put aside apart from spending. Then it grades itself: it goes back in time, forecasts with what was known then, and compares that with what happened.
- **Accounts** holds the invented demo next to your own figures, which never mix. Move money once or every month, lock the app with Face ID, a fingerprint or the device code on iPhone and on Android 11 or later, and turn on reminders on a phone.
- **Activity** lists the ledger and saves it as a CSV file.

The app speaks English, German and Romanian. Amounts are written the English way in all three.

What you enter is saved on the device and sent nowhere. On iPhone, Android, Mac and in a browser it is encrypted with a key that the device keeps. On Windows and Linux it is not. In a browser the key lies in the same browser, so anybody who uses that browser can open the app and read the figures.

Want to help? [Try it in ten minutes](docs/TESTING.md), with your own figures or an invented statement.

<img src="docs/today.png" alt="The Today tab: a warning with a remedy beside it, and a goal with its odds" width="49%"> <img src="docs/habits.png" alt="The Habits tab: what a statement teaches, and a past forecast drawn against the real balance" width="49%">

## The idea in the engine

A naive answer to "what if I pay this, on that day?" walks every day of every future again. That is too slow while a finger is moving.

A payment lowers every later balance by the same amount and changes nothing before it. So a future sinks if either is true:

- it was already below zero before that day, or
- its lowest balance from that day on is smaller than the payment.

Both lows are worked out once. After that, each question is one pass over the futures, and a test checks the shortcut against the slow definition. The same lows, sorted, give **Free to spend**: the largest payment today that leaves at most 3 of 100 futures below zero.

More choices worth knowing:

- **Forecasts are graded, not just made.** A 30-day forecast claims to hold 9 times out of 10. On invented people with tidy lives it held 96 times out of 100. On people with messier ones (a yearly insurance, a quarterly fee, a week away, an expensive December) it held 92 times. No real person's data has been tested yet, so the app shows each person their own score.
- **"Free to spend" is stricter than its promise.** It aims to hold for 95 of 100 people, and allows only 3 of 100 simulated futures below zero to get there, because a simulation knows less than life. On kinds of invented people it was not tuned on, somebody who spent all of it fell below zero in at most 4.7 of 100 cases.
- **An old balance is not trusted.** The forecast starts from what should be left after the usual spending since you last confirmed it.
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
| iOS | Open `iosApp/iosApp.xcodeproj` in Xcode and run ([on a real iPhone](docs/TESTING.md#put-it-on-an-iphone)) |
| Tests | `./gradlew :engine:jvmTest :app:jvmTest` |

## The language model

The robots use a model that runs on the device itself, if there is one:

| Where | Model |
| :-- | :-- |
| Computer | A Qwen 3 model through [Ollama](https://ollama.com), such as `ollama pull qwen3:14b` (9 GB) |
| iPhone with iOS 26 or later | Apple Intelligence, if it is turned on |
| Some Android phones | Gemini Nano |
| Chrome on a computer | The model built into Chrome |

Everywhere else, and in a language the model does not speak, the robots give prepared answers without AI. Only the Qwen model was tried with real questions. The other three are connected and tested with a stand-in, but have not yet answered on a real device. The app speaks only to Ollama on the same computer and never uses its cloud models.

To put the 30 questions to your own model: `CUCER_BANK_ASK=1 ./gradlew :app:jvmTest --tests '*RealModel*' -i`

## Layout

- `engine` is plain Kotlin: accounts, ledger, simulation and risk. No screen, no clock.
- `app` holds the screens, shared by Android, iOS, desktop and web through Compose Multiplatform.
- `androidApp` and `iosApp` are thin shells around them.

Fonts: Italiana and Instrument Sans, both under the SIL Open Font License (see `licenses`).
