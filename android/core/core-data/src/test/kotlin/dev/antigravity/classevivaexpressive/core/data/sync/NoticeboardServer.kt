package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * La bacheca di un ClasseViva finto, col client vero dell'app davanti: conta quello che parte dal telefono. Accetta le
 * prime [acceptedReads] letture, senza firma ne' adesione, e poi risponde [refusal], o non risponde piu' se e' null.
 * Con [webPage] al suo posto risponde un filtro di rete, con una pagina web.
 */
internal class NoticeboardServer(
  session: UserSession,
  acceptedReads: Int = Int.MAX_VALUE,
  refusal: Int? = 429,
  webPage: Boolean = false,
  accessReady: Boolean = true,
  errorJson: Boolean = false,
) : AutoCloseable {
  val lists = AtomicInteger()
  val reads = AtomicInteger()
  val accepted = ConcurrentSkipListSet<String>()

  private val server = MockWebServer().apply {
    dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val pubId = request.path.orEmpty().substringAfter("/noticeboard/read/CF/", "").substringBefore("/")
        if (pubId.isEmpty()) {
          lists.incrementAndGet()
          return MockResponse().setBody("""{ "items": [] }""")
        }
        if (reads.getAndIncrement() >= acceptedReads) {
          val answer = refusal?.let { MockResponse().setResponseCode(it) } ?: return MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
          if (errorJson) return answer.setHeader("Content-Type", "text/html").setBody("""{"error":"Invalid payload"}""")
          return if (webPage) answer.setHeader("Content-Type", "text/html; charset=UTF-8").setBody("<html>Bloccato</html>") else answer
        }
        accepted += pubId
        return MockResponse().setBody("""{ "item": { "text": "Testo" }, "reply": { "replJoin": false, "replSign": null } }""")
      }
    }
    start()
  }

  val client: ClassevivaRestClient = Retrofit.Builder().baseUrl(server.url("/rest/"))
    .addConverterFactory(GsonConverterFactory.create()).build()
    .let { retrofit ->
      val sessions = mockk<ApiSessionManager>()
      every { sessions.currentSession() } returns session
      every { sessions.canUseRest() } returns accessReady
      ClassevivaRestClient(
        Json, retrofit.create(ClassevivaApiService::class.java), retrofit.create(ClassevivaAuthService::class.java), sessions,
      )
    }

  override fun close() = server.shutdown()
}
