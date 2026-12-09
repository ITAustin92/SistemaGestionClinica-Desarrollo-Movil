package cl.cmq.salud.repository.remoto

import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

data class CredencialesDto(val email: String, val password: String) {
    override fun toString(): String = "CredencialesDto"
}

data class SesionDto(@SerializedName("access_token") val token: String?) {
    override fun toString(): String = "SesionDto"
}

data class CentroDto(val nombre: String)
data class PerfilDto(@SerializedName("app_id") val id: Long, val nombre: String, val rol: String, val centro: CentroDto)
data class EventoDto(val titulo: String, val actor: String, val fecha: String)

data class DocumentoRemotoDto(
    @SerializedName("app_id") val id: Long,
    @SerializedName("titular_app_id") val titularId: Long,
    @SerializedName("titular_nombre") val titular: String,
    val titulo: String,
    val tipo: String,
    val estado: String,
    val observacion: String,
    @SerializedName("fecha_carga") val fecha: String,
    @SerializedName("revisor_nombre") val revisor: String?,
    @SerializedName("revision_observacion") val revisionObservacion: String?,
    @SerializedName("revision_fecha") val revisionFecha: String?,
    val historial: List<EventoDto>,
    @SerializedName("adjunto_nombre") val adjuntoNombre: String?,
    @SerializedName("adjunto_mime") val adjuntoMime: String?,
    @SerializedName("adjunto_bytes") val adjuntoBytes: Long?
)

data class CambioDocumentoDto(
    @SerializedName("p_operacion") val operacion: String,
    @SerializedName("p_id") val id: Long? = null,
    @SerializedName("p_titulo") val titulo: String? = null,
    @SerializedName("p_tipo") val tipo: String? = null,
    @SerializedName("p_observacion") val observacion: String? = null,
    @SerializedName("p_decision") val decision: String? = null,
    @SerializedName("p_nombre") val nombre: String? = null,
    @SerializedName("p_mime") val mime: String? = null,
    @SerializedName("p_archivo") val archivo: String? = null,
    @SerializedName("p_clave") val clave: String? = null
) {
    override fun toString(): String = "CambioDocumentoDto"
}

data class IdDocumentoDto(@SerializedName("p_id") val id: Long)

private const val CAMPOS_DOCUMENTO = "app_id,titular_app_id,titular_nombre," +
    "titulo,tipo,estado,observacion,fecha_carga,revisor_nombre,revision_observacion,revision_fecha," +
    "historial,adjunto_nombre,adjunto_mime,adjunto_bytes"

interface SupabaseApiService {
    @POST("auth/v1/token?grant_type=password")
    suspend fun iniciarSesion(@Body credenciales: CredencialesDto): SesionDto

    @GET("rest/v1/cmq_perfiles")
    suspend fun consultarPerfil(
        @Header("Authorization") autorizacion: String,
        @Query("select") campos: String = "app_id,nombre,rol,centro:cmq_centros(nombre)"
    ): List<PerfilDto>

    @GET("rest/v1/cmq_documentos")
    suspend fun consultarDocumentos(
        @Header("Authorization") autorizacion: String,
        @Query("select") campos: String = CAMPOS_DOCUMENTO,
        @Query("order") orden: String = "fecha_carga.desc,app_id.desc"
    ): List<DocumentoRemotoDto>

    @POST("rest/v1/rpc/cmq_mutar_documento")
    suspend fun mutar(@Header("Authorization") autorizacion: String, @Body cambio: CambioDocumentoDto): Long

    @POST("rest/v1/rpc/cmq_leer_adjunto")
    suspend fun leerAdjunto(@Header("Authorization") autorizacion: String, @Body id: IdDocumentoDto): String?
}
