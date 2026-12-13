package com.nicosaif.pigeon.data.repository

import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class AuthErrorTest {

    private fun http(code: Int) = HttpException(
        Response.error<Any>(code, """{"detail":"x"}""".toResponseBody()),
    )

    @Test
    fun mapping() {
        assertEquals(AuthError.INVALID_CREDENTIALS, authErrorFor(http(401)))
        assertEquals(AuthError.USERNAME_TAKEN, authErrorFor(http(409)))
        assertEquals(AuthError.INVALID_INPUT, authErrorFor(http(422)))
        assertEquals(AuthError.SERVER, authErrorFor(http(500)))
        assertEquals(AuthError.NETWORK, authErrorFor(IOException("timeout")))
    }
}
