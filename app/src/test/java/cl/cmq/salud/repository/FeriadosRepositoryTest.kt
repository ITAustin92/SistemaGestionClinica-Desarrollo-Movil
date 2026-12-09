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

    @Test fun estimaElDiaSiguienteCuandoEsHabil() = runTest {
        val repo = repositorio(FeriadoDto("2026-12-08", "Feriado nacional"))
        assertEquals(LocalDate.of(2026, 12, 9), repo.proximoDiaHabil(LocalDate.of(2026, 12, 8)))
    }

    @Test fun saltaElFinDeSemanaYElFeriadoRegionalAplicable() = runTest {
        val repo = repositorio(
            FeriadoDto("2026-12-14", "Feriado en Valparaíso", global = false, counties = listOf("CL-VS")),
            FeriadoDto("2026-12-15", "Feriado en otra región", global = false, counties = listOf("CL-NB")),
            FeriadoDto("2026-12-15", "Conmemoración", types = listOf("Observance"))
        )
        assertEquals(LocalDate.of(2026, 12, 15), repo.proximoDiaHabil(LocalDate.of(2026, 12, 11)))
    }

    @Test fun consultaElNuevoAnioYOmiteAñoNuevo() = runTest {
        val consultados = mutableListOf<Int>()
        val repo = FeriadosRepository(object : FeriadosApiService {
            override suspend fun consultar(anio: Int): List<FeriadoDto?> {
                consultados += anio
                return when (anio) {
                    2026 -> listOf(FeriadoDto("2026-12-31", "Feriado de prueba"))
                    2027 -> listOf(FeriadoDto("2027-01-01", "Año Nuevo"))
                    else -> error("Año inesperado")
                }
            }
        })
        assertEquals(LocalDate.of(2027, 1, 4), repo.proximoDiaHabil(LocalDate.of(2026, 12, 30)))
        assertEquals(listOf(2026, 2027), consultados)
    }
}
