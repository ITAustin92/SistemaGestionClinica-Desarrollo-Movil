package cl.cmq.salud.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.cmq.salud.BuildConfig
import cl.cmq.salud.model.*
import cl.cmq.salud.repository.ArchivoAdjuntoStore
import cl.cmq.salud.repository.DocumentoRepository
import cl.cmq.salud.repository.FeriadosRepository
import cl.cmq.salud.repository.remoto.CambioDocumentoDto
import cl.cmq.salud.repository.remoto.SupabaseDocumentoRepository
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

sealed interface EstimacionRevisionUiState {
    data object Cargando : EstimacionRevisionUiState
    data class Disponible(val fecha: LocalDate) : EstimacionRevisionUiState
    data object Error : EstimacionRevisionUiState
}

data class FormularioUiState(
    val titulo: String = "", val tipo: TipoDocumento? = null, val observacion: String = "",
    val documentoOriginal: Documento? = null,
    val adjunto: Adjunto? = null, val errores: Map<String, String> = emptyMap(),
    val claveRegistro: String = UUID.randomUUID().toString(),
) {
    val editando: Boolean get() = documentoOriginal != null
    val tieneCambios: Boolean get() = documentoOriginal?.let {
        titulo != it.titulo || tipo != it.tipo || observacion != it.observacion
    } ?: (titulo.isNotBlank() || tipo != null || observacion.isNotBlank() || adjunto != null)
}

data class CmqUiState(
    val registros: List<Documento> = emptyList(),
    val usuario: Usuario? = null, val usuarioSeleccionadoId: Long? = null,
    val busqueda: String = "", val filtroTipo: TipoDocumento? = null, val filtroEstado: EstadoDocumento? = null,
    val formulario: FormularioUiState = FormularioUiState(),
    val observacionRevision: String = "", val errorRevision: String? = null,
    val mensaje: String? = null, val cargando: Boolean = true, val ocupado: Boolean = false,
    val errorCarga: String? = null,
    val autenticando: Boolean = false, val errorAcceso: String? = null,
    val puedeConfigurarBiometria: Boolean = false,
    val bandejaRevision: EstadoDocumento = EstadoDocumento.PENDIENTE,
    val errorConsulta: String? = null,
)

