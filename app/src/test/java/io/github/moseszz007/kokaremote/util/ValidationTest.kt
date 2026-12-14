package io.github.moseszz007.kokaremote.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {

	@Test
	fun normalizeMac_validFormats() {
		assertEquals("AABBCCDDEEFF", Validation.normalizeMac("aa:bb:cc:dd:ee:ff"))
		assertEquals("AABBCCDDEEFF", Validation.normalizeMac("aabb.ccdd.eeff"))
		assertEquals("AABBCCDDEEFF", Validation.normalizeMac("AA-BB-CC-DD-EE-FF"))
	}

	@Test
	fun normalizeMac_invalid() {
		assertNull(Validation.normalizeMac(""))
		assertNull(Validation.normalizeMac("zz"))
		assertNull(Validation.normalizeMac("aabbccddee"))
	}

	@Test
	fun isValidPortSpec_valid() {
		assertTrue(Validation.isValidPortSpec(""))
		assertTrue(Validation.isValidPortSpec("80"))
		assertTrue(Validation.isValidPortSpec("65535"))
		assertTrue(Validation.isValidPortSpec("1-65535"))
		assertTrue(Validation.isValidPortSpec("1000 - 2000"))
	}

	@Test
	fun isValidPortSpec_invalid() {
		assertFalse(Validation.isValidPortSpec("0"))
		assertFalse(Validation.isValidPortSpec("65536"))
		assertFalse(Validation.isValidPortSpec("200-100"))
		assertFalse(Validation.isValidPortSpec("abc"))
		assertFalse(Validation.isValidPortSpec("1-"))
		assertFalse(Validation.isValidPortSpec("-5"))
	}

	@Test
	fun isValidZeroTierId_valid() {
		assertTrue(Validation.isValidZeroTierId("8056c2e21c000001"))
		assertTrue(Validation.isValidZeroTierId("8056C2E21C000001"))
	}

	@Test
	fun isValidZeroTierId_invalid() {
		assertFalse(Validation.isValidZeroTierId("8056c2e21c0000"))
		assertFalse(Validation.isValidZeroTierId("8056c2e21c0000011"))
		assertFalse(Validation.isValidZeroTierId("8056c2e21c00000g"))
	}

	@Test
	fun splitList_basic() {
		assertEquals(listOf("lan", "guest"), Validation.splitList("lan guest"))
		assertEquals(listOf("a", "b", "c"), Validation.splitList("a, b ,, c"))
		assertEquals(emptyList<String>(), Validation.splitList(""))
	}

	@Test
	fun abbreviateKey_shortUnchanged() {
		val short = "short-key"
		assertEquals(short, Validation.abbreviateKey(short))
	}

	@Test
	fun abbreviateKey_longContainsEllipsisAndExpectedLength() {
		val long = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890"
		val abbreviated = Validation.abbreviateKey(long)
		assertTrue(abbreviated.contains("…"))
		assertEquals(8 * 2 + 1, abbreviated.length)
	}
}
