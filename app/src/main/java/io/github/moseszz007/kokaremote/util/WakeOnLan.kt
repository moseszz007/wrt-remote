package io.github.moseszz007.kokaremote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object WakeOnLan {
	suspend fun send(mac: String): Boolean = withContext(Dispatchers.IO) {
		runCatching {
			val bytes = parseMac(mac) ?: return@runCatching false
			val payload = ByteArray(6 + 16 * 6)
			for (i in 0 until 6) payload[i] = 0xFF.toByte()
			for (i in 0 until 16) {
				System.arraycopy(bytes, 0, payload, 6 + i * 6, 6)
			}
			val address = InetAddress.getByName("255.255.255.255")
			val ports = intArrayOf(9, 7)
			var sent = false
			DatagramSocket().use { socket ->
				socket.broadcast = true
				for (port in ports) {
					val ok = runCatching {
						socket.send(DatagramPacket(payload, payload.size, address, port))
					}.isSuccess
					if (ok) sent = true
				}
			}
			sent
		}.getOrDefault(false)
	}

	private fun parseMac(mac: String): ByteArray? {
		val clean = mac.replace(":", "").replace("-", "").replace(".", "").trim()
		if (clean.length != 12) return null
		if (!clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
		return ByteArray(6) { i ->
			clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
		}
	}
}
