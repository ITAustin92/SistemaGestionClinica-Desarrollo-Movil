package cl.cmq.salud.repository

import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FeriadosRepositoryTest {
    private fun repositorio(vararg filas: FeriadoDto?) = FeriadosRepository(object : FeriadosApiService {
        override suspend fun consultar(anio: Int) = filas.toList()
    })

    @Test fun ordenaPorFechaYConservaElNombreLocal() = runTest {
        val repo = repositorio(FeriadoDto("2026-04-03", "Viernes Santo"), FeriadoDto("2026-01-01", " Año Nuevo "))
        assertEquals(listOf(Feriado(LocalDate.of(2026, 1, 1), "Año Nuevo"),
            Feriado(LocalDate.of(2026, 4, 3), "Viernes Santo")), repo.consultar(2026))
    }

    @Test fun calendarioVacioEsUnaRespuestaValida() = runTest {
        assertEquals(emptyList<Feriado>(), repositorio().consultar(2026))
    }

    @Test fun fechaImposibleEsUnErrorDeDatos() {
        assertThrows(IOException::class.java) {
            runTest { repositorio(FeriadoDto("2026-02-29", "Ejemplo")).consultar(2026) }
        }
    }
}
