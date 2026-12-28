"""
Writes one invented bank statement in the layouts of five banks, so that a file can be tried without showing anybody
real money. The person, the payments and the account numbers do not exist. The layouts follow the exports as they are
publicly known. They were not made by the banks and not compared with a fresh download.

Usage: python3 make.py [LAST_DAY as YYYY-MM-DD]. The files end on that day, by default yesterday.
"""
import csv, datetime, io, pathlib, random, sys

HERE = pathlib.Path(__file__).parent
last = datetime.date.fromisoformat(sys.argv[1]) if len(sys.argv) > 1 else datetime.date.today() - datetime.timedelta(1)
luck = random.Random(7)
DAYS = 240

def payments():
    """Date, name, purpose and cents, the oldest first."""
    for ago in range(DAYS, -1, -1):
        day = last - datetime.timedelta(ago)
        monthly = {
            1: [("Hausverwaltung Muster", "Miete", -89000)], 3: [("Musterstrom Energie", "Abschlag Strom", -6800)],
            5: [("Beispiel Mobilfunk", "Rechnung", -2499)], 10: [("Tagesgeld Eigenes Konto", "Sparen", -15000)],
            15: [("Muster Streaming", "Abo", -1299)], 28: [("Beispiel Werke AG", "Gehalt", 236000)],
        }
        for name, purpose, cents in monthly.get(day.day, []): yield day, name, purpose, cents
        if day.day == 20 and day.month % 3 == 2: yield day, "Rundfunk Beispiel", "Beitrag", -5508
        if luck.random() < 0.55: yield day, luck.choice(["Supermarkt Nord", "Markt am Platz", "Backerei Sonne"]), "Kartenzahlung", -luck.randrange(450, 6200)
        if luck.random() < (0.5 if day.weekday() > 4 else 0.12): yield day, luck.choice(["Pizzeria Beispiel", "Cafe Muster", "Kino Stern"]), "Kartenzahlung", -luck.randrange(700, 5200)
        if luck.random() < 0.08: yield day, "Apotheke am Markt", "Kartenzahlung", -luck.randrange(500, 3500)
        if luck.random() < 0.02: yield day, "Werkstatt Muster", "Reparatur", -luck.randrange(9000, 32000)

LINES, balance = [], 180000
for day, name, purpose, cents in payments():
    balance += cents
    LINES.append((day, name, purpose, cents, balance))
NEWEST = LINES[::-1]
NO_IBAN = "DE00 0000 0000 0000 0000 00"

def german(cents, dots=True):
    text = f"{abs(cents) // 100:,}".replace(",", "." if dots else "") + f",{abs(cents) % 100:02d}"
    return ("-" if cents < 0 else "") + text
def english(cents): return f"{cents / 100:.2f}"
def table(rows, separator, quote): 
    out = io.StringIO()
    csv.writer(out, delimiter=separator, quoting=quote, lineterminator="\r\n").writerows(rows)
    return out.getvalue()
def save(name, text, encoding="utf-8"): (HERE / name).write_bytes(text.encode(encoding))

ALL, SOME = csv.QUOTE_ALL, csv.QUOTE_MINIMAL
save("sparkasse-layout.csv", table([
    ["Auftragskonto", "Buchungstag", "Valutadatum", "Buchungstext", "Verwendungszweck", "Glaeubiger ID", "Mandatsreferenz", "Kundenreferenz (End-to-End)",
     "Sammlerreferenz", "Lastschrift Ursprungsbetrag", "Auslagenersatz Ruecklastschrift", "Beguenstigter/Zahlungspflichtiger", "Kontonummer/IBAN",
     "BIC (SWIFT-Code)", "Betrag", "Waehrung", "Info"],
    *[[NO_IBAN, f"{d:%d.%m.%y}", f"{d:%d.%m.%y}", "KARTENZAHLUNG", p, "", "", "", "", "", "", n, NO_IBAN, "", german(c, False), "EUR", "Umsatz gebucht"] for d, n, p, c, _ in NEWEST],
], ";", ALL), "cp1252")
save("dkb-layout.csv", "\ufeff" + table([
    ["Girokonto", NO_IBAN], [], ["Kontostand vom " + f"{last:%d.%m.%Y}:", german(balance) + " €"], [],
    ["Buchungsdatum", "Wertstellung", "Status", "Zahlungspflichtige*r", "Zahlungsempfänger*in", "Verwendungszweck", "Umsatztyp", "IBAN", "Betrag (€)", "Gläubiger-ID", "Mandatsreferenz", "Kundenreferenz"],
    *[[f"{d:%d.%m.%y}", f"{d:%d.%m.%y}", "Gebucht", n if c > 0 else "Alex Muster", "Alex Muster" if c > 0 else n, p, "Eingang" if c > 0 else "Ausgang", NO_IBAN, german(c), "", "", ""] for d, n, p, c, _ in NEWEST],
], ";", ALL))
save("ing-layout.csv", table([
    ["Umsatzanzeige", "Datei erstellt am: " + f"{last:%d.%m.%Y}"], [], ["IBAN", NO_IBAN], ["Kontoname", "Girokonto"], ["Kunde", "Alex Muster"], ["Saldo", german(balance), "EUR"], [],
    ["Buchung", "Wertstellungsdatum", "Auftraggeber/Empfänger", "Buchungstext", "Verwendungszweck", "Saldo", "Währung", "Betrag", "Währung"],
    *[[f"{d:%d.%m.%Y}", f"{d:%d.%m.%Y}", n, "Gutschrift" if c > 0 else "Lastschrift", p, german(b), "EUR", german(c), "EUR"] for d, n, p, c, b in NEWEST],
], ";", SOME), "cp1252")
save("n26-layout.csv", table([
    ["Booking Date", "Value Date", "Partner Name", "Partner Iban", "Type", "Payment Reference", "Account Name", "Amount (EUR)", "Original Amount", "Original Currency", "Exchange Rate"],
    *[[d, d, n, "", "Presentment", p, "Main Account", english(c), "", "", ""] for d, n, p, c, _ in LINES],
], ",", SOME))
save("revolut-layout.csv", table([
    ["Type", "Product", "Started Date", "Completed Date", "Description", "Amount", "Fee", "Currency", "State", "Balance"],
    *[["CARD_PAYMENT" if c < 0 else "TOPUP", "Current", f"{d} 09:12:44", f"{d} 18:03:10", n, english(c), "0.00", "EUR", "COMPLETED", english(b)] for d, n, p, c, b in LINES],
], ",", SOME))
print(f"{len(LINES)} payments until {last}, balance {german(balance)} €")
