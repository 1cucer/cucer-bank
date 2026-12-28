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
