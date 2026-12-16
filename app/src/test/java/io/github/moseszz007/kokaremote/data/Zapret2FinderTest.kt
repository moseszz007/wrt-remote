package io.github.moseszz007.kokaremote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Zapret2FinderTest {

	private fun repo(): RouterRepository {
		val unsafeClass = Class.forName("sun.misc.Unsafe")
		val field = unsafeClass.getDeclaredField("theUnsafe")
		field.isAccessible = true
		val unsafe = field.get(null)
		val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
		return allocate.invoke(unsafe, RouterRepository::class.java) as RouterRepository
	}

	@Test
	fun buildZapret2FinderArgs_normalizesDomainsAndBuildsArgs() {
		val args = repo().buildZapret2FinderArgs(
			Zapret2FinderRequest(
				builtin = true,
				domains = listOf("rutracker.org", " YouTube.com "),
				level = "veryquick",
				jobs = 24,
				timeoutSec = 3,
				maxFound = 5
			)
		)

		assertTrue(args.contains("--builtin"))
		assertTrue(args.contains("-d rutracker.org"))
		assertTrue(args.contains("-d youtube.com"))
		assertTrue(args.contains("--scan veryquick"))
		assertTrue(args.contains("--jobs 24"))
		assertTrue(args.contains("--timeout 3"))
		assertTrue(args.contains("--max-found 5"))
	}

	@Test(expected = IllegalArgumentException::class)
	fun buildZapret2FinderArgs_invalidDomain_throws() {
		repo().buildZapret2FinderArgs(
			Zapret2FinderRequest(builtin = true, domains = listOf("bad domain"))
		)
	}

	@Test(expected = IllegalArgumentException::class)
	fun buildZapret2FinderArgs_emptyWithoutBuiltin_throws() {
		repo().buildZapret2FinderArgs(
			Zapret2FinderRequest(builtin = false, domains = emptyList())
		)
	}

	@Test(expected = IllegalArgumentException::class)
	fun buildZapret2FinderArgs_invalidLevel_throws() {
		repo().buildZapret2FinderArgs(
			Zapret2FinderRequest(builtin = true, level = "fast")
		)
	}

	@Test
	fun parseZapret2FinderOutput_parsesJsonAndLog() {
		val raw = """
			=== zapret2-finder ===
			* system detection
			...
			* testing 102 strategies against 7 blocked hosts...
			{
			  "total_hosts": 7,
			  "results": [
			    {"fixed": 7, "total": 7, "strategy": "--lua-desync=fake:blob=fake_default_tls:tcp_md5:repeats=1"}
			  ]
			}
		""".trimIndent()

		val (totalHosts, results) = repo().parseZapret2FinderOutput(raw)
		val log = repo().zapret2FinderLog(raw)

		assertEquals(7, totalHosts)
		assertEquals(1, results.size)
		assertEquals(7, results[0].fixed)
		assertEquals(7, results[0].total)
		assertEquals("--lua-desync=fake:blob=fake_default_tls:tcp_md5:repeats=1", results[0].strategy)
		assertTrue(log.contains("=== zapret2-finder ==="))
		assertTrue(!log.contains("\"total_hosts\""))
	}

	@Test
	fun parseZapret2FinderOutput_noJson_returnsEmpty() {
		val raw = "=== zapret2-finder ===\nno json here\n"
		val (totalHosts, results) = repo().parseZapret2FinderOutput(raw)
		assertEquals(0, totalHosts)
		assertTrue(results.isEmpty())
	}

	@Test
	fun sanitizeZapret2Strategy_validAndInvalid() {
		val repo = repo()
		assertEquals(
			"--lua-desync=fake:blob=fake_default_tls:tcp_md5:repeats=1",
			repo.sanitizeZapret2Strategy("  --lua-desync=fake:blob=fake_default_tls:tcp_md5:repeats=1  ")
		)
		assertEquals("a b", repo.sanitizeZapret2Strategy("a\nb"))
		assertNull(repo.sanitizeZapret2Strategy("\"; rm -rf /"))
		assertNull(repo.sanitizeZapret2Strategy(""))
	}

	@Test
	fun zapret2BlobNames_extractsUniqueAndSkipsHex() {
		val names = repo().zapret2BlobNames("fake:blob=fake_default_tls:tcp_md5 blob=0x00000000 blob=other.bin blob=fake_default_tls")
		assertEquals(listOf("fake_default_tls", "other.bin"), names)
	}
}
