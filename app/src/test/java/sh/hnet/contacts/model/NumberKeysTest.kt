package sh.hnet.contacts.model

import com.google.i18n.phonenumbers.PhoneNumberUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dialer's `PhoneBookTest` cases for the key Contacts now shares with it, and what Contacts does with it: the page, the duplicates. */
class NumberKeysTest {
    @After
    fun noRegions() {
        NumberKeys.region = ""
        NumberKeys.homeRegion = null
    }

    private fun phone(number: String, raw: Long, default: Boolean = false) = Detail(DetailKind.PHONE, number, 2, null, default, raw, raw * 100 + number.length)

    private fun dup(id: Long, vararg numbers: String) = DupContact(id, "osoba $id", numbers.toSet(), emptySet(), emptySet())

    @Test
    fun theSameNumberTwiceShowsOnceOnThePage() {
        NumberKeys.region = "PL"
        val values = listOf(phone("+48 601 234 567", raw = 1), phone("601234567", raw = 2, default = true), phone("22 610 44 18", raw = 2))
        val shown = Details.distinct(values, listOf(1, 2), NumberKeys.keyer(values.map { it.value }))
        assertEquals(listOf("+48 601 234 567", "22 610 44 18"), shown.map { it.value })
        assertTrue(shown[0].isDefault)
    }

    @Test
    fun aShortNationalNumberHasOneKeyWithAndWithoutItsCode() {
        // Denmark, Austria, Germany: national numbers of eight digits or fewer, once told apart by their last nine digits
        val util = PhoneNumberUtil.getInstance()
        for (region in listOf("DK", "AT", "DE", "SE", "PL", "GB", "US")) {
            NumberKeys.region = region
            val example = util.getExampleNumber(region)
            val national = util.format(example, PhoneNumberUtil.PhoneNumberFormat.NATIONAL)
            val international = util.format(example, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL)
            assertEquals(region, NumberKeys.of(international).key, NumberKeys.of(national).key)
            assertTrue(region, NumberKeys.same(international, national))
            // The duplicate search meets them too, though their last digits differ (the code review of 1 Dec 2026)
            assertEquals(region, 1, Duplicates.find(listOf(dup(1, international), dup(2, national)), emptySet()).size)
        }
    }

    @Test
    fun numbersThatOnlyEndAlikeAreTwo() {
        // US numbers of two area codes with the same seven digits: once one number on the page and one contact in the duplicates
        NumberKeys.region = "US"
        assertNotEquals(NumberKeys.of("+1 212 736 5000").key, NumberKeys.of("+1 312 736 5000").key)
        assertFalse(NumberKeys.same("+1 212 736 5000", "(312) 736-5000"))
        assertTrue(NumberKeys.same("+1 212 736 5000", "212-736-5000"))
        val values = listOf(phone("+1 212 736 5000", raw = 1), phone("+1 312 736 5000", raw = 1))
        assertEquals(2, Details.distinct(values, listOf(1), NumberKeys.keyer(values.map { it.value })).size)
        assertTrue(Duplicates.find(listOf(dup(1, "+1 212 736 5000"), dup(2, "+1 312 736 5000")), emptySet()).isEmpty())
    }

    @Test
    fun aPauseOrAnExtensionIsNoPartOfTheKey() {
        NumberKeys.region = "PL"
        for (number in listOf("+48 22 123 45 67,,12", "22 123 45 67;99", "+48 22 123 45 67 wew. 12", "22 123 45 67 ext. 12", "22 123 45 67 x12", "22 123 45 67p12")) {
            assertEquals(number, "+48221234567", NumberKeys.of(number).key)
        }
    }

    @Test
    fun lettersAreTheKeysTheyAreOn() {
        NumberKeys.region = "US"
        assertEquals(NumberKeys.of("1-800-356-9377").key, NumberKeys.of("1-800-FLOWERS").key)
    }

    @Test
    fun aNumberThatCantBeReadIsMatchedByItsLastDigits() {
        NumberKeys.region = "PL"
        assertFalse(NumberKeys.of("0 601 234 56").exact)
        assertTrue(NumberKeys.same("0 601 234 56", "060123456"))
        // On the page it goes with the contact's only valid number that ends alike, or stays itself
        val values = listOf(phone("+48 601 234 567", raw = 1), phone("48601234567 ", raw = 2), phone("0 601 234 56", raw = 2))
        assertEquals(2, Details.distinct(values, listOf(1, 2), NumberKeys.keyer(values.map { it.value })).size)
    }

    @Test
    fun aShortNumberIsOneOnlyWhole() {
        NumberKeys.region = "PL"
        assertTrue(NumberKeys.same("19191", "19 191"))
        assertFalse(NumberKeys.same("19191", "1919"))
        assertFalse(NumberKeys.same("19191", "+48 22 191 91"))
        assertTrue(NumberKeys.same("12", "12"))
        assertFalse(NumberKeys.same("12", "112"))
        // The import's "already exists" counts 112 (the same name is asked for too); the duplicate search doesn't
        assertTrue(NumberKeys.same("112", "112"))
        assertTrue(Duplicates.find(listOf(dup(1, "112"), dup(2, "112")), emptySet()).isEmpty())
    }