class CmqViewModel(private val repository: DocumentoRepository, private val archivos: ArchivoAdjuntoStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nube: SupabaseDocumentoRepository? = null,
    private val feriados: FeriadosRepository = FeriadosRepository(),
) : ViewModel() {
    private val datos = MutableStateFlow(CmqUiState(cargando = nube == null))
    private var sesionNube: SupabaseDocumentoRepository.Sesion? = null
    private var siguienteSolicitud = 0L
    var solicitudBiometricaPendiente: Long? = null
        private set
    private var usuarioBiometricoId: Long? = null
    val usuarios = repository.usuarios
    val permiteCambios: Boolean get() = nube == null || BuildConfig.SUPABASE_ESCRITURA_HABILITADA
    val uiState = combine(datos, repository.documentos) { estado, documentos ->
        if (nube == null) estado.copy(registros = documentos) else estado
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, datos.value)

    init { if (nube == null) cargar() }

    fun iniciarSesion(correo: String, contrasena: String) {
        if (datos.value.autenticando || datos.value.usuario != null) return
        if (correo.isBlank() || contrasena.isEmpty()) {
            errorAcceso("Ingresa tu correo y contraseña.")
            return
        }
        val servicio = nube ?: return
        datos.update { it.copy(autenticando = true, errorAcceso = null) }
        viewModelScope.launch {
            try {
                val sesion = servicio.iniciarSesion(correo, contrasena)
                sesionNube = sesion
                datos.value = CmqUiState(usuario = sesion.usuario, cargando = false)
                actualizarDesdeNube()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val mensaje = when {
                    error is HttpException && error.code() in listOf(400, 401) -> "Correo o contraseña incorrectos."
                    error is HttpException && error.code() == 429 -> "Espera un momento antes de volver a intentar."
                    error is IOException && error.message == "La cuenta todavía no tiene un perfil de CMQ Salud." -> error.message!!
                    else -> "No se pudo iniciar sesión. Revisa tu conexión e inténtalo de nuevo."
                }
                errorAcceso(mensaje)
            }
        }
    }

    fun actualizarDesdeNube() {
        if (sesionNube == null || datos.value.ocupado) return
        tarea({ recargarNube() }, {}, enError = { error ->
            datos.update { it.copy(errorConsulta = mensajeNube(error)) }
        })
    }

    private suspend fun recargarNube() {
        val servicio = requireNotNull(nube)
        val sesion = requireNotNull(sesionNube)
        val registros = servicio.consultar(sesion)
        if (sesionNube === sesion) datos.update { it.copy(registros = registros, errorConsulta = null) }
    }

    fun cargar() {
        if (datos.value.ocupado) return
        datos.update { it.copy(cargando = true, errorCarga = null) }
        viewModelScope.launch {
            try {
                withContext(ioDispatcher) { repository.cargar() }
                datos.update { it.copy(cargando = false) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                datos.update { it.copy(cargando = false, errorCarga = "No se pudo abrir la base local. Reintenta la carga.") }
            }
        }
    }

    fun seleccionarUsuario(id: Long) {
        solicitudBiometricaPendiente = null
        usuarioBiometricoId = null
        datos.update { it.copy(usuarioSeleccionadoId = id, autenticando = false, errorAcceso = null, puedeConfigurarBiometria = false) }
    }
    fun entrar(): Usuario? {
        if (datos.value.cargando || datos.value.errorCarga != null) return null
        val usuario = usuarios.find { it.id == datos.value.usuarioSeleccionadoId } ?: return null
        if (usuario.rol == Rol.REVISOR) {
            errorAcceso("Verifica tu identidad con la biometría del dispositivo para acceder al revisor.")
            return null
        }
        return abrirSesion(usuario)
    }

    fun entrarRevisorPorPulsacion(): Usuario? {
        val estado = datos.value
        if (estado.cargando || estado.ocupado || estado.errorCarga != null || estado.usuario != null || estado.autenticando) return null
        val usuario = usuarios.find { it.id == estado.usuarioSeleccionadoId } ?: return null
        if (usuario.rol != Rol.REVISOR) return null
        return abrirSesion(usuario)
    }

    private fun abrirSesion(usuario: Usuario): Usuario {
        solicitudBiometricaPendiente = null
        usuarioBiometricoId = null
        datos.value = CmqUiState(usuario = usuario, usuarioSeleccionadoId = usuario.id, cargando = false)
        return usuario
    }

    /** Cada resultado se vincula al perfil y a un intento concreto; no se guarda en SQLite. */
    fun iniciarAutenticacionRevisor(): Long? {
        val estado = datos.value
        if (estado.cargando || estado.ocupado || estado.errorCarga != null || estado.usuario != null || estado.autenticando) return null
        val seleccionado = usuarios.find { it.id == estado.usuarioSeleccionadoId } ?: return null
        if (seleccionado.rol != Rol.REVISOR) return null
        val solicitud = ++siguienteSolicitud
        solicitudBiometricaPendiente = solicitud
        usuarioBiometricoId = seleccionado.id
        datos.update { it.copy(autenticando = true, errorAcceso = null, puedeConfigurarBiometria = false) }
        return solicitud
    }

    fun confirmarAutenticacionRevisor(solicitud: Long): Usuario? {
        if (solicitud != solicitudBiometricaPendiente || !datos.value.autenticando) return null
        val usuario = usuarios.find { it.id == usuarioBiometricoId && it.id == datos.value.usuarioSeleccionadoId } ?: return null
        if (usuario.rol != Rol.REVISOR) return null
        return abrirSesion(usuario)
    }

    fun falloIntentoBiometrico(solicitud: Long) {
        if (solicitud == solicitudBiometricaPendiente) {
            datos.update { it.copy(errorAcceso = "Biometría no reconocida. Vuelve a intentarlo en el diálogo de Android.") }
        }
    }

    fun cancelarAutenticacionRevisor(solicitud: Long, mensaje: String) {
        if (solicitud == solicitudBiometricaPendiente) errorAcceso(mensaje)
    }

    fun errorAcceso(mensaje: String, configurar: Boolean = false) {
        solicitudBiometricaPendiente = null
        usuarioBiometricoId = null
        datos.update { it.copy(autenticando = false, errorAcceso = mensaje, puedeConfigurarBiometria = configurar) }
    }
    fun salir() {
        sesionNube = null
        solicitudBiometricaPendiente = null
        usuarioBiometricoId = null
        descartarFormulario()
        datos.value = CmqUiState(cargando = false)
    }
    fun buscar(texto: String) { datos.update { it.copy(busqueda = texto) } }
    fun filtrarTipo(tipo: TipoDocumento?) { datos.update { it.copy(filtroTipo = tipo) } }
    fun filtrarEstado(estado: EstadoDocumento?) { datos.update { it.copy(filtroEstado = estado) } }
    fun limpiarFiltros() { datos.update { it.copy(busqueda = "", filtroTipo = null, filtroEstado = null) } }
    fun seleccionarBandejaRevision(estado: EstadoDocumento) {
        datos.update { it.copy(bandejaRevision = estado) }
    }
    fun visibles(): List<Documento> {
        val state = datos.value
        val usuario = state.usuario ?: return emptyList()
        val documentos = if (nube == null) repository.documentosVisibles(usuario) else state.registros
        return documentos.filter { doc ->
            (usuario.rol != Rol.REVISOR || (doc.estado == state.bandejaRevision &&
                (state.bandejaRevision == EstadoDocumento.PENDIENTE || doc.revision?.revisor == usuario.nombre))) &&
                doc.titulo.contains(state.busqueda.trim(), ignoreCase = true) &&
                (state.filtroTipo == null || doc.tipo == state.filtroTipo) &&
                (state.filtroEstado == null || doc.estado == state.filtroEstado)
        }
    }
    fun detalle(id: Long): Documento? = datos.value.usuario?.let { usuario ->
        if (nube == null) repository.buscar(usuario, id) else datos.value.registros.find { it.id == id }
    }

    suspend fun estimarRevision(fechaCarga: LocalDate): EstimacionRevisionUiState = try {
        EstimacionRevisionUiState.Disponible(feriados.proximoDiaHabil(fechaCarga))
    } catch (error: CancellationException) {
        throw error
    } catch (error: IOException) {
        EstimacionRevisionUiState.Error
    } catch (error: HttpException) {
        EstimacionRevisionUiState.Error
    } catch (error: com.google.gson.JsonParseException) {
        EstimacionRevisionUiState.Error
    }
    fun editarDocumento(id: Long): Boolean {
        if (!permiteCambios || datos.value.ocupado || datos.value.cargando) return false
        val usuario = datos.value.usuario ?: return false
        val documento = detalle(id) ?: return false
        if (usuario.rol != Rol.FUNCIONARIO || documento.titularId != usuario.id || documento.estado != EstadoDocumento.PENDIENTE) {
            mostrarMensaje("Solo puedes editar tus documentos pendientes de revisión.")
            return false
        }
        descartarFormulario()
        datos.update { it.copy(formulario = FormularioUiState(titulo = documento.titulo, tipo = documento.tipo,
            observacion = documento.observacion, documentoOriginal = documento, adjunto = documento.adjunto)) }
        return true
    }
    fun nuevoDocumento() = descartarFormulario()
    fun descartarFormulario() {
        val ruta = datos.value.formulario.adjunto?.rutaLocal
        datos.update { it.copy(formulario = FormularioUiState()) }
        viewModelScope.launch(ioDispatcher) { archivos.descartar(ruta) }
    }
    private fun formulario(cambio: (FormularioUiState) -> FormularioUiState) {
        datos.update { it.copy(formulario = cambio(it.formulario)) }
    }
    fun cambiarTitulo(valor: String) { formulario { it.copy(titulo = valor, errores = it.errores - "titulo") } }
    fun cambiarTipo(tipo: TipoDocumento) { formulario { it.copy(tipo = tipo, errores = it.errores - "tipo") } }
    fun cambiarObservacion(valor: String) { formulario { it.copy(observacion = valor, errores = it.errores - "observacion") } }

    private fun adjuntar(adjunto: Adjunto) {
        val anterior = datos.value.formulario.adjunto?.rutaLocal
        formulario { it.copy(adjunto = adjunto, errores = it.errores - "adjunto") }
        viewModelScope.launch(ioDispatcher) { archivos.descartar(anterior) }
    }
    fun adjuntarDemo() { if (datos.value.formulario.editando) return; adjuntar(Adjunto("documento_de_ejemplo.pdf", "PDF", "Se genera al guardar")) }
    fun importar(uri: Uri) {
        if (datos.value.usuario?.rol != Rol.FUNCIONARIO || datos.value.formulario.editando) return
        tarea({ archivos.importar(uri) }, ::adjuntar)
    }
    fun prepararCaptura(onPreparada: (String) -> Unit) {
        if (datos.value.formulario.editando) return
        tarea({ archivos.crearCaptura().absolutePath }, onPreparada)
    }
    fun recibirCaptura(ruta: String, correcta: Boolean) {
        if (!correcta || datos.value.usuario?.rol != Rol.FUNCIONARIO || datos.value.formulario.editando) {
            cancelarCaptura(ruta)
            if (!correcta) mostrarMensaje("Captura cancelada. El adjunto anterior se conserva.")
            return
        }
        tarea({
            try { archivos.captura(ruta) } catch (error: Exception) { archivos.descartar(ruta); throw error }
        }, ::adjuntar)
    }
    fun cancelarCaptura(ruta: String) {
        viewModelScope.launch(ioDispatcher) { archivos.descartar(ruta) }
    }
    fun guardar(onGuardado: (Long) -> Unit) {
        if (!permiteCambios) return
        val usuario = datos.value.usuario ?: return
        val form = datos.value.formulario
        val errores = buildMap {
            if (form.titulo.trim().length !in 3..80) put("titulo", "El título debe tener entre 3 y 80 caracteres.")
            if (form.tipo == null) put("tipo", "Selecciona un tipo de documento.")
            if (form.observacion.length > 500) put("observacion", "Usa máximo 500 caracteres.")
            if (form.adjunto == null) put("adjunto", "Escanea o selecciona un documento.")
        }
        formulario { it.copy(errores = errores) }
        if (errores.isNotEmpty()) return
        tarea({
            val original = form.documentoOriginal
            val sesion = sesionNube
            if (nube != null && sesion != null) {
                val tipo = requireNotNull(form.tipo)
                val adjunto = requireNotNull(form.adjunto)
                val cambio = if (original != null) {
                    CambioDocumentoDto("editar", original.id, form.titulo, tipo.name, form.observacion)
                } else {
                    val efectivo = if (adjunto.rutaLocal != null) adjunto else archivos.crearEjemplo(
                        Documento(0, usuario.id, usuario.nombre, usuario.centro, form.titulo, tipo, form.observacion,
                            adjunto, "Documento nuevo")
                    )
                    val contenido = try { archivos.archivoDisponible(efectivo).readBytes() }
                    finally { if (efectivo !== adjunto) archivos.descartar(efectivo.rutaLocal) }
                    CambioDocumentoDto("crear", titulo = form.titulo, tipo = tipo.name, observacion = form.observacion,
                        nombre = efectivo.nombre, mime = efectivo.mimeType, archivo = Base64.getEncoder().encodeToString(contenido),
                        clave = form.claveRegistro)
                }
                val id = nube.mutar(sesion, cambio)
                if (original == null) archivos.descartar(adjunto.rutaLocal)
                recargarTrasCambio()
                id
            } else if (original != null) {
                repository.actualizar(usuario, original.id, form.titulo, requireNotNull(form.tipo), form.observacion)
                original.id
            } else repository.registrar(usuario, form.titulo, requireNotNull(form.tipo), form.observacion, requireNotNull(form.adjunto))
        }) { id ->
            datos.update { it.copy(formulario = FormularioUiState(), mensaje =
                if (nube == null) {
                    if (form.editando) "Cambios guardados en el dispositivo." else "Documento guardado en el dispositivo."
                } else if (form.editando) "Cambios guardados." else "Documento guardado.") }
            onGuardado(id)
        }
    }
    fun abrirDetalle() { datos.update { it.copy(observacionRevision = "", errorRevision = null) } }
    fun cambiarRevision(valor: String) { datos.update { it.copy(observacionRevision = valor, errorRevision = null) } }
    fun revisar(id: Long, decision: EstadoDocumento) {
        if (!permiteCambios) return
        val usuario = datos.value.usuario ?: return
        val observacion = datos.value.observacionRevision
        if (decision == EstadoDocumento.RECHAZADO && observacion.isBlank()) {
            datos.update { it.copy(errorRevision = "Escribe una observación para rechazar.") }; return
        }
        if (observacion.length > 500) {
            datos.update { it.copy(errorRevision = "La observación admite hasta 500 caracteres.") }; return
        }
        tarea({
            val sesion = sesionNube
            if (nube != null && sesion != null) {
                nube.mutar(sesion, CambioDocumentoDto("revisar", id = id, observacion = observacion, decision = decision.name))
                recargarTrasCambio()
            } else repository.revisar(usuario, id, decision, observacion)
        }) {
            datos.update { it.copy(errorRevision = null, mensaje = "Revisión guardada: ${decision.etiqueta.lowercase()}.") }
        }
    }
    fun eliminar(id: Long, onEliminado: () -> Unit) {
        if (!permiteCambios) return
        val usuario = datos.value.usuario ?: return
        tarea({
            val sesion = sesionNube
            if (nube != null && sesion != null) {
                nube.mutar(sesion, CambioDocumentoDto("eliminar", id = id))
                datos.update { estado -> estado.copy(registros = estado.registros.filterNot { it.id == id }) }
                recargarTrasCambio()
            } else repository.eliminar(usuario, id)
        }) {
            datos.update { it.copy(mensaje = if (nube == null) "Documento eliminado del dispositivo." else "Documento eliminado.") }
            onEliminado()
        }
    }

    fun reiniciar() {
        if (nube != null) return
        tarea({ repository.reiniciar() }) {
            solicitudBiometricaPendiente = null
            usuarioBiometricoId = null
            datos.value = CmqUiState(cargando = false, mensaje = "Demostración reiniciada. Se restauraron los documentos de ejemplo.")
        }
    }

    fun abrirAdjuntoDocumento(id: Long, onDisponible: (Adjunto) -> Unit) {
        val documento = detalle(id) ?: return
        val sesion = sesionNube
        if (nube == null || sesion == null) {
            onDisponible(documento.adjunto)
            return
        }
        tarea({
            if (documento.adjunto.remoto) {
                archivos.prepararAdjuntoRemoto(documento.adjunto, nube.adjunto(sesion, id))
            } else archivos.crearEjemplo(documento)
        }, onDisponible)
    }

    fun liberarAdjuntoTemporal(ruta: String?) {
        if (ruta != null) viewModelScope.launch(ioDispatcher) { archivos.descartar(ruta) }
    }

    private suspend fun recargarTrasCambio() {
        try {
            recargarNube()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            datos.update { it.copy(errorConsulta = "El cambio se guardó. Pulsa Actualizar para volver a cargar la lista.") }
        }
    }

    private fun mensajeNube(error: Exception): String = when {
        error is HttpException && error.code() == 401 -> "La sesión expiró. Cierra sesión y vuelve a ingresar."
        error is HttpException && error.code() == 403 -> "Tu perfil no permite realizar esta operación."
        else -> "No se pudo completar la operación en la nube. Revisa tu conexión y reintenta."
    }

    /** Toda operación de archivos, SQLite o red se ejecuta fuera del hilo de la interfaz. */
    private fun <T> tarea(
        accion: suspend () -> T,
        exito: (T) -> Unit,
        enError: ((Exception) -> Unit)?,
    ) {
        if (datos.value.ocupado || datos.value.cargando || datos.value.errorCarga != null) return
        datos.update { it.copy(ocupado = true) }
        viewModelScope.launch {
            try {
                val resultado = withContext(ioDispatcher) { accion() }
                datos.update { it.copy(ocupado = false) }
                exito(resultado)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                datos.update { it.copy(ocupado = false) }
                if (enError != null) enError(error)
                else mostrarMensaje(if (nube != null) mensajeNube(error) else error.message ?: "No se pudo completar la operación.")
            }
        }
    }
    private fun <T> tarea(accion: suspend () -> T, exito: (T) -> Unit) = tarea(accion, exito, null)
    fun mostrarMensaje(mensaje: String) { datos.update { it.copy(mensaje = mensaje) } }
    fun consumirMensaje() { datos.update { it.copy(mensaje = null) } }

    companion object {
        fun factory(repository: DocumentoRepository, archivos: ArchivoAdjuntoStore,
            nube: SupabaseDocumentoRepository): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CmqViewModel::class.java))
                return CmqViewModel(repository, archivos, nube = nube) as T
            }
        }
    }
}
