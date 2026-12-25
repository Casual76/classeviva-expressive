package dev.antigravity.classevivaexpressive.core.network.client

import com.google.gson.JsonObject
import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import okhttp3.ResponseBody
import okhttp3.RequestBody
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Streaming
import retrofit2.http.Url

internal const val SkipAuthHeader = "X-Skip-Auth"
internal const val SkipRefreshHeader = "X-Skip-Refresh"
internal const val SkipAuthHeaderValue = "$SkipAuthHeader: true"
internal const val SkipRefreshHeaderValue = "$SkipRefreshHeader: true"

data class LoginRequestDto(
  @SerializedName("uid") val uid: String,
  @SerializedName("pass") val password: String,
  @SerializedName("ident") val ident: String? = null,
  @SerializedName("app") val app: String = RegistroAppCode,
  @SerializedName("login") val login: String = "0",
  @SerializedName("multipleToken") val multipleToken: String = "multiple",
) {
  override fun toString(): String = "LoginRequestDto(redacted)"
}

data class LoginResponseDto(
  @SerializedName("token") val token: String? = null,
  @SerializedName("ident") val ident: String? = null,
  @SerializedName("usrId") val userId: String? = null,
  @SerializedName("userId") val alternateUserId: String? = null,
  @SerializedName("firstName") val firstName: String? = null,
  @SerializedName("lastName") val lastName: String? = null,
  @SerializedName("expire") val expiresAt: String? = null,
  /** Al posto del token, quando alle credenziali sono collegati piu' profili. */
  @SerializedName("choices") val choices: JsonElement? = null,
) {
  override fun toString(): String = "LoginResponseDto(redacted)"
}

data class StatusPayloadDto(
  @SerializedName("remains") val remains: Int? = null,
)

data class StatusResponseDto(
  @SerializedName("status") val status: StatusPayloadDto? = null,
)

interface ClassevivaAuthService {
  @POST("v1/auth/login")
  @Headers(SkipAuthHeaderValue, SkipRefreshHeaderValue)
  fun login(@Body body: LoginRequestDto): Call<LoginResponseDto>

  @POST("v1/auth/spidlogin")
  @Headers(SkipAuthHeaderValue, SkipRefreshHeaderValue)
  fun spidLogin(@Body body: RequestBody): Call<LoginResponseDto>

  @POST("v1/auth/spidrf")
  @Headers(SkipAuthHeaderValue, SkipRefreshHeaderValue)
  fun spidRefresh(@Body body: RequestBody): Call<LoginResponseDto>

  @GET("v1/auth/status")
  @Headers(SkipAuthHeaderValue, SkipRefreshHeaderValue)
  fun checkStatus(@Header("Z-Auth-Token") token: String): Call<StatusResponseDto>
}

