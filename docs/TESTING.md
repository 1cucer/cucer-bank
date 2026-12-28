# Try Cucer Bank

Thank you for testing. It takes about ten minutes. Nobody real has used the app before you, so everything that confuses you is worth writing down.

Cucer Bank is a demo and not a bank. It connects to no account and moves no money. It simulates where a balance could go, and it can be wrong. Please do not base a real decision on it.

## Your data

What you type or open stays on your device. The app has no server. **Please do not send us your bank statement or screenshots of your own figures.** Your impressions are enough.

If you would rather not use your own figures, take one of the invented statements in [`samples`](../samples). All of them tell the story of the same invented person, in the layout of a different bank.

## What to do

1. Open the app and look at it for ten seconds. Then say what you think it is for.
2. Find out whether you could pay €300 today.
3. Press "Use my own figures" and fill in the five fields. Rough figures will do.
4. In The House, open the Audit Office and read in a CSV file: your own, or one from `samples`. Check what the app thinks comes back every month.
5. Try a payment in the Risk Office and drag the sun to another day.
6. A week later, open the app again and tell it your balance. Was the forecast close?

## What to tell us

- What did you think the app was for, after ten seconds?
- Where did you get stuck, and what did you expect there?
- Did it read your statement? If not, tell us the bank and the headings of the columns, without any payments.
- Which regular payments did it miss or invent?
- After a week: how far was the forecast from the real balance? A rough difference is enough.
- Would you open it again? Why, or why not?

## The samples

`python3 samples/make.py` writes the five files again, ending yesterday. Do that if they are more than a few weeks old, because the app asks for a newer statement otherwise. The layouts follow the exports of Sparkasse, DKB, ING, N26 and Revolut as they are publicly known. The files do not come from these banks and were not compared with fresh downloads.

# Put it on an iPhone

You need a Mac with Xcode, a cable and an Apple Account. A free account is enough, but then the app stops opening after seven days and has to be installed again.

1. In Xcode, open Settings, then Accounts, and sign in with your Apple Account.
2. Open `iosApp/iosApp.xcodeproj`, choose the target `iosApp`, then Signing & Capabilities, and pick your team. If Xcode says that the identifier is taken, change `com.cucer.bank` to one of your own.
3. Connect the iPhone and tap Trust. Turn on Settings, Privacy & Security, Developer Mode. The phone restarts.
4. Choose the iPhone at the top of Xcode and press Run.
5. With a free account, open Settings, General, VPN & Device Management on the phone and trust your developer certificate.

Giving the app to others through TestFlight needs a paid membership in the Apple Developer Program.
