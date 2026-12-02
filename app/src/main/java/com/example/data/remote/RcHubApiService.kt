package com.example.data.remote

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.QueryMap
import retrofit2.http.Url

interface RcHubApiService {

    @GET
    suspend fun getHealth(@Url url: String): Response<ResponseBody>

    @GET
    suspend fun getGeneric(
        @Url url: String,
        @HeaderMap headers: Map<String, String>,
        @QueryMap queries: Map<String, String> = emptyMap()
    ): Response<ResponseBody>

    @POST
    suspend fun postGeneric(
        @Url url: String,
        @HeaderMap headers: Map<String, String>,
        @Body body: RequestBody
    ): Response<ResponseBody>
}
