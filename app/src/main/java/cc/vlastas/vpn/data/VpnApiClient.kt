package cc.vlastas.vpn.data

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.TimeUnit

val apiGson = GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create()

fun normalizeOrigin(input: String, allowHttp: Boolean): String {
    val url = input.trim().toHttpUrlOrNull() ?: throw IllegalArgumentException("Enter a valid backend URL")
    require(url.scheme == "https" || allowHttp) { "HTTPS is required" }
    require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null && url.encodedPath == "/") {
        "Enter the server origin only, for example https://vpn.example.com"
    }
    return url.toString().removeSuffix("/")
}

class SessionCookies : CookieJar {
    private var cookies: List<Cookie> = emptyList()
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) { this.cookies = cookies }
    override fun loadForRequest(url: HttpUrl) = cookies.filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() }
}

fun createApi(origin: String, token: String = "", client: OkHttpClient = OkHttpClient(), cookies: CookieJar = CookieJar.NO_COOKIES): VpnApiRoutes {
    val configured = client.newBuilder()
        .retryOnConnectionFailure(false)
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS)
        .cookieJar(cookies)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
            if (token.isNotEmpty()) request.header("Authorization", "Bearer $token")
            chain.proceed(request.build())
        }.build()
    return Retrofit.Builder().baseUrl("$origin/api/v1/")
        .client(configured).addConverterFactory(GsonConverterFactory.create(apiGson))
        .build().create(VpnApiRoutes::class.java)
}

class ApiFailure(val status: Int, message: String) : IOException(message)

fun readableFailure(error: Exception): Exception {
    if (error !is HttpException) return error
    val message = runCatching { apiGson.fromJson(error.response()?.errorBody()?.string(), ApiErrorBody::class.java)?.error?.message }.getOrNull()
    val fallback = when (error.code()) {
        401 -> "Sign in again; your access has expired or been revoked"
        403 -> "This action is not permitted"
        404 -> "This resource is no longer available"
        409 -> "Another operation or assignment conflicts with this action"
        429 -> "Too many requests; wait before trying again"
        else -> "Backend request failed (${error.code()})"
    }
    return ApiFailure(error.code(), message ?: fallback)
}
