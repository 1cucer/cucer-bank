package com.cucer.bank

/**
 * Encrypts and decrypts text with a key that the device guards: the keychain of a Mac or an iPhone, or the key store
 * of Android. The key never enters the shared code.
 *
 * Both answer null when it did not work. Swift implements this too, and exceptions do not cross into it.
 */
interface Sealer {
    /** [text] encrypted, as text that can be stored anywhere. */
    fun seal(text: String): String?

    /** What [sealed] says, or null when it was changed or belongs to another key. */
    fun unseal(sealed: String): String?
}

/** The figures are there but cannot be decrypted right now. They must not be overwritten. */
class CannotUnseal : IllegalStateException("The saved text is encrypted, and the device did not give the key")

/**
 * Keeps every text encrypted in [storage].
 *
 * Text from before the app encrypted anything is still read. It is replaced by its encrypted form at once, but only
 * after that form was opened again and found equal.
 */
class SealedVault(private val storage: Vault, private val sealer: Sealer) : Vault {
    /** Names whose text could not be opened. Writing to them would destroy what may still be readable tomorrow. */
    private val closed = mutableSetOf<String>()

    override val isSealed get() = true

    override fun read(name: String): String? {
        val text = storage.read(name) ?: return null
        if (text.startsWith(MARK)) {
            return sealer.unseal(text.removePrefix(MARK)) ?: run { closed += name; throw CannotUnseal() }
        }
        // If the device has no key to give today, the old form stays and is tried again next time.
        sealer.seal(text)?.let { if (sealer.unseal(it) == text) storage.write(name, MARK + it) }
        return text
    }

    override fun write(name: String, text: String) {
        if (name in closed) throw CannotUnseal()
        // Never falls back to plain text. Not saving is reported on the screen, and saving openly would not be.
        storage.write(name, MARK + (sealer.seal(text) ?: throw CannotUnseal()))
    }

    override fun setAside(name: String) {
        storage.read(name)?.let { storage.write(Vault.aside(name), it) }
        closed -= name
    }

    override fun remove(name: String) { storage.remove(name); closed -= name }

    private companion object {
        /** Stands before every encrypted text. Saved figures are JSON, which can never begin like this. */
        const val MARK = "sealed1:"
    }
}

/**
 * Encrypts the figures in [storage] with the secret that the key of six digits guards. Without a key it passes
 * everything on as it is, and the device's own encryption below it is all there is.
 *
 * Only what is about money is encrypted here. The language, the greeting and the settings of the lock are needed before
 * anybody is let in.
 */
class KeyedVault(private val storage: Vault) : Vault {
    private var box: Lockbox? = null
    /** The secret, once it is known. */
    internal var secret: ByteArray? = null
        private set
    override val isSealed get() = storage.isSealed || box != null

    override fun read(name: String): String? {
        val text = storage.read(name) ?: return null
        if (name !in GUARDED || !text.startsWith(MARK)) return text
        return box?.unseal(name, text.removePrefix(MARK)) ?: throw CannotUnseal()
    }

    override fun write(name: String, text: String) {
        val box = box
        if (name !in GUARDED || box == null) {
            // Never over figures that only the key can open.
            if (name in GUARDED && storage.read(name)?.startsWith(MARK) == true) throw CannotUnseal()
            storage.write(name, text)
        } else storage.write(name, MARK + box.seal(name, text))
    }

    override fun remove(name: String) = storage.remove(name)
    override fun setAside(name: String) {
        val text = storage.read(name)
        if (name in GUARDED && text?.startsWith(MARK) == true) { storage.write(Vault.aside(name), text); storage.remove(name) } else storage.setAside(name)
    }

    /**
     * Uses this [secret] from now on, and encrypts what is still open. If the app ends halfway, the rest stays readable
     * and is encrypted the next time.
     */
    internal fun unlock(secret: ByteArray) {
        if (this.secret?.contentEquals(secret) == true) return
        box = Lockbox(secret)
        this.secret = secret
        for (name in GUARDED) try {
            storage.read(name)?.takeUnless { it.startsWith(MARK) }?.let { write(name, it) }
        } catch (_: Exception) {
            // It stays as it is, and the next change writes it anew.
        }
    }

    /** Takes the encryption off again, before the key goes. Throws when the device refuses, and then the key must stay. */
    internal fun release() {
        val open = GUARDED.mapNotNull { name -> if (storage.read(name)?.startsWith(MARK) != true) null else try { name to read(name)!! } catch (_: CannotUnseal) { null } }
        for ((name, text) in open) storage.write(name, text)
        forget()
    }

    /** Forgets the secret, after everything it guarded was deleted. */
    internal fun forget() { box = null; secret = null }

    private companion object {
        const val MARK = "keyed1:"
        val GUARDED = setOf(Vault.BANK, Vault.UNREADABLE, Requests.NAME)
    }
}
