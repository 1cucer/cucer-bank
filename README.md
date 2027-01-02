<p align="center">
  <a href="https://github.com/thecucer/cucer-bank/releases/latest">
    <picture>
      <source media="(prefers-reduced-motion: reduce) and (max-width: 600px)" srcset="docs/film-narrow.webp">
      <source media="(prefers-reduced-motion: reduce)" srcset="docs/film-wide.webp">
      <source media="(max-width: 600px)" srcset="docs/film-narrow.avif" type="image/avif">
      <source srcset="docs/film-wide.avif" type="image/avif">
      <img src="docs/film-wide.webp" width="100%" alt="One white line leaves a sun and opens into 2,000 lines over a red sky. A payment of €890 pulls them down: 1,547 fall below the horizon, which is zero, and break into sparks. Paid on 15 March instead, only 31 fall.">
    </picture>
  </a>
</p>

# Cucer Bank

**One account. 2,000 futures. See which ones a payment brings down, before you make it.**

### [Download the latest version](https://github.com/thecucer/cucer-bank/releases/latest)

For Mac and Android, and as a website that you can run yourself. No account to open. Name a price, drag the sun to a day, and watch.

The film above is the first page of that website, filmed frame by frame on 28 December 2026. Every line is one simulated future, and the figures come from the app's own engine: buy an €890 camera lens that day and 1,547 of 2,000 futures fall below zero. Wait until 15 March and 31 do. A test keeps these figures true.

> **A demo, not a bank.** There is no bank behind it and no banking licence. It connects to no real account and moves no real money. The demo customer is invented, and so are its spending habits. It is not financial advice.

## Why

A banking app shows what you have. The question before a purchase is a different one: what will be left in the worst week before the next salary? One forecast line cannot answer that, because life does not follow one line. So this app draws 2,000 of them and counts.

<img src="docs/desktop.png" alt="The app on desktop: hundreds of simulated balances against a red sky, some falling below a dark horizon" width="70%"> <img src="docs/phone.png" alt="The same screen on a phone" width="25%">

One Kotlin codebase runs on Android, iPhone, Mac, Windows, Linux and in the browser.

## What is not proven yet

- The forecasts were measured on invented people only, and nobody outside the house has tested the app yet.
- It has run on simulated phones, not on a real one.
- The balance is typed in or read from a statement. There is no live link to a bank.

[Ten minutes of your time](docs/TESTING.md) would change the first two.

## What you can do

The first screen asks one question: **Can I pay for it?** Type a price and it answers. Four offices are in sight, and the rest is one step away in The House. The app is laid out like a private house: every section has the name of an office, and a plain sentence under the name says what it does. Nobody works in these offices. They are parts of the app.

- **Private Office** answers that question, says what you can spend until money comes in, warns when an account may run low, and puts a remedy next to the warning, with the risk that would remain. Your own figures start with five fields. Once a week it asks whether your balance is still right.
- **Risk Office** tries a payment on any account: today or later, at once or in parts. A risky payment asks for a second press. The Stress Test tries a lost income or higher bills and changes nothing in your plan. Endurance says which of four blows the account withstands, such as a pay that comes a month late, and how long it would last without any income.
- **Concierge** has two robots. The Analyst explains your figures and tries payments in the simulation. The Secretariat answers questions about the app and writes down what you want from its makers. Such a request stays on the device, because the demo has no inbox yet.
- **Capital Goals** have an amount and a day. The app says how many of 100 futures get there, and what to set aside each month if too few do. The Wish List says from which day on you can buy something without running low.
- **Credit Office** keeps loans and instalments: what is still owed, when each one ends, and what paying it off today would save. The forecast knows when they end.
- **Treasury** weighs what comes in against what goes out, and holds a monthly limit for each kind of spending.
- **Audit Office** reads a CSV file from your bank (amounts in euros), finds the bills that come every month, every 3 or 6 months or every year, and learns how you really spend. It sorts payments into categories you can correct, and counts money put aside apart from spending. Then it grades itself: it goes back in time, forecasts with what was known then, and compares that with what happened.
- **Account Registry** holds the invented demo next to your own figures, which never mix. Move money once or every month, set a key of six digits, add Face ID, a fingerprint or the device code on iPhone and on Android 11 or later, and choose on a phone what the app may notify you about. A backup saves your own figures as a file, which another device can open. The file is not encrypted.
- **General Ledger** lists the ledger and saves it as a CSV file.

