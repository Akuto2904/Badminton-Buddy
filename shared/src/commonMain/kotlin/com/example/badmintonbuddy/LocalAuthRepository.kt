package com.example.badmintonbuddy

import dev.whyoleg.cryptography.*
import dev.whyoleg.cryptography.algorithms.*
import dev.whyoleg.cryptography.random.*
import dev.whyoleg.cryptography.BinarySize.Companion.bits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Domain model representing the currently authenticated local user.
 *
 * @property email Normalized email address of the authenticated user.
 */
data class LocalAuthUser(val email: String)

/** Non-secret view of a saved account, used by the sign-in account picker. */
data class LocalAccountSummary(val email: String, val biometricEnabled: Boolean)

/**
 * Result model returned by authentication operations.
 *
 * @property success Whether the operation completed successfully.
 * @property message User-friendly status message or error rationale.
 */
data class LocalAuthResult(val success: Boolean, val message: String? = null)

/**
 * Stored account credentials saved inside the platform-protected vault.
 *
 * @property email Registered user email address.
 * @property saltHex Hex-encoded random salt byte array.
 * @property passwordHashHex Hex-encoded PBKDF2 password verifier.
 * @property biometricEnabled Per-account opt-in for biometric sign-in.
 */
@Serializable
private data class StoredLocalAccount(
    val email: String,
    val saltHex: String,
    val passwordHashHex: String,
    val biometricEnabled: Boolean = false
)

/**
 * Vault record for local authentication persistence. The whole record is encrypted as one value
 * (Android Keystore AES-GCM / iOS Keychain).
 *
 * @property accounts All accounts saved on this device.
 * @property lastEmail Account last signed in, preselected on the sign-in screen.
 * @property account Legacy single-account field, migrated into [accounts] on read.
 * @property biometricEnabled Legacy single-account biometric flag, migrated with [account].
 * @property legacyHistoryOwner Account that inherits history saved before per-account history
 *   (the device's original account); "" once that account is deleted, so nobody else inherits it.
 */
@Serializable
private data class LocalAuthVaultRecord(
    val accounts: List<StoredLocalAccount> = emptyList(),
    val lastEmail: String? = null,
    val legacyHistoryOwner: String? = null,
    val account: StoredLocalAccount? = null,
    val biometricEnabled: Boolean = false
) {
    fun find(email: String): StoredLocalAccount? = accounts.firstOrNull { it.email == email }

    fun replace(updated: StoredLocalAccount): LocalAuthVaultRecord =
        copy(accounts = accounts.map { if (it.email == updated.email) updated else it })
}

/** Persistence for the encrypted auth record. Injectable so tests never touch the real vault. */
internal interface CredentialStore {
    fun read(): String?
    fun write(value: String?)
}

/** Derives a password verifier from a password and salt. */
internal fun interface PasswordHasher {
    suspend fun derive(password: String, salt: ByteArray): ByteArray
}

private object VaultCredentialStore : CredentialStore {
    override fun read(): String? = SecureCredentialVault.read()
    override fun write(value: String?) = SecureCredentialVault.write(value)
}

private object Pbkdf2PasswordHasher : PasswordHasher {
    private const val PBKDF2_ITERATIONS = 600_000

    override suspend fun derive(password: String, salt: ByteArray): ByteArray =
        withContext(Dispatchers.Default) {
            val passwordBytes = password.encodeToByteArray()
            try {
                CryptographyProvider.Default.get(PBKDF2).secretDerivation(
                    digest = SHA256,
                    iterations = PBKDF2_ITERATIONS,
                    outputSize = 256.bits,
                    salt = salt
                ).deriveSecretToByteArray(passwordBytes)
            } finally {
                passwordBytes.fill(0)
            }
        }
}

/**
 * Device-local, multi-account authentication manager.
 *
 * Each account keeps its own random salt and PBKDF2 verifier inside the platform vault. The
 * signed-in session is held strictly in memory and resets whenever the app restarts; the saved
 * accounts persist, so the user picks one on the sign-in screen and signs in again.
 */