    @Test
    fun aCodeIsNoOnesNumber() {
        NumberKeys.region = "PL"
        assertFalse(NumberKeys.of("*100#").exact)
    }

    @Test
    fun aNationalNumberReadInTheWrongCountryIsStillOne() {
        // A Polish contact stored without +48 on a phone whose SIM is German: read as +49 609 111 222, valid there too
        NumberKeys.region = "DE"
        assertTrue(NumberKeys.of("609 111 222").exact)
        assertTrue(NumberKeys.same("609 111 222", "+48609111222"))
        // Two numbers both written with their codes are what they say (00 is a code too)
        assertFalse(NumberKeys.same("+49 609 111 222", "+48609111222"))
        assertFalse(NumberKeys.same("0049 609 111 222", "+48609111222"))
        assertEquals(1, Duplicates.find(listOf(dup(1, "609 111 222"), dup(2, "+48 609 111 222")), emptySet()).size)
    }

    @Test
    fun theOwnersEmulatorStillJoinsAPolishNumberWithAndWithoutItsCode() {
        // Region US (the emulator's network), the phone's region setting Polish: the reason the nine digits were chosen (17 Nov 2026)
        NumberKeys.region = "US"
        NumberKeys.homeRegion = "PL"
        assertEquals("+48609111222", NumberKeys.of("609 111 222").key)
        assertEquals(1, Duplicates.find(listOf(dup(1, "+48 609 111 222"), dup(2, "609111222")), emptySet()).size)
        // Without a region setting the last digits still join them
        NumberKeys.homeRegion = null
        assertEquals(1, Duplicates.find(listOf(dup(1, "+48 609 111 222"), dup(2, "609111222")), emptySet()).size)
    }

    @Test
    fun aSwitchboardsNumberJoinsNoOne() {
        NumberKeys.region = "PL"
        val office = (1L..11L).map { dup(it, "+48 22 123 45 67") }
        assertTrue(Duplicates.find(office, emptySet()).isEmpty())
    }

    @Test
    fun aSwitchboardAndItsDirectLineAreTwoNumbersOfAContact() {
        // The code review of 1 Dec 2026: once one value in the editor, so a change of it wrote over the direct line
        NumberKeys.region = "PL"
        val values = listOf(phone("+48 22 123 45 67", raw = 1), phone("+48 22 123 45 67,,12", raw = 1), phone("22 123 45 67,,12", raw = 2))
        assertEquals(listOf("+48 22 123 45 67", "+48 22 123 45 67,,12"), Details.distinct(values, listOf(1, 2), NumberKeys.keyer(values.map { it.value })).map { it.value })
        assertFalse(NumberKeys.same("+48 22 123 45 67", "+48 22 123 45 67,,12"))
        // One extension in any notation is one number
        assertTrue(NumberKeys.same("22 123 45 67 ext. 12", "+48221234567 x12"))
        assertTrue(NumberKeys.same("+48 22 123 45 67 wew. 12", "22 123 45 67x12"))
        assertTrue(NumberKeys.same("+48 22 123 45 67;99", "221234567w99"))
        // Two people of one office with their own lines are no duplicates
        assertTrue(Duplicates.find(listOf(dup(1, "+48 22 123 45 67,,12"), dup(2, "+48 22 123 45 67,,13")), emptySet()).isEmpty())
    }

    @Test
    fun aNumberThatCantBeReadIsNoValidOneThatOnlyEndsAlike() {
        // A US number without +1 on a Polish SIM can't be read; it isn't +1 212 736 5000, though both end in 127365000
        NumberKeys.region = "PL"
        assertFalse(NumberKeys.of("(312) 736-5000").exact)
        assertFalse(NumberKeys.same("(312) 736-5000", "+1 212 736 5000"))
        val values = listOf(phone("+1 212 736 5000", raw = 1), phone("(312) 736-5000", raw = 2))
        assertEquals(2, Details.distinct(values, listOf(1, 2), NumberKeys.keyer(values.map { it.value })).size)
        // Written with its code in another way it still is
        assertTrue(NumberKeys.same("0048 609 111 222", "+48 609 111 222"))
    }

    @Test
    fun pausesAndWaitsAreSplitOffForFormatting() {
        assertEquals("+48 22 123 45 67" to ",,12", NumberKeys.splitPostDial("+48 22 123 45 67,,12"))
        assertEquals("601234567" to ";99", NumberKeys.splitPostDial("601234567;99"))
        assertEquals("601234567" to "", NumberKeys.splitPostDial("601234567"))
    }
}