The app speaks English, German and Romanian. Amounts are written the English way in all three.

What you enter is saved on the device and sent nowhere. On iPhone, Android, Mac and in a browser it is encrypted with a key that the device keeps. On Windows and Linux it is not. In a browser the key lies in the same browser, so anybody who uses that browser can open the app and read the figures.

<img src="docs/today.png" alt="The Private Office: a warning with a remedy beside it, and a goal with its odds" width="49%"> <img src="docs/habits.png" alt="The Audit Office: what a statement teaches, and a past forecast drawn against the real balance" width="49%">

## The idea in the engine

A naive answer to "what if I pay this, on that day?" walks every day of every future again. That is too slow while a finger is moving.

A payment lowers every later balance by the same amount and changes nothing before it. So a future sinks if either is true:

- it was already below zero before that day, or
- its lowest balance from that day on is smaller than the payment.

Both lows are worked out once. After that, each question is one pass over the futures, and a test checks the shortcut against the slow definition. The same lows, sorted, give the **free capital**: the largest payment today that leaves at most 3 of 100 futures below zero.

More choices worth knowing:

- **Forecasts are graded, not just made.** A 30-day forecast claims to hold 9 times out of 10. On invented people with tidy lives it held 96 times out of 100. On people with messier ones (a yearly insurance, a quarterly fee, a week away, an expensive December) it held 92 times. No real person's data has been tested yet, so the app shows each person their own score.
- **"Free capital" is stricter than its promise.** It aims to hold for 95 of 100 people, and allows only 3 of 100 simulated futures below zero to get there, because a simulation knows less than life. On kinds of invented people it was not tuned on, somebody who spent all of it fell below zero in at most 4.7 of 100 cases.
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

You need a JDK, version 21, and the Android SDK. Gradle fetches the rest.

| Target | Command |
| :-- | :-- |
| Desktop | `./gradlew :app:run` |
| Web app | `./gradlew :app:wasmJsBrowserDevelopmentRun` |
| Whole website | `./gradlew :launch:site`, then serve `launch/build/site` |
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
- `launch` is the first page of the website. It runs `engine` compiled to WebAssembly and draws the futures on the graphics card, so a visitor loads 0.2 MB before the first future appears, and the app only on request.
- `androidApp` and `iosApp` are thin shells around them.

## The family

Cucer Bank comes from the house of [CUCER](https://github.com/thecucer).

| | |
| :-- | :-- |
| [Cucer Intelligence](https://github.com/thecucer/cucer-intelligence) | The app and the website of the house, in red on black. The page shows them; the code is private. |
| **Cucer Bank** | One account, 2,000 futures. |
| [Red Blocks](https://github.com/houseofcucer/red-blocks) | A falling blocks game in one colour. |

One red thread joins them, in the app under The House and at the foot of the first page. When a visitor arrives from the house, a red spark flies in and the futures grow from it. The apps open each other through `cucerbank://open?from=house`, which carries only that one word and no figures.

## Versions

Every version has a number of the form major.minor.patch, a tag in this repository, and [a page](https://github.com/thecucer/cucer-bank/releases) that says what changed for you. The notes are kept in `docs/releases`. Pushing a tag such as `v1.0.0` runs all tests, builds the files and publishes the page.

## Licence

The code is under the [GNU Affero General Public License, version 3](LICENSE). You may use, study, change and share it. Whoever passes on a changed version, or lets others use one over a network, must offer its source code under the same licence.

The display font is Italiana with the letters of Romanian added (`tools/letters.py`), named Cucer Display as its licence asks. It and Instrument Sans are under the SIL Open Font License (see `licenses`).
