package sh.hnet.contacts.model

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.Phonenumber
import java.util.Locale

/**
 * What makes two phone numbers one (SPEC §9.2, §9.5), as Dialer's `PhoneBook` keys them (the owner, 30 Nov 2026: Contacts takes Dialer's key over the last nine digits). Pure Kotlin with libphonenumber, so tested on the JVM.
 *
 * A number valid where the app reads it is known by its E.164 ([Keys.key]), so the numbers of one person agree in any notation and numbers that only end alike (US 212 and 312 with the same seven digits) don't; any other number by its last nine digits ([Keys.loose], shorter ones whole), as before.
 */
object NumberKeys {
    /** Digits a number that can't be read is compared by: the national number in most countries, Poland's included. */
    private const val NATIONAL_DIGITS = 9

    /** Numbers this short say nothing about whose they are: they agree only whole (as before), never with a longer number. */
    private const val MIN_DIGITS = 3

    /**
     * The region national numbers are read in: the SIM's country (the user's own, also while roaming: a contact stored as "609 111 222" stays Polish in Germany), else the network's, else the phone's region setting; set by the app.
     */
    @Volatile
    var region: String = ""

    /** The phone's own region setting (System › Languages, the first language's region), for a number valid only there; set by the app. */
    @Volatile
    var homeRegion: String? = null

