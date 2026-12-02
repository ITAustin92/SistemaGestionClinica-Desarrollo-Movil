package cl.cmq.salud.viewmodel

import cl.cmq.salud.repository.FeriadoDto
import cl.cmq.salud.repository.FeriadosApiService
import cl.cmq.salud.repository.FeriadosRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FeriadosViewModelTest {
    @Test fun reintentarTrasPerderConexionPublicaLosDatos() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            var llamadas = 0
            val api = object : FeriadosApiService {
                override suspend fun consultar(anio: Int): List<FeriadoDto?> {
                    llamadas++
                    if (llamadas == 1) throw IOException("Sin red")
                    return listOf(FeriadoDto("$anio-01-01", "Año Nuevo"))
                }
            }
            val vm = FeriadosViewModel(FeriadosRepository(api))
            vm.cargar()
            assertEquals(FeriadosUiState.Cargando, vm.uiState.value)
            runCurrent()
            assertEquals(FeriadosUiState.Error, vm.uiState.value)
            vm.cargar()
            assertEquals(FeriadosUiState.Cargando, vm.uiState.value)
            runCurrent()
            val datos = vm.uiState.value
            assertTrue(datos is FeriadosUiState.Datos)
            assertEquals("Año Nuevo", (datos as FeriadosUiState.Datos).feriados.single().nombre)
            assertEquals(2, llamadas)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
