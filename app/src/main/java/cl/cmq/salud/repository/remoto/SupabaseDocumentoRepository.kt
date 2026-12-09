package cl.cmq.salud.repository.remoto

import cl.cmq.salud.BuildConfig
import cl.cmq.salud.model.*
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

class SupabaseDocumentoRepository(private val api: SupabaseApiService) {
    class Sesion(val usuario: Usuario, internal val autorizacion: String)

    suspend fun iniciarSesion(correo: String, contrasena: String): Sesion {
        val token = api.iniciarSesion(CredencialesDto(correo.trim(), contrasena)).token
            ?.takeIf { it.isNotBlank() } ?: throw IOException("Respuesta de autenticación incompleta")
        val autorizacion = "Bearer $token"
        val perfil = api.consultarPerfil(autorizacion).singleOrNull()
            ?: throw IOException("La cuenta todavía no tiene un perfil de CMQ Salud.")
        return Sesion(Usuario(perfil.id, perfil.nombre, perfil.centro.nombre, Rol.valueOf(perfil.rol)), autorizacion)
    }

    suspend fun consultar(sesion: Sesion): List<Documento> =
        api.consultarDocumentos(sesion.autorizacion).map { dto ->
            try {
                val revision = dto.revisor?.let {
                    RevisionDocumento(it, dto.revisionObservacion.orEmpty(), fecha(requireNotNull(dto.revisionFecha)))
                }
                val formato = when (dto.adjuntoMime) {
                    "image/jpeg" -> "JPG"
                    "image/png" -> "PNG"
                    else -> "PDF"
                }
                val carga = OffsetDateTime.parse(dto.fecha).atZoneSameInstant(zonaChile)
                Documento(
                    id = dto.id, titularId = dto.titularId, titular = dto.titular, centro = sesion.usuario.centro,
                    titulo = dto.titulo, tipo = TipoDocumento.valueOf(dto.tipo), observacion = dto.observacion,
                    adjunto = Adjunto(dto.adjuntoNombre ?: "documento_de_ejemplo.pdf", formato,
                        dto.adjuntoBytes?.let { "${(it + 1023) / 1024} KiB" } ?: "PDF de ejemplo",
                        mimeType = dto.adjuntoMime ?: "application/pdf", remoto = dto.adjuntoBytes != null),
                    fechaCarga = carga.format(formatoFecha), estado = EstadoDocumento.valueOf(dto.estado), revision = revision,
                    historial = dto.historial.map { EventoDocumento(it.titulo, it.actor, fecha(it.fecha)) },
                    fechaCargaChile = carga.toLocalDate()
                )
            } catch (error: IllegalArgumentException) {
                throw IOException("Supabase devolvió un documento incompleto o inválido", error)
            } catch (error: DateTimeParseException) {
                throw IOException("Supabase devolvió una fecha inválida", error)
            }
        }

    suspend fun mutar(sesion: Sesion, cambio: CambioDocumentoDto): Long = api.mutar(sesion.autorizacion, cambio)

    suspend fun adjunto(sesion: Sesion, id: Long): ByteArray {
        val respuesta = api.leerAdjunto(sesion.autorizacion, IdDocumentoDto(id))
            ?: throw IOException("El adjunto no está disponible.")
        return Base64.getMimeDecoder().decode(respuesta)
    }

    private fun fecha(valor: String): String = OffsetDateTime.parse(valor)
        .atZoneSameInstant(zonaChile).format(formatoFecha)

    companion object {
        private const val BASE_URL = "https://uzlvitfttrnlioopaqfj.supabase.co/"
        private val zonaChile = ZoneId.of("America/Santiago")
        private val formatoFecha = DateTimeFormatter.ofPattern("d MMM uuuu · HH:mm", Locale.forLanguageTag("es-CL"))

        fun configurar(): SupabaseDocumentoRepository? {
            val clave = BuildConfig.SUPABASE_PUBLISHABLE_KEY
            if (clave.isEmpty()) return null
            val cliente = OkHttpClient.Builder()
                .followRedirects(false)
                .callTimeout(15, TimeUnit.SECONDS)
                .addInterceptor { cadena ->
                    cadena.proceed(cadena.request().newBuilder().header("apikey", clave).build())
                }
                .build()
            val api = Retrofit.Builder().baseUrl(BASE_URL).client(cliente)
                .addConverterFactory(GsonConverterFactory.create()).build()
                .create(SupabaseApiService::class.java)
            return SupabaseDocumentoRepository(api)
        }
    }
}
