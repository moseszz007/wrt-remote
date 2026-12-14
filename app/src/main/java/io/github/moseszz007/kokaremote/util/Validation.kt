package io.github.moseszz007.kokaremote.util

object Validation {
	fun normalizeMac(input: String): String? {
		val clean = input
			.replace(":", "")
			.replace("-", "")
			.replace(".", "")
			.replace(" ", "")
			.trim()
		if (clean.length != 12) return null
		if (!clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
		return clean.uppercase()
	}

	fun isValidPortSpec(input: String): Boolean {
		val v = input.trim()
		if (v.isEmpty()) return true
		val range = Regex("""(\d{1,5})\s*-\s*(\d{1,5})""")
		val m = range.matchEntire(v)
		if (m != null) {
			val a = m.groupValues[1].toIntOrNull() ?: return false
			val b = m.groupValues[2].toIntOrNull() ?: return false
			return a in 1..65535 && b in 1..65535 && a <= b
		}
		val single = v.toIntOrNull() ?: return false
		return single in 1..65535
	}

	fun isValidZeroTierId(id: String): Boolean {
		val trimmed = id.trim()
		if (trimmed.length != 16) return false
		return trimmed.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
	}

	fun splitList(raw: String): List<String> {
		return raw.split(',', ' ', '\t', '\n')
			.map { it.trim() }
			.filter { it.isNotEmpty() }
	}

	fun abbreviateKey(key: String, keep: Int = 8): String {
		if (key.length <= keep * 2 + 3) return key
		return key.take(keep) + "…" + key.takeLast(keep)
	}
}
