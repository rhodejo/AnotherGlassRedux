package com.damn.anotherglass.extensions.contacts

import com.damn.anotherglass.extensions.contacts.PhoneType.Home
import com.damn.anotherglass.extensions.contacts.PhoneType.Mobile
import com.damn.anotherglass.extensions.contacts.PhoneType.Work
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactMatcherTest {

    private fun entry(id: Long, name: String, number: String, type: PhoneType = Mobile, starred: Boolean = false, default: Boolean = false) =
        PhoneEntry(id, name, number, type, type.name, starred, default)

    private val contacts = listOf(
        entry(1, "Mom", "555-0101"),
        entry(2, "John Smith", "555-0102"),
        entry(2, "John Smith", "555-0103", Work),
        entry(2, "John Smith", "555-0104", Home),
        entry(3, "John Doe", "555-0105", starred = true),
        entry(4, "Stephen O'Neil", "555-0106"),
        entry(5, "Zoë Müller", "555-0107"),
        entry(6, "Will", "555-0108"),
        entry(7, "Office Depot", "555-0109", Work),
        entry(8, "Ana", "555-0110", Home), entry(8, "Ana", "555-0111", Work)
    )

    private fun numbers(spoken: String) = ContactMatcher.find(spoken, contacts).map { it.number.takeLast(3) }

    private fun split(request: String) =
        ContactMatcher.split(request, contacts).let { r -> r.entries.map { it.number.takeLast(3) } to r.message }

    @Test
    fun `finds a contact`() {
        assertEquals(listOf("101"), numbers("mom"))
        assertEquals(listOf("102"), numbers("John Smith"))
        assertEquals(listOf("102"), numbers("Smith"))
        assertEquals(listOf("107"), numbers("Zoe Muller"))
        assertEquals(emptyList<String>(), numbers("Bob"))
        assertEquals(emptyList<String>(), numbers(""))
    }

    @Test
    fun `asks if there are several`() {
        assertEquals("starred first", listOf("105", "102"), numbers("John"))
        assertEquals("no mobile number", listOf("110", "111"), numbers("Ana"))
    }

    @Test
    fun `the kind of number`() {
        assertEquals(listOf("103"), numbers("John Smith at work"))
        assertEquals(listOf("104"), numbers("John Smith on his home phone"))
        assertEquals(listOf("102"), numbers("John Smith's cell"))
        assertEquals("has only one", listOf("101"), numbers("Mom at work"))
        assertEquals("is a name", listOf("109"), numbers("Office Depot"))
    }

    @Test
    fun `spelled differently`() {
        assertEquals(listOf("106"), numbers("Steven O'Neill"))
        assertEquals(listOf("106"), numbers("Steven"))
        assertEquals("the right spelling wins", listOf("105"), numbers("John Doe"))
        assertEquals(listOf("105"), numbers("Jon Doe"))
        assertEquals("something else", emptyList<String>(), numbers("Wall Street"))
    }

    @Test
    fun `where the name ends`() {
        assertEquals(listOf("101") to "I'm running late", split("Mom I'm running late"))
        assertEquals(listOf("101") to "I'm running late", split("mom that I'm running late"))
        assertEquals(listOf("102") to "see you at 5", split("John Smith saying see you at 5"))
        assertEquals(listOf("105", "102") to "see you", split("John see you"))
        assertEquals(listOf("101") to null, split("Mom"))
        assertEquals("a name can be a word", listOf("108") to "will you come", split("Will will you come"))
        assertEquals("nobody", emptyList<String>() to null, split("Bob hello"))
        assertEquals("only starts like a connecting word", listOf("101") to "thatcher is here", split("Mom thatcher is here"))
    }

    @Test
    fun `texts go to mobile phones`() {
        assertEquals("102", ContactMatcher.findForText("John Smith", contacts).single().number.takeLast(3))
    }

    @Test
    fun `the same person in two accounts`() {
        val twice = listOf(entry(1, "Bob", "+1 555 555 0199"), entry(2, "Bob", "(555) 555-0199"))
        assertEquals(1, ContactMatcher.find("Bob", twice).size)
    }

    @Test
    fun `the default number wins`() {
        val several = listOf(entry(1, "Bob", "1111"), entry(1, "Bob", "2222", Home, default = true))
        assertEquals("2222", ContactMatcher.find("Bob", several).single().number)
        assertEquals("1111", ContactMatcher.find("Bob on his mobile", several).single().number)
    }

    @Test
    fun `starred contacts`() {
        val starred = ContactMatcher.starred(listOf(
            entry(1, "zoe", "1111", starred = true),
            entry(2, "Bob", "2222", Home, starred = true, default = true), entry(2, "Bob", "3333", starred = true),
            entry(3, "Alice", "4444"),
            entry(4, "zoe", "+1 1111", starred = true) // from another account
        ))
        assertEquals(listOf("Bob", "zoe"), starred.map { it.name }.distinct())
        assertEquals("the default for calls", "2222", starred[0].forCall.number)
        assertEquals("a mobile one for texts", "3333", starred[0].forText.number)
        assertEquals(emptyList<ContactMatcher.Person>(), ContactMatcher.starred(listOf(entry(3, "Alice", "4444"))))
    }

    @Test
    fun `numbers instead of names`() {
        assertEquals("5550100", ContactMatcher.asNumber("555 0100"))
        assertEquals("+15550100", ContactMatcher.asNumber("+1 (555) 0100"))
        assertNull(ContactMatcher.asNumber("Mom"))
        assertNull(ContactMatcher.asNumber("7"))
        assertNull(ContactMatcher.asNumber("7 Eleven"))
    }
}