    private val util: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }

    /**
     * A number's keys, without what follows a pause, a wait or an extension ("+48 22 123 45 67,,12" is "+48 22 123 45 67"), as Dialer finds a caller by them. [national]: written without its country code, so the country it was read in is the app's guess; [code] the country code of a valid one; [digits] those of the dialed part as written; [tail] what follows it in one notation ([postDial]), which Contacts compares too: a switchboard and its direct line are two numbers of a contact (the code review of 1 Dec 2026).
     */
    data class Keys(val key: String, val loose: String, val national: Boolean = false, val code: Int = 0, val digits: String = "", val tail: String = "") {
        /** [key] is the E.164 of a valid number. */
        val exact: Boolean get() = key.startsWith('+')
    }

    private val cache = object : LinkedHashMap<String, Keys>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Keys>?): Boolean = size > CACHE_SIZE
    }

    /** [number]'s keys, worked out once per number and regions (the duplicate search asks for every number of the book). */
    fun of(number: String): Keys {
        val region = region
        val home = homeRegion
        val id = "$region|$home|$number"
        synchronized(cache) { cache[id] }?.let { return it }
        val network = network(number)
        val digits = network.filter { it in '0'..'9' }
        val loose = if (digits.length > NATIONAL_DIGITS) digits.takeLast(NATIONAL_DIGITS) else digits
        // A code (*100#) is never a number of someone's
        val valid = if (network.any { it == '*' || it == '#' }) null else valid(network, region, home)
        val keys = (valid ?: Keys(loose, loose)).copy(digits = digits, tail = postDial(number))
        synchronized(cache) { cache[id] = keys }
        return keys
    }

    /**
     * Whether [a] and [b] are one number: the same E.164 when both are valid, or the same last digits of two numbers of different countries one of which was written without its code (read in the wrong country); else the same last digits (one of them can't be read as a number). Short numbers only whole; numbers without digits never.
     */
    fun same(a: String, b: String): Boolean {
        val x = of(a)
        val y = of(b)
        if (x.loose.isEmpty() || y.loose.isEmpty() || x.tail != y.tail) return false
        if (x.loose.length < MIN_DIGITS || y.loose.length < MIN_DIGITS) return x.loose == y.loose
        if (x.exact && y.exact) return x.key == y.key || (x.loose == y.loose && misread(x, y))
        if (x.exact) return x.loose == y.loose && written(x, y)
        if (y.exact) return x.loose == y.loose && written(y, x)
        return x.loose == y.loose
    }

    /**
     * Whether [other], which can't be read, is [valid] written some other way: its digits end the E.164's or the other way round ("609111222" and "0048609111222" are +48 609 111 222). Not just the same last digits: "(312) 736-5000" isn't +1 212 736 5000 (the code review of 1 Dec 2026: the editor would have joined them into one value and a change of it written over both).
     */
    private fun written(valid: Keys, other: Keys): Boolean {
        val e164 = valid.key.drop(1)
        return e164.endsWith(other.digits) || other.digits.endsWith(e164)
    }

    /** Two valid numbers with the same last digits whose countries differ where one was only guessed: the same number read in the wrong country. */
    private fun misread(a: Keys, b: Keys): Boolean = a.code != b.code && (a.national || b.national)

    /**
     * A key for each of [numbers] (a contact's, the editor's), for showing a number kept by two joined entries once: the E.164 of a valid one; a number that can't be read takes its contact's only valid number it is written of ([written]), else its last digits; a number without digits is itself. What follows a pause or an extension is part of it: the editor writes a change of a value to every entry it groups, so a switchboard and its direct line grouped as one would have lost the line.
     */
    fun keyer(numbers: Collection<String>): (String) -> String {
        val exact = numbers.map(::of).filter { it.exact }.distinctBy { it.key }
        return { number ->
            val keys = of(number)
            val key = if (keys.exact) keys.key else exact.filter { it.loose == keys.loose && written(it, keys) }.singleOrNull()?.key ?: keys.key
            if (key.isEmpty()) number.trim() else key + keys.tail
        }
    }

    /**
     * [number] as it is dialed up to its first pause, wait or extension: "p" and "w" after a digit and the extension words ("ext.", "x", "wew.") before digits end it; other letters are the keys they are on ("1-800-FLOWERS"); a SIP address (with `@`) is used as it is.
     */
    fun network(number: String): String {
        if ('@' in number) return number.trim()
        return PhoneNumberUtil.convertAlphaCharactersInNumber(number.substring(0, dialedEnd(number))).trim()
    }

    /** Where [number]'s dialed part ends: at its first `,` or `;`, or before an extension ([EXTENSION]). */
    private fun dialedEnd(number: String): Int {
        val cut = number.indexOfFirst { it == ',' || it == ';' }.let { if (it < 0) number.length else it }
        return EXTENSION.find(number.substring(0, cut))?.range?.first ?: cut
    }

    /**
     * What [number] dials after its dialed part, in one notation: digits, `*` and `#` as they are, a pause (`,`, `p`) as `,`, a wait (`;`, `w`) as `;`, an extension word as `x`; spaces and dots dropped ("ext. 12" and "x12" are "x12", ",,12" and "pp12" are ",,12"). Empty for none and for a SIP address.
     */
    fun postDial(number: String): String {
        if ('@' in number) return ""
        val rest = EXTENSION_WORD.replace(number.substring(dialedEnd(number)), "x")
        return buildString {
            for (c in rest) when {
                c in '0'..'9' || c == '*' || c == '#' || c == 'x' -> append(c)
                c == ',' || c == 'p' || c == 'P' -> append(',')
                c == ';' || c == 'w' || c == 'W' -> append(';')
            }
        }
    }

    /** An extension word, longest first, so that "wew" isn't read as a wait. */
    private val EXTENSION_WORD = Regex("(?i)(?:extension|ext|wew|x)\\.?")

    /** "p", "w" after a digit; an extension word after a digit and before one. */
    private val EXTENSION = Regex("(?i)(?<=[0-9])\\s*(?:[pw](?![a-z])|(?:x|ext|extension|wew)\\.?\\s*(?=[0-9]))")

    /** [number] when it is valid read in [region], else in [home] for a number valid only there (not one written with `+`); null otherwise (also for a short number, which isn't one). */
    private fun valid(number: String, region: String, home: String?): Keys? {
        val first = region.uppercase(Locale.ROOT)
        fun read(where: String) = try {
            util.parseAndKeepRawInput(number, where).takeIf(util::isValidNumber)
        } catch (_: NumberParseException) {
            null
        }
        val parsed = read(first) ?: home?.uppercase(Locale.ROOT)?.takeIf { it.length == 2 && it != first && !number.trimStart().startsWith('+') }?.let(::read) ?: return null
        val digits = number.filter { it in '0'..'9' }
        val loose = if (digits.length > NATIONAL_DIGITS) digits.takeLast(NATIONAL_DIGITS) else digits
        val national = parsed.countryCodeSource == Phonenumber.PhoneNumber.CountryCodeSource.FROM_DEFAULT_COUNTRY
        return Keys(util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164), loose, national, parsed.countryCode)
    }

    /** [number] split where what is dialed after a pause or wait begins (the first `,` or `;`): "+48 22 123 45 67,,12" is "+48 22 123 45 67" and ",,12". */
    fun splitPostDial(number: String): Pair<String, String> {
        val at = number.indexOfFirst { it == ',' || it == ';' }
        return if (at < 0) number to "" else number.substring(0, at).trimEnd() to number.substring(at)
    }

    // Room for a large address book: the duplicate search reads every number
    private const val CACHE_SIZE = 16_384
}
