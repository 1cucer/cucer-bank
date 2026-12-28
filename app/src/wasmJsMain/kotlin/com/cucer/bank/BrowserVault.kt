package com.cucer.bank

/**
 * Keeps the texts encrypted in this browser's storage for this site.
 *
 * The key is made by the browser and kept in its own database in a form that no script can read out, not even this
 * one. That guards the figures where the storage is copied or looked at. It cannot guard them from somebody who opens
 * this very browser on this page.
 *
 * A browser encrypts only in the background, while the app reads and writes at once. So everything is decrypted before
 * the app starts, and what is written is shown at once and stored a moment later. If storing failed, the next attempt
 * to write says so.
 *
 * Some browsers refuse, as in a private window or an embedded page. The refusal is passed on as an error, so that the
 * app can say that nothing is saved.
 */
internal class BrowserVault private constructor(private val state: String) : Vault {
    override val isSealed get() = state == OPEN

    override fun read(name: String): String? {
        check(state != REFUSED) { "This browser does not allow storage" }
        if (isClosed(PLACE + name)) throw CannotUnseal()
        return remembered(PLACE + name)
    }

    override fun write(name: String, text: String) {
        check(state != REFUSED) { "This browser does not allow storage" }
        if (isClosed(PLACE + name)) throw CannotUnseal()
        check(store(PLACE + name, text)) { "This browser did not store the last text" }
    }

    override fun setAside(name: String) = moveAside(PLACE + name)

    companion object {
        private const val PLACE = "cucer-bank."
        private const val OPEN = "open"
        private const val REFUSED = "refused"

        /** Decrypts what is stored and then starts the app with it. */
        fun open(start: (Vault) -> Unit) = openStorage(PLACE) { start(BrowserVault(it)) }
    }
}

/**
 * Finds or makes the key, decrypts every text whose name begins with [place], and encrypts those that an earlier
 * version left in plain text. [done] hears "open", or "refused" when the browser stores nothing.
 */
private fun openStorage(place: String, done: (String) -> Unit): Unit = js(
    """{
        const MARK = "sealed1:";
        const vault = window.cucerVault = { texts: {}, closed: {}, failed: false, last: Promise.resolve() };
        const bytes = text => Uint8Array.from(atob(text), c => c.charCodeAt(0));
        const letters = data => { let s = ""; for (let i = 0; i < data.length; i += 8192) s += String.fromCharCode(...data.subarray(i, i + 8192)); return btoa(s); };
        const answer = request => new Promise((yes, no) => { request.onsuccess = () => yes(request.result); request.onerror = () => no(request.error); });
        const findKey = async () => {
            const open = indexedDB.open("cucer-bank", 1);
            open.onupgradeneeded = () => open.result.createObjectStore("keys");
            const base = await answer(open);
            const known = await answer(base.transaction("keys").objectStore("keys").get("figures"));
            if (known) return known;
            const fresh = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
            await answer(base.transaction("keys", "readwrite").objectStore("keys").put(fresh, "figures"));
            return fresh;
        };
        const seal = async (key, text) => {
            const start = crypto.getRandomValues(new Uint8Array(12));
            const sealed = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: start }, key, new TextEncoder().encode(text)));
            const all = new Uint8Array(12 + sealed.length);
            all.set(start); all.set(sealed, 12);
            return MARK + letters(all);
        };
        const unseal = async (key, text) => {
            const all = bytes(text.substring(MARK.length));
            return new TextDecoder().decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: all.subarray(0, 12) }, key, all.subarray(12)));
        };
        const run = async () => {
            const storage = window.localStorage;
            const names = Object.keys(storage).filter(name => name.startsWith(place));
            // Without a key nothing can be sealed, and an old text must stay as it is.
            const key = await findKey();
            for (const name of names) {
                const text = storage.getItem(name);
                if (!text.startsWith(MARK)) {
                    vault.texts[name] = text;
                    const sealed = await seal(key, text);
                    if (await unseal(key, sealed) === text) storage.setItem(name, sealed);
                } else try { vault.texts[name] = await unseal(key, text); } catch (e) { vault.closed[name] = true; }
            }
            // One after the other, so that an older text can never overtake a newer one.
            vault.store = (name, text) => {
                vault.last = vault.last.then(async () => {
                    if (vault.texts[name] !== text) return;
                    try { storage.setItem(name, await seal(key, text)); vault.failed = false; } catch (e) { vault.failed = true; }
                });
            };
        };
        run().then(() => done("open"), () => done("refused"));
    }""",
)

/** What was last written or decrypted under this name. */
private fun remembered(name: String): String? = js("{ const text = window.cucerVault.texts[name]; return text === undefined ? null : text }")

/** Whether there is a text under this name that the key does not open. */
private fun isClosed(name: String): Boolean = js("window.cucerVault.closed[name] === true")

/** Remembers a text and has it stored. False when the one before could not be stored, for example in a full storage. */
private fun store(name: String, text: String): Boolean =
    js("{ const vault = window.cucerVault; vault.texts[name] = text; vault.store(name, text); return !vault.failed }")

/** Copies an encrypted text to another name and frees its own. */
private fun moveAside(name: String): Unit =
    js("{ window.localStorage.setItem(name + '-sealed', window.localStorage.getItem(name)); delete window.cucerVault.closed[name] }")
