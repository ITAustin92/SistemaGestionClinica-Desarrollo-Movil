package cl.cmq.salud.repository

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException
import java.time.LocalDate

data class FeriadoDto(val date: String?, val localName: String?)
data class Feriado(val fecha: LocalDate, val nombre: String)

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
        Feriado(fecha, nombre)
    }.sortedBy { it.fecha }

    companion object {
        private val servicio by lazy {
            Retrofit.Builder().baseUrl("https://date.nager.at/api/v3/")
                .addConverterFactory(GsonConverterFactory.create()).build()
                .create(FeriadosApiService::class.java)
        }
    }
}
