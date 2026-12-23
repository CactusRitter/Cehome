package com.cehome.app.films

/**
 * The barcode on the back of a box (EAN, or UPC on American editions): it is different for each edition of a film. Its
 * last digit checks the others, so a mistyped code is noticed.
 */
object BoxCode {
    fun digits(text: String): String = text.filter { it in '0'..'9' }

    /** What is kept of what was typed or scanned: only the digits, or null if there are none. */
    fun clean(text: String): String? = digits(text).ifEmpty { null }

    /** Whether the numbers add up (8, 12, 13 or 14 digits with the right last one). */
    fun valid(code: String): Boolean {
        val d = digits(code)
        if (d.length != 8 && d.length !in 12..14) return false
        // From the right, without the check digit: 3, 1, 3, 1…
        val sum = d.dropLast(1).reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 3 else 1 }.sum()
        return (10 - sum % 10) % 10 == d.last() - '0'
    }

    /** An American UPC and the same code read as an EAN differ only in the zeros in front. */
    fun same(a: String, b: String): Boolean = digits(a).trimStart('0').let { it.isNotEmpty() && it == digits(b).trimStart('0') }

    /** "5 051893 239485", as printed on the box. */
    fun shown(code: String): String = when (code.length) {
        13 -> code.take(1) + " " + code.substring(1, 7) + " " + code.substring(7)
        12 -> code.take(1) + " " + code.substring(1, 6) + " " + code.substring(6, 11) + " " + code.last()
        else -> code
    }
}
