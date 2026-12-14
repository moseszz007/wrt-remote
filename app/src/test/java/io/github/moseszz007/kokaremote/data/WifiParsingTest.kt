package io.github.moseszz007.kokaremote.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiParsingTest {

	@Test
	fun parseWifiStation_withLease_mapsFieldsAndUppercasesMac() {
		val obj = buildJsonObject {
			put("mac", "aa:bb:cc:dd:ee:ff")
			put("signal", -47)
			put("connected_time", 3600)
			put("rx", buildJsonObject { put("rate", 144400) })
			put("tx", buildJsonObject { put("rate", 72200) })
		}
		val lease = DhcpLease(
			mac = "AA:BB:CC:DD:EE:FF",
			ip = "192.168.1.50",
			hostname = "phone",
			expires = 120L,
			isStatic = false,
			section = null,
			reservationName = null
		)

		val station = parseWifiStation(obj, lease)

		assertEquals("AA:BB:CC:DD:EE:FF", station.mac)
		assertEquals("phone", station.hostname)
		assertEquals("192.168.1.50", station.ip)
		assertEquals(-47, station.signal)
		assertEquals(3600L, station.connectedSeconds)
		assertEquals(144, station.rxMbps)
		assertEquals(72, station.txMbps)
	}

	@Test
	fun parseWifiStation_withoutLease_setsHostnameAndIpNull() {
		val obj = Json.parseToJsonElement(
			"""{"mac":"11:22:33:44:55:66","signal":-60,"connected_time":10,"rx":{"rate":65000},"tx":{"rate":13000}}"""
		) as kotlinx.serialization.json.JsonObject

		val station = parseWifiStation(obj, null)

		assertEquals("11:22:33:44:55:66", station.mac)
		assertNull(station.hostname)
		assertNull(station.ip)
		assertEquals(-60, station.signal)
		assertEquals(10L, station.connectedSeconds)
		assertEquals(65, station.rxMbps)
		assertEquals(13, station.txMbps)
	}

	@Test
	fun parseScanNetwork_wpa2Wpa3_open_hidden_and_band() {
		val wpa2wpa3 = buildJsonObject {
			put("ssid", "MyNet")
			put("bssid", "aa:bb:cc:00:11:22")
			put("channel", 36)
			put("signal", -55)
			put(
				"encryption",
				buildJsonObject {
					put("enabled", true)
					put("wpa", buildJsonArray {
						add(kotlinx.serialization.json.JsonPrimitive(2))
						add(kotlinx.serialization.json.JsonPrimitive(3))
					})
				}
			)
		}
		val openHidden = buildJsonObject {
			put("ssid", "")
			put("bssid", "de:ad:be:ef:00:01")
			put("channel", 6)
			put("signal", -70)
			put("encryption", buildJsonObject { put("enabled", false) })
		}
		val freq6g = buildJsonObject {
			put("ssid", "SixG")
			put("bssid", "00:11:22:33:44:55")
			put("channel", 1)
			put("freq", 6135)
			put("signal", -40)
			put("encryption", buildJsonObject { put("enabled", false) })
		}

		val n1 = parseScanNetwork(wpa2wpa3)
		val n2 = parseScanNetwork(openHidden)
		val n3 = parseScanNetwork(freq6g)

		assertEquals("MyNet", n1.ssid)
		assertEquals("AA:BB:CC:00:11:22", n1.bssid)
		assertEquals(36, n1.channel)
		assertEquals("5 ГГц", n1.band)
		assertEquals(-55, n1.signal)
		assertEquals("WPA2/WPA3", n1.encryption)

		assertEquals("(скрытая)", n2.ssid)
		assertEquals("DE:AD:BE:EF:00:01", n2.bssid)
		assertEquals(6, n2.channel)
		assertEquals("2.4 ГГц", n2.band)
		assertEquals("открыта", n2.encryption)

		assertEquals("6 ГГц", n3.band)
	}
}
