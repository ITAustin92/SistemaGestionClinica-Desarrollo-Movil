package cl.cmq.salud.ui.documents

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.cmq.salud.viewmodel.FeriadosUiState
import cl.cmq.salud.viewmodel.FeriadosViewModel
import java.time.format.DateTimeFormatter

@Composable
fun ConsultaFeriados(vm: FeriadosViewModel = viewModel()) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { abierto = true }) { Text("Consultar feriados de Chile") }
    if (!abierto) return
    val estado by vm.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(vm) {
        // Un proceso recreado puede restaurar el diálogo sin una consulta activa.
        vm.cargar()
    }
    AlertDialog(onDismissRequest = { abierto = false }, title = { Text("Feriados de Chile") },
        text = {
            when (val actual = estado) {
                FeriadosUiState.Cargando -> Column {
                    Text("Cargando feriados…")
                    LinearProgressIndicator()
                }
                FeriadosUiState.Error -> Column {
                    Text("No se pudo consultar el calendario. Comprueba tu conexión.")
                    TextButton(onClick = vm::cargar) { Text("Reintentar") }
                }
                is FeriadosUiState.Datos -> LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    item { Text("Calendario " + actual.anio, style = MaterialTheme.typography.titleSmall) }
                    if (actual.feriados.isEmpty()) item { Text("No hay feriados publicados.") }
                    items(actual.feriados) { feriado ->
                        ListItem(headlineContent = { Text(feriado.nombre) },
                            supportingContent = { Text(feriado.fecha.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { abierto = false }) { Text("Cerrar") } })
}
