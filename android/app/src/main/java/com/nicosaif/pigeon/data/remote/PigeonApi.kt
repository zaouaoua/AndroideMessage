package com.nicosaif.pigeon.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * API REST du back-end. L'URL de base est un hôte factice ([BaseUrlInterceptor.PLACEHOLDER_BASE_URL])
 * réécrit à chaque requête à partir de l'URL saisie par l'utilisateur.
 */
interface PigeonApi {

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): TokenResponse

    @FormUrlEncoded
    @POST("auth/login")
    suspend fun login(
        @Field("username") username: String,
        @Field("password") password: String,
    ): TokenResponse

    @GET("users/me")
    suspend fun me(): UserDto

    @GET("users")
    suspend fun searchUsers(@Query("search") search: String): List<UserDto>

    @GET("conversations")
    suspend fun conversations(): List<ConversationDto>

    @POST("conversations")
    suspend fun createConversation(@Body body: CreateConversationRequest): ConversationDto

    @GET("conversations/{id}")
    suspend fun conversation(@Path("id") id: Long): ConversationDto

    @GET("conversations/{id}/messages")
    suspend fun messages(
        @Path("id") conversationId: Long,
        @Query("before") before: Long? = null,
        @Query("after") after: Long? = null,
        @Query("limit") limit: Int? = null,
    ): List<MessageDto>

    @POST("conversations/{id}/messages")
    suspend fun sendText(
        @Path("id") conversationId: Long,
        @Body body: SendTextRequest,
    ): MessageDto

    @Multipart
    @POST("conversations/{id}/messages/media")
    suspend fun sendMedia(
        @Path("id") conversationId: Long,
        @Part("kind") kind: RequestBody,
        @Part("client_id") clientId: RequestBody,
        @Part("duration_ms") durationMs: RequestBody?,
        @Part file: MultipartBody.Part,
    ): MessageDto

    companion object {
        const val PAGE_SIZE = 50
    }
}
