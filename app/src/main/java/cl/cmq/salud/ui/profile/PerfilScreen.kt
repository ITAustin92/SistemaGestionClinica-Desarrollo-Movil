package cl.cmq.salud.ui.profile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cl.cmq.salud.model.Usuario
import cl.cmq.salud.ui.components.*

@Composable
fun PerfilScreen(usuario: Usuario, cantidad: Int, onVolver: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Encabezado(onVolver = onVolver)
        Text("Mi perfil", style = MaterialTheme.typography.headlineMedium)
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(usuario.nombre, style = MaterialTheme.typography.titleLarge)
                Text("Perfil: ${usuario.rol.etiqueta}")
                Text("Centro: ${usuario.centro}")
                Text("$cantidad documentos disponibles")
            }
        }
    }
}
