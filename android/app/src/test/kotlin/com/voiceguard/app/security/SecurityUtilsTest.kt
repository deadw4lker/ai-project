package com.voiceguard.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityUtilsTest {

  @Test
  fun saltedHashIsDeterministicAndHidesRawNumber() {
    val hash1 = SecurityUtils.hashIdentifier("+91 9876543210", "salt-a")
    val hash2 = SecurityUtils.hashIdentifier("+91 9876543210", "salt-a")
    val hashDifferentSalt = SecurityUtils.hashIdentifier("+91 9876543210", "salt-b")

    assertEquals(64, hash1.length)
    assertEquals(hash1, hash2)
    assertNotEquals(hash1, hashDifferentSalt)
    assertFalse(hash1.contains("9876543210"))
  }

  @Test
  fun httpsOnlyPolicyRejectsCleartextHttp() {
    assertFalse(SecurityUtils.isValidBackendUrl("http://api.voiceguard.example", requireHttpsOnly = true))
    assertTrue(SecurityUtils.isValidBackendUrl("https://api.voiceguard.example", requireHttpsOnly = true))
    assertTrue(SecurityUtils.isValidBackendUrl("http://10.0.2.2:8000", requireHttpsOnly = false))
  }
}
