package com.nicosaif.pigeon.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {

    @Test
    fun normalize() {
        assertEquals("http://10.0.2.2:8000", ServerUrl.normalize("http://10.0.2.2:8000/"))
        assertEquals("http://192.168.1.5:8000", ServerUrl.normalize(" 192.168.1.5:8000 "))
        assertEquals("https://pigeon.example.org", ServerUrl.normalize("https://pigeon.example.org"))
        assertEquals("https://example.org/pigeon", ServerUrl.normalize("https://example.org/pigeon/"))
        assertNull(ServerUrl.normalize(""))
        assertNull(ServerUrl.normalize("ftp://example.org"))
    }

    @Test
    fun resolve() {
        assertEquals("http://10.0.2.2:8000/media/42", ServerUrl.resolve("http://10.0.2.2:8000", "/media/42"))
        assertEquals("https://h/p/media/42", ServerUrl.resolve("https://h/p/", "/media/42"))
    }
}
