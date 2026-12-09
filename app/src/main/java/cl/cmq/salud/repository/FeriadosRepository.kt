package cl.cmq.salud.repository

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

data class FeriadoDto(
    val date: String?, val localName: String?, val global: Boolean? = null,
    val counties: List<String>? = null, val types: List<String>? = null
)
data class Feriado(
    val fecha: LocalDate, val nombre: String, val nacional: Boolean = true,
    val regiones: List<String> = emptyList(), val publico: Boolean = true
)

interface FeriadosApiService {
    @GET("PublicHolidays/{anio}/CL")
    suspend fun consultar(@Path("anio") anio: Int): List<FeriadoDto?>
}

class FeriadosRepository(private val api: FeriadosApiService = servicio) {
    suspend fun consultar(anio: Int): List<Feriado> = api.consultar(anio).map { dto ->
        val fecha = dto?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val nombre = dto?.localName?.trim().orEmpty()
        if (fecha == null || fecha.year != anio || nombre.isEmpty()) {
            throw IOException("El servicio devolvió un feriado incompleto")
        }
        Feriado(fecha, nombre, dto?.global != false, dto?.counties.orEmpty(), dto?.types?.contains("Public") != false)
    }.sortedBy { it.fecha }

    suspend fun proximoDiaHabil(fechaCarga: LocalDate): LocalDate {
        val porAnio = mutableMapOf<Int, Set<LocalDate>>()
        // Los centros del proyecto están en la Región de Valparaíso.
        var fecha = fechaCarga
        repeat(31) {
            fecha = fecha.plusDays(1)
            if (fecha.dayOfWeek == DayOfWeek.SATURDAY || fecha.dayOfWeek == DayOfWeek.SUNDAY) return@repeat
            val feriados = porAnio.getOrPut(fecha.year) {
                consultar(fecha.year).asSequence()
                    .filter { it.publico && (it.nacional || "CL-VS" in it.regiones) }
                    .map { it.fecha }.toSet()
            }
            if (fecha !in feriados) return fecha
        }
        throw IOException("No se encontró un día hábil en el calendario disponible")
    }

    companion object {
        private val servicio by lazy {
            Retrofit.Builder().baseUrl("https://date.nager.at/api/v3/")
                .client(OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build())
                .addConverterFactory(GsonConverterFactory.create()).build()
                .create(FeriadosApiService::class.java)
        }
    }
}
