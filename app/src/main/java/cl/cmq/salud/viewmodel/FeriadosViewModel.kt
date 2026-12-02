package cl.cmq.salud.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.cmq.salud.repository.Feriado
import cl.cmq.salud.repository.FeriadosRepository
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface FeriadosUiState {
    data object Cargando : FeriadosUiState
    data class Datos(val anio: Int, val feriados: List<Feriado>) : FeriadosUiState
    data object Error : FeriadosUiState
}

class FeriadosViewModel(private val repository: FeriadosRepository = FeriadosRepository()) : ViewModel() {
    private val estado = MutableStateFlow<FeriadosUiState>(FeriadosUiState.Cargando)
    val uiState = estado.asStateFlow()
    private var consulta: Job? = null

    fun cargar() {
        consulta?.cancel()
        estado.value = FeriadosUiState.Cargando
        consulta = viewModelScope.launch {
            val anio = LocalDate.now().year
            estado.value = try {
                FeriadosUiState.Datos(anio, repository.consultar(anio))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FeriadosUiState.Error
            }
        }
    }
}