interface ClassevivaApiService {
  @GET("v1/students/{id}/card")
  suspend fun getStudentCard(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/grades")
  suspend fun getGrades(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/absences/details")
  suspend fun getAbsences(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/absences/details/{begin}")
  suspend fun getAbsencesFrom(
    @Path("id") studentId: String,
    @Path("begin") begin: String,
  ): JsonObject

  @GET("v1/students/{id}/absences/details/{begin}/{end}")
  suspend fun getAbsencesInRange(
    @Path("id") studentId: String,
    @Path("begin") begin: String,
    @Path("end") end: String,
  ): JsonObject

  @GET("v1/students/{id}/agenda/all/{begin}/{end}")
  suspend fun getAgenda(
    @Path("id") studentId: String,
    @Path("begin") begin: String,
    @Path("end") end: String,
  ): JsonObject

  @GET("v1/students/{id}/lessons/today")
  suspend fun getLessonsToday(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/lessons/{day}")
  suspend fun getLessonsByDay(
    @Path("id") studentId: String,
    @Path("day") day: String,
  ): JsonObject

  @GET("v1/students/{id}/lessons/{start}/{end}")
  suspend fun getLessonsInRange(
    @Path("id") studentId: String,
    @Path("start") start: String,
    @Path("end") end: String,
  ): JsonObject

  @GET("v1/students/{id}/noticeboard")
  suspend fun getNoticeboard(@Path("id") studentId: String): JsonObject

  /**
   * Legge un avviso (e lo segna letto). Con un corpo `{"join": …}` o `{"sign": …}` e' anche la risposta
   * all'adesione o alla firma: ClasseViva non ha un indirizzo a parte (vedi `respondNoticeboard`).
   */
  @POST("v1/students/{id}/noticeboard/read/{evtCode}/{pubId}/101")
  suspend fun readNoticeboard(
    @Path("id") studentId: String,
    @Path("evtCode") evtCode: String,
    @Path("pubId") pubId: String,
    @Body body: JsonObject = JsonObject(),
  ): JsonObject

  @Streaming
  @GET("v1/students/{id}/noticeboard/attach/{evtCode}/{pubId}/{attachmentIndex}")
  suspend fun downloadNoticeboardAttachment(
    @Path("id") studentId: String,
    @Path("evtCode") evtCode: String,
    @Path("pubId") pubId: String,
    @Path("attachmentIndex") attachmentIndex: Int = 1,
  ): ResponseBody

  @GET("v1/students/{id}/notes/all")
  suspend fun getNotes(@Path("id") studentId: String): JsonObject

  @POST("v1/students/{id}/notes/{type}/read/{noteId}")
  suspend fun readNote(
    @Path("id") studentId: String,
    @Path("type") type: String,
    @Path("noteId") noteId: String,
    @Body body: JsonObject = JsonObject(),
  ): JsonObject

  @GET("v1/students/{id}/didactics")
  suspend fun getDidactics(@Path("id") studentId: String): JsonElement

  @Streaming
  @GET("v1/students/{id}/didactics/item/{itemId}")
  suspend fun getDidacticsItem(
    @Path("id") studentId: String,
    @Path("itemId") itemId: String,
  ): ResponseBody

  @GET("v1/students/{id}/periods")
  suspend fun getPeriods(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/subjects")
  suspend fun getSubjects(@Path("id") studentId: String): JsonObject

  @GET("v1/students/{id}/homeworks")
  suspend fun getHomeworks(@Path("id") studentId: String): JsonObject

  /**
   * La sezione Compiti, quella che l'app ufficiale mostra in *Oggi*: sta sulle API `w1` del sito,
   * non su `v1`.
   *
   * Il corpo resta grezzo perche' chi non e' autorizzato qui non riceve un 401 in JSON ma la pagina
   * di login, e va riconosciuta prima di provare a leggerla come dati. Senza rinnovo del token: un
   * rifiuto di questa sezione non deve rifare l'accesso di tutta la sessione REST.
   */
  @Headers(SkipRefreshHeaderValue)
  @GET("w1/students/{id}/homeworks/index")
  suspend fun getHomeworksIndex(@Path("id") studentId: String): Response<ResponseBody>

  /** One-time ticket that opens the web portal for this REST session. See [PortalTicketSource]. */
  @GET("v1/auth/ticket")
  suspend fun getPortalTicket(): Response<ResponseBody>

  @POST("v1/students/{id}/documents")
  suspend fun getDocumentsPost(@Path("id") studentId: String): JsonElement

  @GET("v1/students/{id}/documents")
  suspend fun getDocumentsGet(@Path("id") studentId: String): JsonElement

  @POST("v1/students/{id}/documents/check/{documentId}")
  suspend fun checkDocument(
    @Path("id") studentId: String,
    @Path("documentId") documentHash: String,
    @Body body: JsonObject = JsonObject(),
  ): JsonObject

  @Streaming
  @GET("v1/students/{id}/documents/read/{documentId}")
  suspend fun readDocument(
    @Path("id") studentId: String,
    @Path("documentId") documentHash: String,
  ): ResponseBody

  @GET("v1/students/{id}/schoolbooks")
  suspend fun getSchoolbooks(@Path("id") studentId: String): JsonElement

  @Streaming
  @GET
  suspend fun downloadByUrl(@Url url: String): ResponseBody
}
