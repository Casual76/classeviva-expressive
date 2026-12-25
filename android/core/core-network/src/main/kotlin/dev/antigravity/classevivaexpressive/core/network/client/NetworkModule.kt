package dev.antigravity.classevivaexpressive.core.network.client

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.datastore.SessionStorage
import dev.antigravity.classevivaexpressive.core.datastore.AccountSessionLease
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.network.BuildConfig
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import java.io.IOException
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

private const val GatewayFallbackBaseUrl = "http://127.0.0.1/"
const val DevApiKey = "Tg1NWEwNGIgIC0K"
const val UserAgent = "CVVS/std/4.1.7 Android/10"

internal data class RestRequestAccount(val lease: AccountSessionLease)

/** Bind before OkHttp's BridgeInterceptor, which restores the user request on its response. */
internal class RestAccountInterceptor(
  private val sessionStore: SessionStorage,
  private val originPolicy: RestOriginPolicy = OfficialRestOriginPolicy,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    if (!originPolicy.allows(request.url) || request.header(SkipAuthHeader) == "true") return chain.proceed(request)
    val account = request.tag(RestRequestAccount::class.java)
      ?: RestRequestAccount(expectedAccountLease() ?: sessionStore.captureAuthSnapshot().lease)
    return chain.proceed(request.newBuilder().tag(RestRequestAccount::class.java, account).build())
  }
}

internal class ClassevivaHeadersInterceptor(
  private val originPolicy: RestOriginPolicy = OfficialRestOriginPolicy,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val original = chain.request().newBuilder()
      .removeHeader(SkipAuthHeader)
      .build()
    if (!originPolicy.allows(original.url)) {
      return chain.proceed(
        original.newBuilder()
          .removeHeader("Z-Dev-ApiKey")
          .removeHeader("Z-Auth-Token")
          .build(),
      )
    }
    val request = original.newBuilder()
      .header("User-Agent", UserAgent)
      .header("Z-Dev-ApiKey", DevApiKey)
      .header("Content-Type", "application/json")
      .build()
    return chain.proceed(request)
  }
}

internal class AuthTokenInterceptor(
  private val sessionStore: SessionStorage,
  private val originPolicy: RestOriginPolicy = OfficialRestOriginPolicy,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val incoming = chain.request()
    val skipAuth = incoming.header(SkipAuthHeader) == "true"
    val original = incoming.newBuilder()
      .removeHeader(SkipAuthHeader)
      .build()
    if (!originPolicy.allows(original.url)) {
      return chain.proceed(original.newBuilder().removeHeader("Z-Auth-Token").build())
    }
    if (skipAuth) {
      return chain.proceed(original)
    }

    val capture = sessionStore.captureAuthSnapshot()
    val snapshot = capture.snapshot
    val session = snapshot?.session
    if (session == null || snapshot.authenticationState.rest != RestAuthenticationState.READY) {
      throw IOException("Accesso da rinnovare prima di aggiornare i dati.")
    }
    val account = original.tag(RestRequestAccount::class.java)
      ?: throw IOException("Contesto dell'accesso assente.")
    if (!sessionStore.accountGuard.isCurrent(account.lease)) throw IOException("La sessione è cambiata.")
    val studentIndex = original.url.pathSegments.indexOf("students")
    if (studentIndex >= 0 && original.url.pathSegments.getOrNull(studentIndex + 1) != session.studentId) {
      throw IOException("Richiesta relativa a un'altra sessione.")
    }
    val request = original.newBuilder().apply {
      header("Z-Auth-Token", session.token)
      tag(RestRequestAccount::class.java, account)
    }.build()
    return chain.proceed(request)
  }
}

private class DynamicGatewayInterceptor(
  private val settingsStore: SettingsStore,
) : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val originalRequest = chain.request()
    val gatewayUrl = runBlocking { settingsStore.settings.first().networkConfig.gatewayBaseUrl }
    
    if (gatewayUrl.isBlank()) {
      return chain.proceed(originalRequest)
    }

    val newBaseUrl = gatewayUrl.toHttpUrlOrNull() ?: return chain.proceed(originalRequest)
    val newUrl = originalRequest.url.newBuilder()
      .scheme(newBaseUrl.scheme)
      .host(newBaseUrl.host)
      .port(newBaseUrl.port)
      .build()

    return chain.proceed(originalRequest.newBuilder().url(newUrl).build())
  }
}

private class GatewayHeadersInterceptor : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request().newBuilder()
      .header("Content-Type", "application/json")
      .build()
    return chain.proceed(request)
  }
}

