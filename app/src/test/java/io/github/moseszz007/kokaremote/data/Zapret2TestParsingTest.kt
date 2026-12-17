package io.github.moseszz007.kokaremote.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Zapret2TestParsingTest {

	private val json = Json { ignoreUnknownKeys = true }

	private fun repo(): RouterRepository {
		val unsafeClass = Class.forName("sun.misc.Unsafe")
		val field = unsafeClass.getDeclaredField("theUnsafe")
		field.isAccessible = true
		val unsafe = field.get(null)
		val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
		return allocate.invoke(unsafe, RouterRepository::class.java) as RouterRepository
	}

	private fun parse(raw: String): Zapret2TestState {
		val obj = json.parseToJsonElement(raw).jsonObject
		return repo().parseZapret2TestState(obj)
	}

	@Test
	fun parseZapret2TestState_fullJson_parsesAllFields() {
		val state = parse(
			"""
			{
			  "available": true,
			  "running": false,
			  "done": true,
			  "rc": 0,
			  "mode": "all",
			  "scope": "all",
			  "index": 3,
			  "total": 10,
			  "current": "V_circular",
			  "progress_ok": 2,
			  "progress_total": 10,
			  "results": [
			    {"name": "V_circular", "ok": 1, "total": 1}
			  ],
			  "log": "some log",
			  "error": null
			}
			""".trimIndent()
		)

		assertTrue(state.available)
		assertFalse(state.running)
		assertTrue(state.done)
		assertEquals(0, state.rc)
		assertEquals("all", state.mode)
		assertEquals("all", state.scope)
		assertEquals(3, state.index)
		assertEquals(10, state.total)
		assertEquals("V_circular", state.current)
		assertEquals(1, state.results.size)
		assertEquals("V_circular", state.results[0].name)
		assertEquals(1, state.results[0].ok)
		assertEquals(1, state.results[0].total)
		assertEquals("some log", state.log)
		assertNull(state.error)
	}

	@Test
	fun parseZapret2TestState_emptyJson_returnsDefaults() {
		val state = parse("{}")

		assertFalse(state.available)
		assertFalse(state.running)
		assertFalse(state.done)
		assertNull(state.rc)
		assertEquals("", state.mode)
		assertEquals("", state.scope)
		assertEquals(0, state.index)
		assertEquals(0, state.total)
		assertEquals("", state.current)
		assertTrue(state.results.isEmpty())
		assertEquals("", state.log)
		assertNull(state.error)
	}

	@Test
	fun parseZapret2TestState_errorString_preserved() {
		val state = parse("""{"error":"подбор уже идёт"}""")

		assertEquals("подбор уже идёт", state.error)
		assertFalse(state.available)
	}

	@Test
	fun parseZapret2TestState_multipleResults_keepOrder() {
		val state = parse(
			"""
			{
			  "available": true,
			  "running": false,
			  "done": true,
			  "rc": 0,
			  "mode": "youtube",
			  "scope": "on",
			  "index": 2,
			  "total": 2,
			  "current": "",
			  "results": [
			    {"name": "V_first", "ok": 1, "total": 2},
			    {"name": "V_second", "ok": 2, "total": 2},
			    {"name": "V_third", "ok": 0, "total": 2}
			  ],
			  "log": "",
			  "error": null
			}
			""".trimIndent()
		)

		assertEquals(3, state.results.size)
		assertEquals(listOf("V_first", "V_second", "V_third"), state.results.map { it.name })
		assertEquals(listOf(1, 2, 0), state.results.map { it.ok })
		assertEquals(listOf(2, 2, 2), state.results.map { it.total })
	}
}
