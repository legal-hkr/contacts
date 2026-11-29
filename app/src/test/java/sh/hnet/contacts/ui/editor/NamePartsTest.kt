package sh.hnet.contacts.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class NamePartsTest {
    @Test
    fun anotherAppsFullNameIsSplitIntoGivenAndFamily() {
        assertEquals(mapOf("data2" to "Jan", "data3" to "Kowalski"), nameParts(" Jan  Kowalski "))
        assertEquals(mapOf("data2" to "Anna Maria", "data3" to "Nowak"), nameParts("Anna Maria Nowak"))
        assertEquals(mapOf("data2" to "Madonna"), nameParts("Madonna"))
        assertEquals(emptyMap<String, String>(), nameParts("   "))
    }
}
