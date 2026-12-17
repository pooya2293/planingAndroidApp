package com.example

import com.example.auth.PasswordHasher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {
    @Test
    fun `hashed password verifies correct input and rejects wrong input`() {
        val hashed = PasswordHasher.hashPassword("Sketchbook#2026")
        assertTrue(PasswordHasher.verifyPassword("Sketchbook#2026", hashed.saltBase64, hashed.hashBase64))
        assertFalse(PasswordHasher.verifyPassword("WrongPassword", hashed.saltBase64, hashed.hashBase64))
        assertFalse(PasswordHasher.verifyPassword("", hashed.saltBase64, hashed.hashBase64))
    }

    @Test
    fun `two hashes of identical password use distinct random salts`() {
        val h1 = PasswordHasher.hashPassword("SamePass123")
        val h2 = PasswordHasher.hashPassword("SamePass123")
        assertNotEquals(h1.saltBase64, h2.saltBase64)
        assertNotEquals(h1.hashBase64, h2.hashBase64)
    }
}
