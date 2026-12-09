package cl.cmq.salud.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModelStore
import cl.cmq.salud.model.Rol
import cl.cmq.salud.repository.ArchivoAdjuntoStore
import cl.cmq.salud.repository.DemoDocumentoRepository
import cl.cmq.salud.repository.remoto.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AccesoNubeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private val api = ApiPrueba()
    private lateinit var vm: CmqViewModel

    @Before fun preparar() {
        Dispatchers.setMain(dispatcher)
        vm = CmqViewModel(DemoDocumentoRepository(), ArchivoAdjuntoStore(RuntimeEnvironment.getApplication()),
            dispatcher, SupabaseDocumentoRepository(api))
        store.put("acceso", vm)
    }

    @After fun cerrar() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test fun muestraLosDocumentosDeLaCuentaAutenticadaSinMezclarLosDeRoom() = runTest(dispatcher) {
        vm.iniciarSesion(" food@example.com ", "clave")
        advanceUntilIdle()

        assertEquals("food@example.com", api.correo)
        assertEquals(Rol.FUNCIONARIO, vm.uiState.value.usuario?.rol)
        assertEquals("Food Fontus", vm.uiState.value.usuario?.nombre)
        assertEquals(listOf("Solo en Supabase"), vm.visibles().map { it.titulo })
        assertEquals("Bearer token", api.autorizacion)
        assertNull(vm.detalle(1))

        vm.salir()
        advanceUntilIdle()
        assertNull(vm.uiState.value.usuario)
        assertTrue(vm.uiState.value.registros.isEmpty())
    }

    @Test fun conservaLosDatosSiFallaLaActualizacionYPermiteReintentar() = runTest(dispatcher) {
        vm.iniciarSesion("", "clave")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorAcceso)
        assertNull(api.correo)

        vm.iniciarSesion("food@example.com", "clave")
        advanceUntilIdle()
        api.sinRed = true
        vm.actualizarDesdeNube()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorConsulta)
        assertEquals(1, vm.visibles().size)

        api.sinRed = false
        vm.actualizarDesdeNube()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorConsulta)
    }

    private class ApiPrueba : SupabaseApiService {
        var correo: String? = null
        var autorizacion: String? = null
        var sinRed = false

        override suspend fun iniciarSesion(credenciales: CredencialesDto): SesionDto {
            correo = credenciales.email
            return SesionDto("token")
        }

        override suspend fun consultarPerfil(autorizacion: String, campos: String) =
            listOf(PerfilDto(2, "Food Fontus", "FUNCIONARIO", CentroDto("Centro Médico Quilpué")))

        override suspend fun consultarDocumentos(autorizacion: String, campos: String, orden: String): List<DocumentoRemotoDto> {
            this.autorizacion = autorizacion
            if (sinRed) throw IOException("Sin conexión")
            return listOf(DocumentoRemotoDto(21, 2, "Food Fontus", "Solo en Supabase", "CERTIFICADO",
                "PENDIENTE", "", "2026-10-20T10:30:00-03:00", null, null, null, emptyList(), null, null, null))
        }

        override suspend fun mutar(autorizacion: String, cambio: CambioDocumentoDto): Long = error("Fuera de esta prueba")
        override suspend fun leerAdjunto(autorizacion: String, id: IdDocumentoDto): String? = error("Fuera de esta prueba")
    }
}