internal class SessionAuthenticator(
  private val apiSessionManager: ApiSessionManager,
  private val originPolicy: RestOriginPolicy = OfficialRestOriginPolicy,
) : Authenticator {
  override fun authenticate(route: Route?, response: Response): Request? {
    if (!originPolicy.allows(response.request.url)) return null
    if (response.request.header(SkipRefreshHeader) == "true") return null
    if (responseCount(response) >= 2) return null
    val account = response.request.tag(RestRequestAccount::class.java) ?: return null
    if (!apiSessionManager.isCurrentAccount(account.lease)) return null

    val failedToken = response.request.header("Z-Auth-Token")
    // Siamo sul filo di OkHttp: un archivio che non si scrive (telefono pieno) qui chiuderebbe l'app.
    val refreshedToken = runCatching { apiSessionManager.refreshTokenBlocking(failedToken = failedToken) }.getOrNull() ?: return null
    if (!apiSessionManager.isCurrentAccount(account.lease)) return null
    if (refreshedToken == failedToken) return null

    return response.request.newBuilder()
      .header("Z-Auth-Token", refreshedToken)
      .build()
  }

  private fun responseCount(response: Response): Int {
    var result = 1
    var cursor = response.priorResponse
    while (cursor != null) {
      result += 1
      cursor = cursor.priorResponse
    }
    return result
  }
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
  @Provides
  @Singleton
  fun provideJson(): Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
  }

  @Provides
  @Singleton
  fun provideGson(): Gson = GsonBuilder().create()

  @Provides
  @Singleton
  fun provideLoggingInterceptor(): HttpLoggingInterceptor {
    return HttpLoggingInterceptor().apply {
      // Even BASIC includes account IDs in authenticated URL paths.
      level = HttpLoggingInterceptor.Level.NONE
    }
  }

  @Provides
  @Singleton
  fun provideHeadersInterceptor(): Interceptor = ClassevivaHeadersInterceptor()

  @Provides
  @Singleton
  @Named("gatewayHeaders")
  fun provideGatewayHeadersInterceptor(): Interceptor = GatewayHeadersInterceptor()

  @Provides
  @Singleton
  @Named("authTokenInterceptor")
  fun provideAuthTokenInterceptor(sessionStore: SessionStorage): Interceptor {
    return AuthTokenInterceptor(sessionStore)
  }

  @Provides
  @Singleton
  fun provideSessionAuthenticator(apiSessionManager: ApiSessionManager): Authenticator {
    return SessionAuthenticator(apiSessionManager)
  }

  @Provides
  @Singleton
  @Named("authOkHttp")
  fun provideAuthHttpClient(
    loggingInterceptor: HttpLoggingInterceptor,
    headersInterceptor: Interceptor,
  ): OkHttpClient {
    return OkHttpClient.Builder()
      // 307/308 can forward a POST body, even when a network interceptor strips its headers.
      .followRedirects(false)
      .followSslRedirects(false)
      .addNetworkInterceptor(headersInterceptor)
      .addInterceptor(loggingInterceptor)
      .build()
  }

  @Provides
  @Singleton
  @Named("apiOkHttp")
  fun provideApiHttpClient(
    loggingInterceptor: HttpLoggingInterceptor,
    headersInterceptor: Interceptor,
    @Named("authTokenInterceptor") authTokenInterceptor: Interceptor,
    authenticator: Authenticator,
    sessionStore: SessionStorage,
  ): OkHttpClient {
    return OkHttpClient.Builder()
      .addInterceptor(RestAccountInterceptor(sessionStore))
      // Network interceptors are re-applied to redirects, preventing custom credentials
      // from following an official response to a different origin.
      .addNetworkInterceptor(authTokenInterceptor)
      .addNetworkInterceptor(headersInterceptor)
      .authenticator(authenticator)
      .addInterceptor(loggingInterceptor)
      .build()
  }

  @Provides
  @Singleton
  @Named("gatewayOkHttp")
  fun provideGatewayHttpClient(
    loggingInterceptor: HttpLoggingInterceptor,
    @Named("gatewayHeaders") gatewayHeadersInterceptor: Interceptor,
    settingsStore: SettingsStore,
  ): OkHttpClient {
    return OkHttpClient.Builder()
      .addInterceptor(DynamicGatewayInterceptor(settingsStore))
      .addInterceptor(gatewayHeadersInterceptor)
      .addInterceptor(loggingInterceptor)
      .build()
  }

  @Provides
  @Singleton
  @Named("authRetrofit")
  fun provideAuthRetrofit(
    gson: Gson,
    @Named("authOkHttp") client: OkHttpClient,
  ): Retrofit {
    return Retrofit.Builder()
      .baseUrl(ClassevivaRestBaseUrl)
      .client(client)
      .addConverterFactory(GsonConverterFactory.create(gson))
      .build()
  }

  @Provides
  @Singleton
  @Named("apiRetrofit")
  fun provideApiRetrofit(
    gson: Gson,
    @Named("apiOkHttp") client: OkHttpClient,
  ): Retrofit {
    return Retrofit.Builder()
      .baseUrl(ClassevivaRestBaseUrl)
      .callFactory(ExpectedAccountCallFactory(client))
      .addConverterFactory(GsonConverterFactory.create(gson))
      .build()
  }

  @Provides
  @Singleton
  @Named("gatewayRetrofit")
  fun provideGatewayRetrofit(
    gson: Gson,
    @Named("gatewayOkHttp") client: OkHttpClient,
  ): Retrofit {
    val baseUrl = BuildConfig.GATEWAY_BASE_URL.takeIf { it.isNotBlank() } ?: GatewayFallbackBaseUrl
    return Retrofit.Builder()
      .baseUrl(baseUrl)
      .client(client)
      .addConverterFactory(GsonConverterFactory.create(gson))
      .build()
  }

  @Provides
  @Singleton
  @Named("authService")
  fun provideAuthService(@Named("authRetrofit") retrofit: Retrofit): ClassevivaAuthService {
    return retrofit.create(ClassevivaAuthService::class.java)
  }

  @Provides
  @Singleton
  fun provideApiService(@Named("apiRetrofit") retrofit: Retrofit): ClassevivaApiService {
    return retrofit.create(ClassevivaApiService::class.java)
  }

  @Provides
  @Singleton
  fun provideGatewayService(@Named("gatewayRetrofit") retrofit: Retrofit): ClassevivaGatewayService {
    return retrofit.create(ClassevivaGatewayService::class.java)
  }

  @Provides
  @Singleton
  fun providePortalClient(
    sessionStorage: SessionStorage,
    loggingInterceptor: HttpLoggingInterceptor,
    apiService: ClassevivaApiService,
  ): PortalClient = PortalClient(sessionStorage, loggingInterceptor) { fetchPortalTicket(apiService) }
}
