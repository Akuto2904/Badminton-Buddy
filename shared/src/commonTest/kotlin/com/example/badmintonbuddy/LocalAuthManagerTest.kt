package com.example.badmintonbuddy

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalAuthManagerTest {
    private class MemoryStore(var value: String? = null) : CredentialStore {
        override fun read(): String? = value
        override fun write(value: String?) { this.value = value }
    }

    /** Fast deterministic stand-in for PBKDF2: depends on both password and salt, never suspends. */
    private val fakeHasher = PasswordHasher { password, salt -> password.encodeToByteArray() + salt }

    private fun manager(store: MemoryStore = MemoryStore()): LocalAuthManager {
        var counter = 0
        return LocalAuthManager(store, fakeHasher) { ByteArray(16) { (counter++).toByte() } }
    }

    /** Runs a non-suspending suspend block to completion without a coroutines-test dependency. */
    private fun <T> runSync(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
        return checkNotNull(outcome) { "Block suspended unexpectedly" }.getOrThrow()
    }

    @Test
    fun multipleAccountsCanBeCreatedAndSwitched() {
        val store = MemoryStore()
        val auth = manager(store)
        assertTrue(runSync { auth.signUp("ana@club.com", "password-a") }.success)
        auth.signOut()
        assertTrue(runSync { auth.signUp("Ben@Club.com ", "password-b") }.success)
        assertEquals("ben@club.com", auth.currentUser.value?.email)
        assertEquals(listOf("ana@club.com", "ben@club.com"), auth.accounts.value.map { it.email })

        auth.signOut()
        assertTrue(runSync { auth.signIn("ana@club.com", "password-a") }.success)
        assertEquals("ana@club.com", auth.currentUser.value?.email)
        // Each account only accepts its own password.
        auth.signOut()
        assertFalse(runSync { auth.signIn("ana@club.com", "password-b") }.success)
        assertNull(auth.currentUser.value)

        // Accounts and last-used selection survive a restart; the session does not.
        val restarted = manager(store)
        assertNull(restarted.currentUser.value)
        assertEquals(2, restarted.accounts.value.size)
        // Preselects the last account that signed in successfully (the failed attempt doesn't count).
        assertEquals("ana@club.com", restarted.savedEmail)
    }

    @Test
    fun duplicateEmailIsRefused() {
        val auth = manager()
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.signOut()
        assertFalse(runSync { auth.signUp("ANA@club.com", "another-pass") }.success)
        assertEquals(1, auth.accounts.value.size)
    }

    @Test
    fun biometricOptInIsPerAccount() {
        val auth = manager()
        runSync { auth.signUp("ana@club.com", "password-a") }
        assertTrue(auth.setBiometricEnabled(true).success)
        assertTrue(auth.biometricEnabled.value)
        auth.signOut()
        runSync { auth.signUp("ben@club.com", "password-b") }
        assertFalse(auth.biometricEnabled.value)
        auth.signOut()

        assertTrue(auth.isBiometricEnabledFor("ana@club.com"))
        assertFalse(auth.completeBiometricSignIn("ben@club.com").success)
        assertTrue(auth.completeBiometricSignIn("ana@club.com").success)
        assertEquals("ana@club.com", auth.currentUser.value?.email)
        assertFalse(auth.completeBiometricSignIn("nobody@club.com").success)
    }

    @Test
    fun changePasswordRequiresCurrentPasswordAndReplacesVerifier() {
        val store = MemoryStore()
        val auth = manager(store)
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.setBiometricEnabled(true)
        val before = store.value

        assertFalse(runSync { auth.changePassword("wrong-pass", "new-password") }.success)
        assertFalse(runSync { auth.changePassword("password-a", "short") }.success)
        assertEquals(before, store.value)

        assertTrue(runSync { auth.changePassword("password-a", "new-password") }.success)
        assertNotEquals(before, store.value)
        assertTrue(auth.isBiometricEnabledFor("ana@club.com"))

        auth.signOut()
        assertFalse(runSync { auth.signIn("ana@club.com", "password-a") }.success)
        assertTrue(runSync { auth.signIn("ana@club.com", "new-password") }.success)
    }

    @Test
    fun changePasswordRequiresSignIn() {
        val auth = manager()
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.signOut()
        assertFalse(runSync { auth.changePassword("password-a", "new-password") }.success)
    }

    @Test
    fun deleteAccountRemovesOnlyThatAccountAndSignsOut() {
        val store = MemoryStore()
        val auth = manager(store)
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.signOut()
        runSync { auth.signUp("ben@club.com", "password-b") }

        assertFalse(runSync { auth.deleteAccount("wrong-pass") }.success)
        assertEquals("ben@club.com", auth.currentUser.value?.email)

        assertTrue(runSync { auth.deleteAccount("password-b") }.success)
        assertNull(auth.currentUser.value)
        assertEquals(listOf("ana@club.com"), auth.accounts.value.map { it.email })
        assertEquals("ana@club.com", auth.savedEmail)
        assertFalse(runSync { auth.signIn("ben@club.com", "password-b") }.success)
        assertTrue(runSync { auth.signIn("ana@club.com", "password-a") }.success)

        val stored = assertNotNull(store.value)
        assertFalse("ben@club.com" in stored)
    }

    @Test
    fun deletingLastAccountLeavesNoAccounts() {
        val auth = manager()
        runSync { auth.signUp("ana@club.com", "password-a") }
        assertTrue(runSync { auth.deleteAccount("password-a") }.success)
        assertFalse(auth.hasAccount)
        assertNull(auth.savedEmail)
        assertFalse(runSync { auth.signIn("ana@club.com", "password-a") }.success)
    }

    @Test
    fun legacySingleAccountRecordIsMigrated() {
        val source = MemoryStore()
        val auth = manager(source)
        runSync { auth.signUp("ana@club.com", "password-a") }
        // Rebuild the pre-multi-account layout from the stored account fields.
        val stored = checkNotNull(source.value)
        val accountJson = stored.substringAfter("\"accounts\":[").substringBefore("]")
        val legacy = MemoryStore("""{"account":$accountJson,"biometricEnabled":true}""")

        val migrated = manager(legacy)
        assertEquals(listOf("ana@club.com"), migrated.accounts.value.map { it.email })
        assertTrue(migrated.isBiometricEnabledFor("ana@club.com"))
        assertTrue(runSync { migrated.signIn("ana@club.com", "password-a") }.success)
        assertFalse(checkNotNull(legacy.value).contains("\"account\":{"))
    }

    @Test
    fun currentEmailTracksTheSignedInAccount() {
        val auth = manager()
        assertNull(auth.currentEmail.value)
        runSync { auth.signUp("Ana@Club.com", "password-a") }
        assertEquals("ana@club.com", auth.currentEmail.value)
        auth.signOut()
        assertNull(auth.currentEmail.value)
        assertTrue(auth.completeBiometricSignIn("ana@club.com").success.not())
        runSync { auth.signIn("ana@club.com", "password-a") }
        assertEquals("ana@club.com", auth.currentEmail.value)
    }

    @Test
    fun onlyTheOriginalAccountInheritsPreAccountHistory() {
        val store = MemoryStore()
        val auth = manager(store)
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.signOut()
        runSync { auth.signUp("ben@club.com", "password-b") }
        assertEquals("ana@club.com", auth.legacyHistoryOwner)
        assertEquals("ana@club.com", manager(store).legacyHistoryOwner)

        // Once the original account is deleted, no other account inherits its old rows.
        auth.signOut()
        runSync { auth.signIn("ana@club.com", "password-a") }
        runSync { auth.deleteAccount("password-a") }
        assertNull(auth.legacyHistoryOwner)
        assertNull(manager(store).legacyHistoryOwner)
    }

    @Test
    fun deleteAccountErasesHistoryBeforeRemovingCredentials() {
        val auth = manager()
        runSync { auth.signUp("ana@club.com", "password-a") }
        val erased = mutableListOf<String>()

        runSync { auth.deleteAccount("wrong-pass") { erased += it } }
        assertEquals(emptyList(), erased, "wrong password erases nothing")

        // If erasing history fails, the account is kept so the user can retry.
        val failed = runSync { auth.deleteAccount("password-a") { error("disk full") } }
        assertFalse(failed.success)
        assertTrue(auth.hasAccount)
        assertEquals("ana@club.com", auth.currentEmail.value)

        assertTrue(runSync { auth.deleteAccount("password-a") { erased += it } }.success)
        assertEquals(listOf("ana@club.com"), erased)
        assertFalse(auth.hasAccount)
    }

    @Test
    fun sessionListenersRunBeforeTheUiSeesTheNewAccount() {
        val auth = manager()
        val seen = mutableListOf<Pair<String?, String?>>()
        // Records (listener argument, currentUser at that moment).
        auth.addSessionListener { email -> seen += email to auth.currentUser.value?.email }
        runSync { auth.signUp("ana@club.com", "password-a") }
        auth.signOut()
        assertEquals(listOf<Pair<String?, String?>>("ana@club.com" to null, null to "ana@club.com"), seen)
    }
}