open class LocalAuthManager internal constructor(
    private val store: CredentialStore,
    private val hasher: PasswordHasher,
    private val saltGenerator: () -> ByteArray = { CryptographyRandom.nextBytes(16) }
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var record: LocalAuthVaultRecord = readRecord()

    private val _currentUser = MutableStateFlow<LocalAuthUser?>(null)

    /** Observable flow of the currently authenticated user in this session. */
    val currentUser: StateFlow<LocalAuthUser?> = _currentUser.asStateFlow()

    private val _currentEmail = MutableStateFlow<String?>(null)

    /** Normalized email of the signed-in account, or null when signed out. Scopes per-account history. */
    val currentEmail: StateFlow<String?> = _currentEmail.asStateFlow()

    /** The account that inherits history rows saved before history was per-account, if any. */
    val legacyHistoryOwner: String? get() = record.legacyHistoryOwner?.takeIf { it.isNotEmpty() }

    private val _accounts = MutableStateFlow(record.summaries())

    /** Accounts saved on this device (no secrets), for the sign-in account picker. */
    val accounts: StateFlow<List<LocalAccountSummary>> = _accounts.asStateFlow()

    private val _biometricEnabled = MutableStateFlow(false)

    /** Whether the signed-in account has opted in to biometric sign-in. */
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled.asStateFlow()

    /** True when at least one account is saved on this device. */
    val hasAccount: Boolean get() = record.accounts.isNotEmpty()

    /** Email of the account last signed in, used to preselect the sign-in form. */
    val savedEmail: String? get() = record.lastEmail?.takeIf { record.find(it) != null }
        ?: record.accounts.firstOrNull()?.email

    /** Whether [email] belongs to a saved account that opted in to biometric sign-in. */
    fun isBiometricEnabledFor(email: String): Boolean =
        record.find(normalize(email))?.biometricEnabled == true

    /**
     * Turns biometric sign-in on or off for the signed-in account. Enabling always follows a
     * successful password sign-in or account creation.
     */
    fun setBiometricEnabled(enabled: Boolean): LocalAuthResult {
        val account = signedInAccount() ?: return LocalAuthResult(false, "Sign in with your password first.")
        return runCatching {
            persist(record.replace(account.copy(biometricEnabled = enabled)))
            LocalAuthResult(success = true)
        }.getOrElse { LocalAuthResult(false, "Couldn't save the biometric setting. Try again.") }
    }

    /**
     * Completes sign-in for [email] after the platform biometric prompt succeeded. Refused unless
     * that account exists and has opted in, so it cannot replace account creation or the password.
     */
    fun completeBiometricSignIn(email: String? = savedEmail): LocalAuthResult {
        val account = email?.let { record.find(normalize(it)) }
            ?: return LocalAuthResult(false, "Choose a saved account first.")
        if (!account.biometricEnabled) {
            return LocalAuthResult(false, "Biometric sign-in is off for this account. Use your password.")
        }
        startSession(account)
        return LocalAuthResult(success = true)
    }

    /** Registers a new device-local account and signs it in. Other saved accounts are kept. */
    suspend fun signUp(email: String, password: String): LocalAuthResult {
        val normalizedEmail = normalize(email)
        if (!isValidEmail(normalizedEmail)) {
            return LocalAuthResult(false, "Enter a valid email address.")
        }
        validateNewPassword(password)?.let { return it }
        if (record.find(normalizedEmail) != null) {
            return LocalAuthResult(false, "An account with this email already exists on this device. Sign in instead.")
        }

        return runCatching {
            val account = newVerifier(normalizedEmail, password)
            persist(
                record.copy(
                    accounts = record.accounts + account,
                    // The first account ever created on the device owns any pre-existing history.
                    legacyHistoryOwner = record.legacyHistoryOwner ?: normalizedEmail
                )
            )
            startSession(account)
            LocalAuthResult(success = true)
        }.getOrElse {
            LocalAuthResult(false, "Unable to create the account on this device. Try again.")
        }
    }

    /** Authenticates a saved account against its stored PBKDF2 verifier. */
    suspend fun signIn(email: String, password: String): LocalAuthResult {
        if (record.accounts.isEmpty()) {
            return LocalAuthResult(false, "No account is saved on this device. Create one first.")
        }
        val account = record.find(normalize(email))
            ?: return LocalAuthResult(false, "Email or password is incorrect.")

        return runCatching {
            if (!verify(account, password)) {
                return@runCatching LocalAuthResult(false, "Email or password is incorrect.")
            }
            startSession(account)
            LocalAuthResult(success = true)
        }.getOrElse {
            LocalAuthResult(false, "Unable to verify the account on this device. Try again.")
        }
    }

    /**
     * Changes the signed-in account's password after verifying [currentPassword]. A fresh salt and
     * PBKDF2 verifier replace the old ones; the biometric opt-in is kept.
     */
    suspend fun changePassword(currentPassword: String, newPassword: String): LocalAuthResult {
        val account = signedInAccount() ?: return LocalAuthResult(false, "Sign in first.")
        validateNewPassword(newPassword)?.let { return it }
        if (newPassword == currentPassword) {
            return LocalAuthResult(false, "Choose a password different from your current one.")
        }
        return runCatching {
            if (!verify(account, currentPassword)) {
                return@runCatching LocalAuthResult(false, "Current password is incorrect.")
            }
            val updated = newVerifier(account.email, newPassword).copy(biometricEnabled = account.biometricEnabled)
            persist(record.replace(updated))
            LocalAuthResult(success = true, message = "Password updated.")
        }.getOrElse {
            LocalAuthResult(false, "Unable to update the password on this device. Try again.")
        }
    }

    /**
     * Permanently removes the signed-in account's credentials from the vault after verifying
     * [password], then signs out. Other saved accounts are untouched.
     *
     * [beforeRemove] runs after the password check and before the credentials go (used to erase the
     * account's history). If it throws, the account is kept so the user can retry.
     */
    suspend fun deleteAccount(
        password: String,
        beforeRemove: suspend (email: String) -> Unit = {}
    ): LocalAuthResult {
        val account = signedInAccount() ?: return LocalAuthResult(false, "Sign in first.")
        return runCatching {
            if (!verify(account, password)) {
                return@runCatching LocalAuthResult(false, "Password is incorrect.")
            }
            beforeRemove(account.email)
            val remaining = record.accounts.filterNot { it.email == account.email }
            persist(
                record.copy(
                    accounts = remaining,
                    lastEmail = record.lastEmail.takeIf { it != account.email } ?: remaining.firstOrNull()?.email,
                    legacyHistoryOwner = record.legacyHistoryOwner?.let { if (it == account.email) "" else it }
                )
            )
            signOut()
            LocalAuthResult(success = true)
        }.getOrElse {
            LocalAuthResult(false, "Unable to delete the account on this device. Try again.")
        }
    }

    /** Clears the current active session authentication state. */
    fun signOut() {
        _currentEmail.value = null
        sessionListeners.forEach { it(null) }
        _currentUser.value = null
        _biometricEnabled.value = false
    }

    private val sessionListeners = mutableListOf<(email: String?) -> Unit>()

    /**
     * Registers [listener] to run synchronously whenever the signed-in account changes (email, or
     * null on sign-out), before [currentUser] updates. Per-account stores such as
     * [SettingsRepository] use it so the UI never renders one account with another's settings.
     */
    fun addSessionListener(listener: (email: String?) -> Unit) {
        sessionListeners += listener
    }

    private fun signedInAccount(): StoredLocalAccount? =
        _currentUser.value?.let { record.find(it.email) }

    private fun startSession(account: StoredLocalAccount) {
        if (record.lastEmail != account.email) {
            runCatching { persist(record.copy(lastEmail = account.email)) }
        }
        _currentEmail.value = account.email
        sessionListeners.forEach { it(account.email) }
        _currentUser.value = LocalAuthUser(account.email)
        _biometricEnabled.value = account.biometricEnabled
    }

    private suspend fun newVerifier(email: String, password: String): StoredLocalAccount {
        val salt = saltGenerator()
        val hash = hasher.derive(password, salt)
        return try {
            StoredLocalAccount(email = email, saltHex = salt.toHex(), passwordHashHex = hash.toHex())
        } finally {
            hash.fill(0)
        }
    }

    private suspend fun verify(account: StoredLocalAccount, password: String): Boolean {
        val expected = account.passwordHashHex.hexToBytes()
        val actual = hasher.derive(password, account.saltHex.hexToBytes())
        return try {
            constantTimeEquals(actual, expected)
        } finally {
            actual.fill(0)
            expected.fill(0)
        }
    }

    private fun validateNewPassword(password: String): LocalAuthResult? =
        if (password.length < 8) LocalAuthResult(false, "Use a password with at least 8 characters.") else null

    private fun persist(next: LocalAuthVaultRecord) {
        store.write(json.encodeToString(next))
        record = next
        _accounts.value = next.summaries()
        _currentUser.value?.let { user -> _biometricEnabled.value = next.find(user.email)?.biometricEnabled == true }
    }

    private fun LocalAuthVaultRecord.summaries(): List<LocalAccountSummary> =
        accounts.map { LocalAccountSummary(it.email, it.biometricEnabled) }

    private fun normalize(email: String): String = email.trim().lowercase()

    private fun isValidEmail(email: String): Boolean {
        val domain = email.substringAfter('@', missingDelimiterValue = "")
        return email.substringBefore('@').isNotBlank() &&
            domain.contains('.') &&
            !domain.startsWith('.') &&
            !domain.endsWith('.')
    }

    /**
     * Reads the vault record, migrating the legacy single-account layout into
     * [LocalAuthVaultRecord.accounts] and pinning the original (oldest) account as the owner of
     * history saved before history was per-account.
     */
    private fun readRecord(): LocalAuthVaultRecord {
        val stored = runCatching { store.read() }.getOrNull()
            ?.let { encoded -> runCatching { json.decodeFromString<LocalAuthVaultRecord>(encoded) }.getOrNull() }
            ?: return LocalAuthVaultRecord()
        var migrated = stored
        stored.account?.let { legacy ->
            migrated = LocalAuthVaultRecord(
                accounts = listOf(legacy.copy(biometricEnabled = stored.biometricEnabled)) +
                    stored.accounts.filterNot { it.email == legacy.email },
                lastEmail = stored.lastEmail ?: legacy.email,
                legacyHistoryOwner = stored.legacyHistoryOwner
            )
        }
        if (migrated.legacyHistoryOwner == null && migrated.accounts.isNotEmpty()) {
            migrated = migrated.copy(legacyHistoryOwner = migrated.accounts.first().email)
        }
        if (migrated != stored) runCatching { store.write(json.encodeToString(migrated)) }
        return migrated
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (byte in this@toHex) {
            val value = byte.toInt() and 0xff
            append(HEX_CHARACTERS[value ushr 4])
            append(HEX_CHARACTERS[value and 0x0f])
        }
    }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0)
        return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private fun constantTimeEquals(first: ByteArray, second: ByteArray): Boolean {
        if (first.size != second.size) return false
        var difference = 0
        first.indices.forEach { index ->
            difference = difference or (first[index].toInt() xor second[index].toInt())
        }
        return difference == 0
    }

    private companion object {
        const val HEX_CHARACTERS = "0123456789abcdef"
    }
}

/** App-wide auth instance backed by the platform vault and PBKDF2-SHA256 (600k iterations). */
object LocalAuthRepository : LocalAuthManager(VaultCredentialStore, Pbkdf2PasswordHasher)
